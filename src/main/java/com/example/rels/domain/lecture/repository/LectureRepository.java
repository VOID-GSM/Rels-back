package com.example.rels.domain.lecture.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;

import jakarta.persistence.LockModeType;

public interface LectureRepository extends JpaRepository<LectureEntity, Long> {

	@EntityGraph(attributePaths = "creator")
	Page<LectureEntity> findAllByApprovalStatusOrderByCreatedAtDesc(ApprovalStatus approvalStatus, Pageable pageable);

	@EntityGraph(attributePaths = "creator")
	@Query(
			value = "select distinct l from LectureEntity l left join l.speakers s where l.approvalStatus = :approvalStatus or l.creator.id = :userId or s.id = :userId",
			countQuery = "select count(distinct l) from LectureEntity l left join l.speakers s where l.approvalStatus = :approvalStatus or l.creator.id = :userId or s.id = :userId"
	)
	Page<LectureEntity> findVisibleToUser(@Param("approvalStatus") ApprovalStatus approvalStatus, @Param("userId") Long userId, Pageable pageable);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select l from LectureEntity l where l.id = :lectureId")
	Optional<LectureEntity> findByIdForUpdate(@Param("lectureId") Long lectureId);

	@EntityGraph(attributePaths = {"creator", "speakers"})
	@Query("select distinct l from LectureEntity l join l.speakers s where s.id = :userId order by l.createdAt desc")
	List<LectureEntity> findAllBySpeakerIdOrderByCreatedAtDesc(@Param("userId") Long userId);

	@EntityGraph(attributePaths = "creator")
	Page<LectureEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

	List<LectureEntity> findAllByStatusNot(LectureStatus status);

	/** 웹 알림 스케줄러용: 승인됐고 아직 끝나지 않은 강연 */
	List<LectureEntity> findAllByApprovalStatusAndStatusNot(ApprovalStatus approvalStatus, LectureStatus status);

	/** 자동 종료 대상을 찾으려고 라이브가 켜진 강연만 가져온다. */
	List<LectureEntity> findAllByLiveOnTrue();

	/** 승인 마감 재알림용: 승인 상태별 강연을 개설 순으로. 알림에 연사 이름이 들어가서 연사까지 불러온다. */
	@EntityGraph(attributePaths = {"creator", "speakers"})
	List<LectureEntity> findAllByApprovalStatusOrderByCreatedAtAsc(ApprovalStatus approvalStatus);

	/** 디스코드 알림 스케줄러용: 승인됐고 종료 알림까지 끝나지 않은 강연 */
	List<LectureEntity> findAllByApprovalStatusAndEndedNotifiedAtIsNull(ApprovalStatus approvalStatus);
}