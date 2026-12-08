package com.example.rels.domain.lecture.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.rels.domain.lecture.entity.LectureSurveyQuestionEntity;

public interface LectureSurveyQuestionRepository extends JpaRepository<LectureSurveyQuestionEntity, Long> {

	List<LectureSurveyQuestionEntity> findAllByLectureIdOrderBySortOrderAscIdAsc(Long lectureId);
}
