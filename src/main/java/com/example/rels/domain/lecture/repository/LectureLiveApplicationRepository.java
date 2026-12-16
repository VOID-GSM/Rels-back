package com.example.rels.domain.lecture.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.rels.domain.lecture.entity.LectureLiveApplicationEntity;

import jakarta.persistence.LockModeType;

public interface LectureLiveApplicationRepository extends JpaRepository<LectureLiveApplicationEntity, Long> {

	boolean existsByLectureIdAndUserId(Long lectureId, Long userId);

	Optional<LectureLiveApplicationEntity> findByLectureIdAndUserId(Long lectureId, Long userId);

	/** 같은 학생의 연사 질문 답변 제출을 차례로 처리하려고 신청 행을 잠근다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from LectureLiveApplicationEntity a where a.lecture.id = :lectureId and a.user.id = :userId")
	Optional<LectureLiveApplicationEntity> findByLectureIdAndUserIdForUpdate(@Param("lectureId") Long lectureId,
																			 @Param("userId") Long userId);

	long countByLectureId(Long lectureId);

	@Query("""
			select a from LectureLiveApplicationEntity a
			join fetch a.user
			where a.lecture.id = :lectureId
			order by a.appliedAt asc, a.id asc
			""")
	List<LectureLiveApplicationEntity> findAllByLectureIdWithUser(@Param("lectureId") Long lectureId);

	@Query("select a.user.id from LectureLiveApplicationEntity a where a.lecture.id = :lectureId")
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
}
