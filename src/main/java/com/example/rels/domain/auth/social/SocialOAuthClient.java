package com.example.rels.domain.auth.social;

import com.example.rels.domain.user.entity.OAuthProvider;

/** 구글·카카오와 직접 통신하는 부분. 테스트에서는 이 인터페이스를 가짜로 바꾼다. */
public interface SocialOAuthClient {

	/** 로그인 화면 주소를 만든다. codeVerifier는 PKCE를 지원하는 제공자(구글)에만 쓴다. */
	String authorizationUrl(OAuthProvider provider, String redirectUri, String state, String codeVerifier);

	/** 인가 코드로 토큰을 받고, 그 토큰으로 계정 정보를 가져온다. */
	SocialProfile fetchProfile(OAuthProvider provider, String code, String redirectUri, String codeVerifier);
}
