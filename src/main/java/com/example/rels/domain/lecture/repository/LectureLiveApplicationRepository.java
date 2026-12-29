package com.example.rels.domain.lecture.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureLiveApplicationEntity;

import jakarta.persistence.LockModeType;

public interface LectureLiveApplicationRepository extends JpaRepository<LectureLiveApplicationEntity, Long> {

	/** 수락 여부와 상관없이 신청이 있는지(중복 신청 확인용). */
	boolean existsByLectureIdAndUserId(Long lectureId, Long userId);

	/** 수락된(라이브를 볼 수 있는) 신청이 있는지. 사설 강연의 수락 대기 신청은 뺀다. */
	@Query("""
			select count(a) > 0 from LectureLiveApplicationEntity a
			where a.lecture.id = :lectureId and a.user.id = :userId
			  and (a.awaitingApproval is null or a.awaitingApproval = false)
			""")
	boolean existsApprovedByLectureIdAndUserId(@Param("lectureId") Long lectureId, @Param("userId") Long userId);

	Optional<LectureLiveApplicationEntity> findByLectureIdAndUserId(Long lectureId, Long userId);

	/** 같은 학생의 연사 질문 답변 제출을 차례로 처리하려고 신청 행을 잠근다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from LectureLiveApplicationEntity a where a.lecture.id = :lectureId and a.user.id = :userId")
	Optional<LectureLiveApplicationEntity> findByLectureIdAndUserIdForUpdate(@Param("lectureId") Long lectureId,
																			 @Param("userId") Long userId);

	/** 수락된 라이브 신청 수. 사설 강연의 수락 대기 신청은 세지 않는다. */
	@Query("""
			select count(a) from LectureLiveApplicationEntity a
			where a.lecture.id = :lectureId
			  and (a.awaitingApproval is null or a.awaitingApproval = false)
			""")
	long countApprovedByLectureId(@Param("lectureId") Long lectureId);

	/** 여러 강연의 라이브 신청 수를 한 번에 센다. 신청이 없는 강연은 결과에 없다. */
	@Query("""
			select a.lecture.id as lectureId, count(a) as liveCount
			from LectureLiveApplicationEntity a
			where a.lecture.id in :lectureIds
			  and (a.awaitingApproval is null or a.awaitingApproval = false)
			group by a.lecture.id
			""")
	List<LectureLiveApplicationCountProjection> countByLectureIds(@Param("lectureIds") Collection<Long> lectureIds);

	/** 수락된 라이브 신청자. 사설 강연의 수락 대기 신청은 뺀다. */
	@Query("""
			select a from LectureLiveApplicationEntity a
			join fetch a.user
			where a.lecture.id = :lectureId
			  and (a.awaitingApproval is null or a.awaitingApproval = false)
			order by a.appliedAt asc, a.id asc
			""")
	List<LectureLiveApplicationEntity> findAllByLectureIdWithUser(@Param("lectureId") Long lectureId);

	/** 사설 강연에서 개설자의 수락을 기다리는 라이브 신청. */
	@Query("""
			select a from LectureLiveApplicationEntity a
			join fetch a.user
			where a.lecture.id = :lectureId and a.awaitingApproval = true
			order by a.appliedAt asc, a.id asc
			""")
	List<LectureLiveApplicationEntity> findAllAwaitingByLectureIdWithUser(@Param("lectureId") Long lectureId);

	/** 수락된 라이브 신청자 id. 사설 강연의 수락 대기 신청은 뺀다. */
	@Query("""
			select a.user.id from LectureLiveApplicationEntity a
			where a.lecture.id = :lectureId
			  and (a.awaitingApproval is null or a.awaitingApproval = false)
			""")
	List<Long> findUserIdsByLectureId(@Param("lectureId") Long lectureId);

	@Query("""
			select a from LectureLiveApplicationEntity a
			join fetch a.lecture l
			where a.user.id = :userId
			order by a.appliedAt desc, a.id desc
			""")
	List<LectureLiveApplicationEntity> findAllByUserIdWithLecture(@Param("userId") Long userId);

	@Modifying(flushAutomatically = true)
	@Query("delete from LectureLiveApplicationEntity a where a.lecture.id = :lectureId and a.user.id = :userId")
	int deleteByLectureIdAndUserId(@Param("lectureId") Long lectureId, @Param("userId") Long userId);

	/** 같은 날 이 학생이 라이브 신청한 다른 강연. 시간이 겹치는지 보려고 쓴다. */
	@Query("""
			select a.lecture from LectureLiveApplicationEntity a
			where a.user.id = :userId
			  and a.lecture.id <> :lectureId
			  and a.lecture.lectureDate = :lectureDate
			""")
	List<LectureEntity> findOtherLecturesOnDate(@Param("userId") Long userId,
												@Param("lectureId") Long lectureId,
												@Param("lectureDate") LocalDate lectureDate);
}
