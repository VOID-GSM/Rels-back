package com.example.rels.domain.lecture.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.rels.domain.lecture.entity.LectureSurveyAnswerEntity;

public interface LectureSurveyAnswerRepository extends JpaRepository<LectureSurveyAnswerEntity, Long> {

	/** 연사·학생회용 전체 답변. 사람별로 모으기 좋게 사용자, 질문 순서로 정렬한다. */
	@Query("""
			select a from LectureSurveyAnswerEntity a
			join fetch a.user
			join fetch a.question q
			where q.lecture.id = :lectureId
			order by a.user.id, q.sortOrder, q.id
			""")
	List<LectureSurveyAnswerEntity> findAllByLectureId(@Param("lectureId") Long lectureId);

	@Query("""
			select a from LectureSurveyAnswerEntity a
			join fetch a.question q
			where q.lecture.id = :lectureId and a.user.id = :userId
			order by q.sortOrder, q.id
			""")
	List<LectureSurveyAnswerEntity> findAllByLectureIdAndUserId(@Param("lectureId") Long lectureId,
																 @Param("userId") Long userId);

	@Modifying(flushAutomatically = true)
	@Query("delete from LectureSurveyAnswerEntity a where a.question.id in "
			+ "(select q.id from LectureSurveyQuestionEntity q where q.lecture.id = :lectureId) and a.user.id = :userId")
	void deleteAllByLectureIdAndUserId(@Param("lectureId") Long lectureId, @Param("userId") Long userId);

	@Modifying(flushAutomatically = true)
	@Query("delete from LectureSurveyAnswerEntity a where a.question.id = :questionId")
	void deleteAllByQuestionId(@Param("questionId") Long questionId);
}
