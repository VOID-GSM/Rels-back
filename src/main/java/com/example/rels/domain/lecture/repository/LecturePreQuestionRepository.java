package com.example.rels.domain.lecture.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.rels.domain.lecture.entity.LecturePreQuestionEntity;

public interface LecturePreQuestionRepository extends JpaRepository<LecturePreQuestionEntity, Long> {

	List<LecturePreQuestionEntity> findAllByLectureIdOrderByCreatedAtAscIdAsc(Long lectureId);

	List<LecturePreQuestionEntity> findAllByLectureIdAndAuthorIdOrderByCreatedAtAscIdAsc(Long lectureId, Long authorId);

	Optional<LecturePreQuestionEntity> findByIdAndLectureId(Long id, Long lectureId);
}
