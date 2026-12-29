package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEnrollmentEntity;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;

@Component
public class LectureLifecycleHandler {

    private static final long CONFIRM_THRESHOLD = 10;
    /** 사설 강연은 수락된 사람이 1명이라도 있으면 열린다. */
    private static final long PRIVATE_CONFIRM_THRESHOLD = 1;
    private final LectureEnrollmentRepository lectureEnrollmentRepository;
    private final LectureLiveApplicationRepository liveApplicationRepository;

    public LectureLifecycleHandler(LectureEnrollmentRepository lectureEnrollmentRepository,
                                   LectureLiveApplicationRepository liveApplicationRepository) {
        this.lectureEnrollmentRepository = lectureEnrollmentRepository;
        this.liveApplicationRepository = liveApplicationRepository;
    }

    /**
     * 대기자를 확정으로 올린다. 좌석이 확정되면 라이브 신청 없이도 라이브를 볼 수 있어서,
     * 대기 동안 유지하던 라이브 신청은 이때 지운다.
     */
    public void promote(LectureEnrollmentEntity enrollment) {
        enrollment.promoteToEnrolled();
        liveApplicationRepository.deleteByLectureIdAndUserId(enrollment.getLecture().getId(), enrollment.getUser().getId());
    }

    /** 대기 1번(학년별 정원이면 자리가 난 학년의 첫 대기자)을 확정으로 올린다. 올린 신청을 돌려주고, 없으면 빈 값이다. */
    public Optional<LectureEnrollmentEntity> promoteFirstWaitingUser(LectureEntity lecture, LocalDateTime now) {
        Long lectureId = lecture.getId();
        List<LectureEnrollmentEntity> enrollments = lectureEnrollmentRepository.findAllByLectureId(lectureId);

        List<LectureEnrollmentEntity> enrolled = enrollments.stream()
                .filter(e -> e.getStatus() == EnrollmentStatus.ENROLLED)
                .toList();

        int capacity = resolveTotalCapacity(lecture);
        if (capacity > 0 && enrolled.size() >= capacity) {
            return Optional.empty();
        }

        List<LectureEnrollmentEntity> waiting = sortByRequestedOrder(enrollments.stream()
                .filter(e -> e.getStatus() == EnrollmentStatus.WAITING)
                .toList());
        if (waiting.isEmpty()) {
            return Optional.empty();
        }

        // 특별 강연은 마감 뒤 학년 구분 없이 올리고, 정규 릴스는 추가 모집 때도 학년별 정원을 지킨다.
        Map<Integer, Integer> capacityByGrade = lecture.getCapacityByGrade();
        boolean useGradeCapacity = capacityByGrade != null && !capacityByGrade.isEmpty()
                && (lecture.isRegular() || !isAfterApplicationDeadline(lecture, now));

        if (!useGradeCapacity) {
            promote(waiting.get(0));
            return Optional.of(waiting.get(0));
        }

        for (LectureEnrollmentEntity candidate : waiting) {
            Integer grade = extractGradeFromStudentNumber(candidate.getUser().getStudentNumber());
            Integer gradeCapacity = grade == null ? null : capacityByGrade.get(grade);
            if (gradeCapacity == null) continue;

            long taken = enrolled.stream()
                    .filter(e -> grade.equals(extractGradeFromStudentNumber(e.getUser().getStudentNumber())))
                    .count();
            if (taken < gradeCapacity) {
                promote(candidate);
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    public void refreshLectureLifecycle(LectureEntity lecture, LocalDateTime now) {
        if (lecture.getId() == null) {
            LocalDateTime lectureEndDateTime = lecture.getLectureEndDateTime();
            if (lecture.getStatus() != LectureStatus.CLOSE && lectureEndDateTime != null && now.isAfter(lectureEndDateTime)) {
                lecture.close();
            }
            return;
        }

        long enrolledCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lecture.getId(), EnrollmentStatus.ENROLLED);
        refreshLectureLifecycle(lecture, now, enrolledCount);
    }

    /**
     * 상태를 다시 계산해 반영한다. 아직 확정 전이면 개설 인원이 10명이 됐는지 보고, 됐으면 확정 시각을 남긴다.
     * 개설 인원은 현장(좌석 확정) 인원이다. 라이브는 장소 제한이 없어 세지 않고, 라이브 전용 강연만 라이브 신청 인원으로 센다.
     * 확정은 한 번 되면 인원이 줄어도 풀리지 않는다.
     */
    public void refreshLectureLifecycle(LectureEntity lecture, LocalDateTime now, long enrolledCount) {
        refreshLectureLifecycle(lecture, now, enrolledCount, null);
    }

    /**
     * 라이브 신청 수를 이미 알고 있을 때 쓴다. 여러 강연을 한 번에 동기화하는 스케줄러가 한 쿼리로 센 값을 넘긴다.
     * liveCount가 null이면 라이브 전용 강연일 때만 직접 센다.
     */
    public void refreshLectureLifecycle(LectureEntity lecture, LocalDateTime now, long enrolledCount, Long liveCount) {
        markConfirmedIfReached(lecture, now, enrolledCount, liveCount);
        lecture.setStatus(resolveStatus(lecture, now, enrolledCount));
    }

    private void markConfirmedIfReached(LectureEntity lecture, LocalDateTime now, long enrolledCount, Long liveCount) {
        if (lecture.getId() == null || lecture.getApprovalStatus() != ApprovalStatus.APPROVED) {
            return;
        }
        LocalDateTime start = lecture.getLectureStartDateTime();
        if (start != null && !now.isBefore(start)) {
            return;
        }
        if (lecture.isPrivate()) {
            // 사설 강연은 "0명만 아니면 열림"이라, 수락된 사람이 모두 취소해 0명이 되면 다시 미확정으로 돌린다.
            boolean reached = countHeadcount(lecture, enrolledCount, liveCount) >= PRIVATE_CONFIRM_THRESHOLD;
            if (reached && !lecture.isConfirmed()) {
                lecture.markConfirmed(now);
            } else if (!reached && lecture.isConfirmed()) {
                lecture.markConfirmed(null);
            }
            return;
        }
        if (!lecture.isConfirmed() && countHeadcount(lecture, enrolledCount, liveCount) >= confirmThreshold(lecture)) {
            lecture.markConfirmed(now);
        }
    }

    private long confirmThreshold(LectureEntity lecture) {
        return lecture.isPrivate() ? PRIVATE_CONFIRM_THRESHOLD : CONFIRM_THRESHOLD;
    }

    /**
     * 개설 기준 인원.
     * 정규·특별 강연은 현장(좌석 확정) 인원이고, 라이브 전용이면 수락된 라이브 신청 인원이다.
     * 사설 강연은 수락된 사람(좌석 확정 + 수락된 라이브) 전부다.
     */
    private long countHeadcount(LectureEntity lecture, long enrolledCount, Long liveCount) {
        if (!lecture.isLiveOnly() && !lecture.isPrivate()) {
            return enrolledCount;
        }
        long lives = liveCount != null ? liveCount : liveApplicationRepository.countApprovedByLectureId(lecture.getId());
        return lecture.isLiveOnly() ? lives : enrolledCount + lives;
    }

    /**
     * 엔티티를 바꾸지 않고 현재 시점의 강연 상태만 계산한다.
     * 읽기 전용 트랜잭션에서는 이 값으로 응답을 만들고, 실제 반영은 쓰기 트랜잭션과 스케줄러가 맡는다.
     */
    public LectureStatus resolveStatus(LectureEntity lecture, LocalDateTime now, long enrolledCount) {
        if (lecture.getStatus() == LectureStatus.CLOSE) return LectureStatus.CLOSE;

        // 1. 강연 종료 시간이 지났으면 CLOSE
        LocalDateTime lectureEndDateTime = lecture.getLectureEndDateTime();
        if (lectureEndDateTime != null && now.isAfter(lectureEndDateTime)) {
            return LectureStatus.CLOSE;
        }

        // 2. 승인되지 않은 강연은 상태 전환을 하지 않음
        if (lecture.getApprovalStatus() != ApprovalStatus.APPROVED) {
            return lecture.getStatus();
        }

        // 한 번 확정된 강연(confirmedAt)은 인원이 줄어도 확정을 유지한다.
        // 라이브 전용 강연의 확정(라이브 신청 10명)은 쓰기 경로(refreshLectureLifecycle)가 confirmedAt으로 남긴다.
        boolean confirmed = lecture.isConfirmed() || (!lecture.isLiveOnly() && enrolledCount >= confirmThreshold(lecture));

        // 3. 신청 마감 기한이 지난 경우
        if (lecture.getApplicationDeadline() != null && now.isAfter(lecture.getApplicationDeadline())) {
            return confirmed ? LectureStatus.CONFIRMED : LectureStatus.UNCONFIRMED;
        }

        // 4. 승인 상태이고 마감 기한 전인 경우: 확정이면 CONFIRMED, 아니면 모집 중(OPEN)
        return confirmed ? LectureStatus.CONFIRMED : LectureStatus.OPEN;
    }

    public int resolveTotalCapacity(LectureEntity lecture) {
        if (lecture.getTotalCapacity() != null) return lecture.getTotalCapacity();
        Map<Integer, Integer> capacityByGrade = lecture.getCapacityByGrade();
        if (capacityByGrade == null || capacityByGrade.isEmpty()) return 0;

        return capacityByGrade.values().stream()
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .sum();
    }

    public Integer extractGradeFromStudentNumber(String studentNumber) {
        if (studentNumber == null || studentNumber.isEmpty()) return null;
        try {
            return Integer.parseInt(studentNumber.substring(0, 1));
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isAfterApplicationDeadline(LectureEntity lecture, LocalDateTime now) {
        return lecture.getApplicationDeadline() != null && now.isAfter(lecture.getApplicationDeadline());
    }

    private List<LectureEnrollmentEntity> sortByRequestedOrder(List<LectureEnrollmentEntity> enrollments) {
        return enrollments.stream()
                .sorted(Comparator.comparing(LectureEnrollmentEntity::getRequestedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(LectureEnrollmentEntity::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }
}