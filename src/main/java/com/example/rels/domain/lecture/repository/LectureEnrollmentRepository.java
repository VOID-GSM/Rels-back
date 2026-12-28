package com.example.rels.domain.lecture.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEnrollmentEntity;
import com.example.rels.domain.lecture.entity.LectureEntity;

import jakarta.persistence.LockModeType;

public interface LectureEnrollmentRepository extends JpaRepository<LectureEnrollmentEntity, Long> {

	Optional<LectureEnrollmentEntity> findByLectureIdAndUserId(Long lectureId, Long userId);

	/** 같은 학생의 요청을 차례로 처리하려고 그 학생의 신청 행을 잠근다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from LectureEnrollmentEntity e where e.lecture.id = :lectureId and e.user.id = :userId")
	Optional<LectureEnrollmentEntity> findByLectureIdAndUserIdForUpdate(@Param("lectureId") Long lectureId,
																		@Param("userId") Long userId);

	@Query("select e.user.id from LectureEnrollmentEntity e where e.lecture.id = :lectureId and e.status = :status")
	List<Long> findUserIdsByLectureIdAndStatus(@Param("lectureId") Long lectureId,
											   @Param("status") EnrollmentStatus status);

	long countByLectureIdAndStatus(Long lectureId, EnrollmentStatus status);

	boolean existsByLectureId(Long lectureId);

	@Query("""
          select e.lecture.id as lectureId, e.status as status, count(e) as enrollmentCount
          from LectureEnrollmentEntity e
          where e.lecture.id in :lectureIds
          group by e.lecture.id, e.status
          """)
	List<LectureEnrollmentCountProjection> countEnrollmentsByLectureIds(@Param("lectureIds") Collection<Long> lectureIds);

	Optional<LectureEnrollmentEntity> findFirstByLectureIdAndStatusOrderByRequestedAtAscIdAsc(
			Long lectureId,
			EnrollmentStatus status
	);

	@EntityGraph(attributePaths = "user")
	List<LectureEnrollmentEntity> findAllByLectureId(Long lectureId);

	List<LectureEnrollmentEntity> findAllByUserIdAndLectureIdIn(Long userId, Collection<Long> lectureIds);

	List<LectureEnrollmentEntity> findAllByLectureIdAndUserIdIn(Long lectureId, Collection<Long> userIds);

	@Modifying(clearAutomatically = true)
	@Query("delete from LectureEnrollmentEntity e where e.lecture.id = :lectureId")
	void deleteByLectureId(@Param("lectureId") Long lectureId);

	@Query("""
          select e
          from LectureEnrollmentEntity e
          join fetch e.lecture l
          join fetch l.creator
          where e.user.id = :userId
          order by e.requestedAt asc
          """)
	List<LectureEnrollmentEntity> findAllByUserId(@Param("userId") Long userId);

	/** 같은 날 이 학생이 좌석 신청(확정·대기)한 다른 강연. 시간이 겹치는지 보려고 쓴다. */
	@Query("""
          select e.lecture
          from LectureEnrollmentEntity e
          where e.user.id = :userId
            and e.lecture.id <> :lectureId
            and e.lecture.lectureDate = :lectureDate
          """)
	List<LectureEntity> findOtherLecturesOnDate(@Param("userId") Long userId,
												@Param("lectureId") Long lectureId,
												@Param("lectureDate") LocalDate lectureDate);
}