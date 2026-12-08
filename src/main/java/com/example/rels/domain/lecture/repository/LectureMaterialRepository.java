package com.example.rels.domain.lecture.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.rels.domain.lecture.entity.LectureMaterialEntity;

public interface LectureMaterialRepository extends JpaRepository<LectureMaterialEntity, Long> {

	List<LectureMaterialEntity> findAllByLectureIdOrderByCreatedAtAscIdAsc(Long lectureId);

	long countByLectureId(Long lectureId);

	Optional<LectureMaterialEntity> findByIdAndLectureId(Long id, Long lectureId);
}
