package com.example.rels.domain.auth.social;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.user.entity.OAuthProvider;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * 구글·카카오 로그인 뒤 가입 신청까지 쓰는 짧은 토큰. 외부 계정 정보를 서버에 따로 두지 않고 토큰에 담는다.
 * role 클레임이 없어서 API 인증 토큰으로는 쓰이지 않는다.
 */
@Component
public class SignupTokenProvider {

	static final Duration VALIDITY = Duration.ofMinutes(10);
	private static final String TOKEN_TYPE = "signup";

	private final SecretKey secretKey;

	public SignupTokenProvider(@Value("${jwt.secret}") String secret) {
		this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
	}

	public String create(SocialProfile profile) {
		Date now = new Date();
		return Jwts.builder()
				.claim("typ", TOKEN_TYPE)
				.claim("provider", profile.provider().name())
				.claim("providerId", profile.providerId())
				.claim("email", profile.email())
				.claim("name", profile.name())
				.issuedAt(now)
				.expiration(new Date(now.getTime() + VALIDITY.toMillis()))
				.signWith(secretKey)
				.compact();
	}

	public SocialProfile parse(String token) {
		try {
			Claims claims = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
			if (!TOKEN_TYPE.equals(claims.get("typ", String.class))) {
				throw new JwtException("not a signup token");
			}
			return new SocialProfile(
					OAuthProvider.valueOf(claims.get("provider", String.class)),
					claims.get("providerId", String.class),
					claims.get("email", String.class),
					claims.get("name", String.class));
		} catch (JwtException | IllegalArgumentException | NullPointerException e) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "가입 토큰이 유효하지 않거나 만료되었습니다. 다시 로그인해 주세요.");
		}
	}
}
