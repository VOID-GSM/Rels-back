package com.example.rels.domain.user.entity;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** 선생님·졸업생이 쓰는 외부 로그인. 경로에는 소문자(google, kakao)로 쓴다. */
public enum OAuthProvider {
	GOOGLE,
	KAKAO;

	public String pathName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static Optional<OAuthProvider> fromPath(String value) {
		if (value == null) {
			return Optional.empty();
		}
		return Arrays.stream(values())
				.filter(provider -> provider.pathName().equals(value.toLowerCase(Locale.ROOT)))
				.findFirst();
	}
}
