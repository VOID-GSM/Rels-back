package com.example.rels.domain.auth.social;

import com.example.rels.domain.user.entity.OAuthProvider;

/** 구글·카카오에서 받아 온 계정 정보. email은 카카오에서 비어 있을 수 있다. */
public record SocialProfile(
		OAuthProvider provider,
		String providerId,
		String email,
		String name
) {
}
