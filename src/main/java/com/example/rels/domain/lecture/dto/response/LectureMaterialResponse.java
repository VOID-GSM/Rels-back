package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;

import com.example.rels.domain.lecture.entity.LectureMaterialEntity;

public record LectureMaterialResponse(
		Long materialId,
		String originalName,
		String contentType,
		long size,
		LocalDateTime createdAt
) {

	public static LectureMaterialResponse from(LectureMaterialEntity material) {
		return new LectureMaterialResponse(
				material.getId(),
				material.getOriginalName(),
				material.getContentType(),
				material.getFileSize(),
				material.getCreatedAt());
	}
}
