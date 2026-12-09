package com.example.rels.domain.auth.social;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import com.example.rels.domain.user.entity.OAuthProvider;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * 구글은 OpenID Connect(PKCE 사용), 카카오는 REST API 키 + Client Secret으로 로그인한다.
 * 카카오 이메일은 비즈 앱 심사가 필요해 받지 않는다(닉네임만 받는다).
 */
@Component
public class HttpSocialOAuthClient implements SocialOAuthClient {

	private static final Logger log = LoggerFactory.getLogger(HttpSocialOAuthClient.class);

	private static final String GOOGLE_AUTHORIZE_URL = "https://accounts.google.com/o/oauth2/v2/auth";
	private static final String GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token";
	private static final String GOOGLE_USERINFO_URL = "https://openidconnect.googleapis.com/v1/userinfo";
	private static final String KAKAO_AUTHORIZE_URL = "https://kauth.kakao.com/oauth/authorize";
	private static final String KAKAO_TOKEN_URL = "https://kauth.kakao.com/oauth/token";
	private static final String KAKAO_USERINFO_URL = "https://kapi.kakao.com/v2/user/me";

	private final SocialOAuthProperties properties;
	private final RestClient restClient;

	public HttpSocialOAuthClient(SocialOAuthProperties properties) {
		this.properties = properties;
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(5));
		requestFactory.setReadTimeout(Duration.ofSeconds(10));
		this.restClient = RestClient.builder().requestFactory(requestFactory).build();
	}

	@Override
	public String authorizationUrl(OAuthProvider provider, String redirectUri, String state, String codeVerifier) {
		SocialOAuthProperties.Client client = properties.get(provider);
		if (provider == OAuthProvider.GOOGLE) {
			return UriComponentsBuilder.fromUriString(GOOGLE_AUTHORIZE_URL)
					.queryParam("response_type", "code")
					.queryParam("client_id", client.clientId())
					.queryParam("redirect_uri", redirectUri)
					.queryParam("scope", "openid email profile")
					.queryParam("state", state)
					.queryParam("code_challenge", codeChallenge(codeVerifier))
					.queryParam("code_challenge_method", "S256")
					.queryParam("prompt", "select_account")
					.encode(StandardCharsets.UTF_8)
					.toUriString();
		}
		return UriComponentsBuilder.fromUriString(KAKAO_AUTHORIZE_URL)
				.queryParam("response_type", "code")
				.queryParam("client_id", client.clientId())
				.queryParam("redirect_uri", redirectUri)
				.queryParam("state", state)
				.encode(StandardCharsets.UTF_8)
				.toUriString();
	}

	@Override
	public SocialProfile fetchProfile(OAuthProvider provider, String code, String redirectUri, String codeVerifier) {
		try {
			return provider == OAuthProvider.GOOGLE
					? fetchGoogleProfile(code, redirectUri, codeVerifier)
					: fetchKakaoProfile(code, redirectUri);
		} catch (RestClientResponseException e) {
			log.warn("{} OAuth 실패: status={}, body={}", provider, e.getStatusCode().value(), e.getResponseBodyAsString());
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "외부 로그인 인증에 실패했습니다.");
		} catch (ResourceAccessException e) {
			log.error("{} OAuth 통신 실패", provider, e);
			throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "인증 서버 응답 시간이 초과되었습니다.");
		}
	}

	private SocialProfile fetchGoogleProfile(String code, String redirectUri, String codeVerifier) {
		SocialOAuthProperties.Client client = properties.get(OAuthProvider.GOOGLE);
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("grant_type", "authorization_code");
		form.add("code", code);
		form.add("client_id", client.clientId());
		form.add("client_secret", client.clientSecret());
		form.add("redirect_uri", redirectUri);
		if (codeVerifier != null && !codeVerifier.isBlank()) {
			form.add("code_verifier", codeVerifier);
		}
		String accessToken = requestAccessToken(GOOGLE_TOKEN_URL, form);

		JsonNode user = getUserInfo(GOOGLE_USERINFO_URL, accessToken);
		return new SocialProfile(OAuthProvider.GOOGLE, requireText(user, "sub"), textOrNull(user.path("email")),
				textOrNull(user.path("name")));
	}

	private SocialProfile fetchKakaoProfile(String code, String redirectUri) {
		SocialOAuthProperties.Client client = properties.get(OAuthProvider.KAKAO);
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("grant_type", "authorization_code");
		form.add("code", code);
		form.add("client_id", client.clientId());
		form.add("redirect_uri", redirectUri);
		if (client.clientSecret() != null && !client.clientSecret().isBlank()) {
			form.add("client_secret", client.clientSecret());
		}
		String accessToken = requestAccessToken(KAKAO_TOKEN_URL, form);

		JsonNode user = getUserInfo(KAKAO_USERINFO_URL, accessToken);
		JsonNode account = user.path("kakao_account");
		return new SocialProfile(OAuthProvider.KAKAO, requireText(user, "id"), textOrNull(account.path("email")),
				textOrNull(account.path("profile").path("nickname")));
	}

	private String requestAccessToken(String tokenUrl, MultiValueMap<String, String> form) {
		JsonNode token = restClient.post()
				.uri(tokenUrl)
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.body(JsonNode.class);
		return requireText(token, "access_token");
	}

	private JsonNode getUserInfo(String userInfoUrl, String accessToken) {
		JsonNode user = restClient.get()
				.uri(userInfoUrl)
				.headers(headers -> headers.setBearerAuth(accessToken))
				.retrieve()
				.body(JsonNode.class);
		if (user == null) {
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "외부 계정 정보를 받지 못했습니다.");
		}
		return user;
	}

	private static String requireText(JsonNode node, String field) {
		String value = node == null ? null : textOrNull(node.path(field));
		if (value == null) {
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "외부 계정 정보를 받지 못했습니다.");
		}
		return value;
	}

	private static String textOrNull(JsonNode node) {
		if (node == null || node.isMissingNode() || node.isNull()) {
			return null;
		}
		String text = node.asText();
		return text.isBlank() ? null : text;
	}

	static String codeChallenge(String codeVerifier) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
