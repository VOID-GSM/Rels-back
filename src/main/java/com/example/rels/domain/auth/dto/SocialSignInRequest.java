package com.example.rels.domain.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 프론트가 인가 코드를 직접 받아 온 경우. codeVerifier는 구글 PKCE를 쓸 때만 보낸다. */
public record SocialSignInRequest(
		@NotBlank String provider,
		@NotBlank String authCode,
		@NotBlank String redirectUri,
		String codeVerifier
) {
}
