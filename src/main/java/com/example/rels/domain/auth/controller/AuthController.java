package com.example.rels.domain.auth.controller;

import java.net.URI;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.rels.domain.auth.dto.CurrentUserResponse;
import com.example.rels.domain.auth.dto.OAuthSignInRequest;
import com.example.rels.domain.auth.dto.OAuthSignInResponse;
import com.example.rels.domain.auth.dto.RefreshTokenRequest;
import com.example.rels.domain.auth.dto.SignupRequest;
import com.example.rels.domain.auth.dto.SocialSignInRequest;
import com.example.rels.domain.auth.dto.SocialSignInResponse;
import com.example.rels.domain.auth.service.AuthService;
import com.example.rels.domain.auth.service.DgOAuthFlowService;
import com.example.rels.domain.auth.service.SocialAuthService;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;

import jakarta.validation.Valid;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

	private final AuthService authService;
	private final DgOAuthFlowService dgOAuthFlowService;
	private final SocialAuthService socialAuthService;

	@GetMapping("/dg/start")
	public ResponseEntity<Void> startDgLogin(@RequestParam String redirectUri) {
		URI location = dgOAuthFlowService.createLoginRedirect(redirectUri);
		return ResponseEntity.status(HttpStatus.FOUND).location(location).build();
	}

	@GetMapping("/dg/callback")
	public OAuthSignInResponse dgCallback(@RequestParam String code, @RequestParam String state) {
		return dgOAuthFlowService.completeLogin(code, state);
	}

	@PostMapping("/signin")
	public OAuthSignInResponse signIn(@Valid @RequestBody OAuthSignInRequest request) {
		return authService.signIn(request);
	}

	@GetMapping("/oauth/{provider}/start")
	public ResponseEntity<Void> startSocialLogin(@PathVariable String provider, @RequestParam String redirectUri) {
		URI location = socialAuthService.createLoginRedirect(provider, redirectUri);
		return ResponseEntity.status(HttpStatus.FOUND).location(location).build();
	}

	@GetMapping("/oauth/{provider}/callback")
	public SocialSignInResponse socialCallback(@PathVariable String provider, @RequestParam String code,
											   @RequestParam String state) {
		return socialAuthService.completeLogin(provider, code, state);
	}

	@PostMapping("/oauth/signin")
	public SocialSignInResponse socialSignIn(@Valid @RequestBody SocialSignInRequest request) {
		return socialAuthService.signIn(request.provider(), request.authCode(), request.redirectUri(),
				request.codeVerifier());
	}

	@PostMapping("/signup")
	public SocialSignInResponse signup(@Valid @RequestBody SignupRequest request) {
		return socialAuthService.signup(request);
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
		authService.logout(request);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/refresh")
	public OAuthSignInResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
		return authService.refresh(request);
	}

	@GetMapping("/me")
	public CurrentUserResponse me(@AuthenticationPrincipal AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}

		// 사용자 구분은 토큰에 없어서 DB에서 읽는다.
		UserEntity user = authService.requireUser(currentUser.userId());
		return new CurrentUserResponse(
				currentUser.userId(),
				currentUser.email(),
				currentUser.name(),
				currentUser.studentNumber(),
				currentUser.role().name(),
				user.getUserType().name(),
				user.isTutorialCompleted());
	}
}



