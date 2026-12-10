package com.example.rels.domain.auth.social;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.example.rels.domain.user.entity.OAuthProvider;

/**
 * 구글·카카오 키와 허용 redirectUri. 키가 비어 있으면 그 로그인은 꺼진 것으로 본다.
 * redirectUri는 각 콘솔에 등록한 프론트 콜백 주소와 같아야 한다(쉼표로 여러 개).
 */
@Component
public class SocialOAuthProperties {

	private final Client google;
	private final Client kakao;

	public SocialOAuthProperties(
			@Value("${oauth.google.client-id:}") String googleClientId,
			@Value("${oauth.google.client-secret:}") String googleClientSecret,
			@Value("${oauth.google.redirect-uris:}") String googleRedirectUris,
			@Value("${oauth.kakao.client-id:}") String kakaoClientId,
			@Value("${oauth.kakao.client-secret:}") String kakaoClientSecret,
			@Value("${oauth.kakao.redirect-uris:}") String kakaoRedirectUris) {
		this.google = new Client(googleClientId, googleClientSecret, split(googleRedirectUris));
		this.kakao = new Client(kakaoClientId, kakaoClientSecret, split(kakaoRedirectUris));
	}

	public Client get(OAuthProvider provider) {
		return provider == OAuthProvider.GOOGLE ? google : kakao;
	}

	private static Set<String> split(String value) {
		return Arrays.stream(value.split(","))
				.map(String::trim)
				.filter(uri -> !uri.isEmpty())
				.collect(Collectors.toUnmodifiableSet());
	}

	public record Client(String clientId, String clientSecret, Set<String> redirectUris) {

		public boolean isConfigured() {
			return clientId != null && !clientId.isBlank();
		}
	}
}
