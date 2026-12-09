package com.example.rels.domain.lecture.dto.response;

public record LectureSpeakerResponse(
		Long userId,
		String name,
		String studentNumber,
		String userType
) {
}
