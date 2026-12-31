package com.example.rels.domain.auth.dto;

public record CurrentUserResponse(
		Long userId,
		String email,
		String name,
		String studentNumber,
		String role,
		String userType,
		// 첫 로그인 튜토리얼을 끝냈는지. false면 프론트가 튜토리얼을 띄운다.
		boolean tutorialCompleted) {
}

