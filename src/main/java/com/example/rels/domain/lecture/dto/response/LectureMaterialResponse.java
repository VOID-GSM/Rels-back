package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;

import com.example.rels.domain.lecture.entity.LectureMaterialEntity;

public record LectureMaterialResponse(
		Long materialId,
		String originalName,
		String contentType,
		long size,
		LocalDateTime createdAt,
		// 미리보기(GET .../materials/{id}/preview) 종류. PDF는 전체 문서, IMAGE는 PPT 첫 장 그림이다.
		// IMAGE인데 미리보기가 404면 그 PPT는 미리보기를 만들 수 없어 다운로드로 확인한다.
		String previewType
) {

	public static LectureMaterialResponse from(LectureMaterialEntity material) {
		return new LectureMaterialResponse(
				material.getId(),
				material.getOriginalName(),
				material.getContentType(),
				material.getFileSize(),
				material.getCreatedAt(),
				"application/pdf".equals(material.getContentType()) ? "PDF" : "IMAGE");
	}
}
