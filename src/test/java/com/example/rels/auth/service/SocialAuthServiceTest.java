package com.example.rels.auth.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.auth.dto.RefreshTokenRequest;
import com.example.rels.domain.auth.dto.SignupRequest;
import com.example.rels.domain.auth.dto.SocialSignInResponse;
import com.example.rels.domain.auth.dto.SocialSignInStatus;
import com.example.rels.domain.auth.service.AuthService;
import com.example.rels.domain.auth.service.SocialAuthService;
import com.example.rels.domain.auth.social.SocialOAuthClient;
import com.example.rels.domain.auth.social.SocialProfile;
import com.example.rels.domain.auth.store.RefreshTokenRepository;
import com.example.rels.domain.user.dto.SignupDecisionRequest;
import com.example.rels.domain.user.dto.UserSummaryResponse;
import com.example.rels.domain.user.entity.OAuthProvider;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.SignupStatus;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.entity.UserType;
import com.example.rels.domain.user.repository.UserRepository;
import com.example.rels.domain.user.service.SignupRequestService;
import com.example.rels.domain.user.service.UserService;

@SpringBootTest(properties = {
		"rels.lecture.lifecycle-sync-delay-ms=3600000",
		"oauth.google.client-id=google-client",
		"oauth.google.client-secret=google-secret",
		"oauth.google.redirect-uris=http://localhost:3000/oauth/google/callback"
})
class SocialAuthServiceTest {

	private static final String GOOGLE_REDIRECT = "http://localhost:3000/oauth/google/callback";
	private static final SocialProfile TEACHER_PROFILE =
			new SocialProfile(OAuthProvider.GOOGLE, "google-123", "teacher@gmail.com", "Kim Teacher");

	@MockitoBean
	private SocialOAuthClient socialOAuthClient;

	@Autowired
	private SocialAuthService socialAuthService;

	@Autowired
	private SignupRequestService signupRequestService;

	@Autowired
	private AuthService authService;

	@Autowired
	private UserService userService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@AfterEach
	void tearDown() {
		refreshTokenRepository.deleteAll();
		userRepository.deleteAll();
	}

	private SocialSignInResponse login(SocialProfile profile) {
		when(socialOAuthClient.fetchProfile(eq(profile.provider()), anyString(), eq(GOOGLE_REDIRECT), any()))
				.thenReturn(profile);
		return socialAuthService.signIn("google", "code", GOOGLE_REDIRECT, "verifier");
	}

	private Long signupAsTeacher() {
		SocialSignInResponse first = login(TEACHER_PROFILE);
		socialAuthService.signup(new SignupRequest(first.signupToken(), UserType.TEACHER, "김선생"));
		return userRepository.findByOauthProviderAndOauthProviderId(OAuthProvider.GOOGLE, "google-123")
				.orElseThrow().getId();
	}

	@Test
	@DisplayName("처음 로그인하면 토큰 없이 가입 토큰과 구글 이름을 준다.")
	void firstLoginRequiresSignup() {
		SocialSignInResponse response = login(TEACHER_PROFILE);

		assertEquals(SocialSignInStatus.SIGNUP_REQUIRED, response.status());
		assertNotNull(response.signupToken());
		assertEquals("Kim Teacher", response.suggestedName());
		assertNull(response.accessToken());
	}

	@Test
	@DisplayName("가입 신청 뒤에는 승인 전까지 로그인해도 토큰을 주지 않는다.")
	void pendingUserCannotSignIn() {
		signupAsTeacher();

		SocialSignInResponse response = login(TEACHER_PROFILE);

		assertEquals(SocialSignInStatus.PENDING, response.status());
		assertNull(response.accessToken());
		UserEntity saved = userRepository.findByOauthProviderAndOauthProviderId(OAuthProvider.GOOGLE, "google-123").orElseThrow();
		assertEquals("김선생", saved.getName());
		assertNull(saved.getStudentNumber());
	}

	@Test
	@DisplayName("학생회가 승인하면 로그인할 때 토큰을 준다.")
	void approvedUserSignsIn() {
		Long userId = signupAsTeacher();
		signupRequestService.decide(userId, new SignupDecisionRequest(SignupStatus.APPROVED, null), Role.ADMIN);

		SocialSignInResponse response = login(TEACHER_PROFILE);

		assertEquals(SocialSignInStatus.SIGNED_IN, response.status());
		assertNotNull(response.accessToken());
		assertEquals("TEACHER", response.userType());
		assertNull(response.studentNumber());
	}

	@Test
	@DisplayName("거절되면 사유와 함께 가입 토큰을 주고, 다시 신청하면 승인 대기로 돌아간다.")
	void rejectedUserCanReapply() {
		Long userId = signupAsTeacher();
		signupRequestService.decide(userId, new SignupDecisionRequest(SignupStatus.REJECTED, "실명으로 신청해 주세요"), Role.ADMIN);

		SocialSignInResponse rejected = login(TEACHER_PROFILE);
		assertEquals(SocialSignInStatus.REJECTED, rejected.status());
		assertEquals("실명으로 신청해 주세요", rejected.rejectionReason());
		assertEquals("김선생", rejected.suggestedName());

		SocialSignInResponse reapplied = socialAuthService.signup(
				new SignupRequest(rejected.signupToken(), UserType.GRADUATE, "김졸업"));

		assertEquals(SocialSignInStatus.PENDING, reapplied.status());
		UserEntity user = userRepository.findById(userId).orElseThrow();
		assertEquals(SignupStatus.PENDING, user.getSignupStatus());
		assertEquals(UserType.GRADUATE, user.getUserType());
		assertNull(user.getSignupRejectionReason());
	}

	@Test
	@DisplayName("승인된 계정은 다시 가입 신청할 수 없다.")
	void approvedUserCannotSignupAgain() {
		SocialSignInResponse first = login(TEACHER_PROFILE);
		socialAuthService.signup(new SignupRequest(first.signupToken(), UserType.TEACHER, "김선생"));
		Long userId = userRepository.findByOauthProviderAndOauthProviderId(OAuthProvider.GOOGLE, "google-123").orElseThrow().getId();
		signupRequestService.decide(userId, new SignupDecisionRequest(SignupStatus.APPROVED, null), Role.ADMIN);

		var exception = assertThrows(ResponseStatusException.class, () -> socialAuthService.signup(
				new SignupRequest(first.signupToken(), UserType.TEACHER, "김선생")));
		assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
	}

	@Test
	@DisplayName("학생 구분으로는 가입 신청할 수 없다.")
	void signupRejectsStudentType() {
		SocialSignInResponse first = login(TEACHER_PROFILE);

		var exception = assertThrows(ResponseStatusException.class, () -> socialAuthService.signup(
				new SignupRequest(first.signupToken(), UserType.STUDENT, "학생")));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("가입 토큰이 아니면 거절한다.")
	void signupRejectsInvalidToken() {
		var exception = assertThrows(ResponseStatusException.class, () -> socialAuthService.signup(
				new SignupRequest("not-a-token", UserType.TEACHER, "김선생")));
		assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
	}

	@Test
	@DisplayName("기존 학생 계정과 이메일이 겹치면 이메일 없이 가입 신청을 저장한다.")
	void signupDropsDuplicatedEmail() {
		userRepository.save(new UserEntity("graduate@gsm.hs.kr", "졸업생", "3108", Role.USER));
		SocialProfile graduate = new SocialProfile(OAuthProvider.GOOGLE, "google-999", "graduate@gsm.hs.kr", "졸업생");

		SocialSignInResponse first = login(graduate);
		socialAuthService.signup(new SignupRequest(first.signupToken(), UserType.GRADUATE, "졸업생"));

		UserEntity saved = userRepository.findByOauthProviderAndOauthProviderId(OAuthProvider.GOOGLE, "google-999").orElseThrow();
		assertNull(saved.getEmail());
	}

	@Test
	@DisplayName("거절된 사용자는 리프레시 토큰으로 다시 토큰을 받을 수 없다.")
	void refreshRejectsRejectedUser() {
		Long userId = signupAsTeacher();
		signupRequestService.decide(userId, new SignupDecisionRequest(SignupStatus.APPROVED, null), Role.ADMIN);
		SocialSignInResponse signedIn = login(TEACHER_PROFILE);
		UserEntity user = userRepository.findById(userId).orElseThrow();
		user.decideSignup(SignupStatus.REJECTED, null);
		userRepository.save(user);

		var exception = assertThrows(ResponseStatusException.class,
				() -> authService.refresh(new RefreshTokenRequest(signedIn.refreshToken())));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("학생회가 아니면 가입 신청을 볼 수 없다.")
	void signupRequestsRequireAdmin() {
		var exception = assertThrows(ResponseStatusException.class,
				() -> signupRequestService.getSignupRequests(SignupStatus.PENDING, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("가입 신청 목록은 상태별로 보고, 학생 계정은 나오지 않는다.")
	void signupRequestsByStatus() {
		userRepository.save(new UserEntity("student@gsm.hs.kr", "학생", "1101", Role.USER));
		Long userId = signupAsTeacher();

		assertEquals(1, signupRequestService.getSignupRequests(null, Role.ADMIN).size());
		signupRequestService.decide(userId, new SignupDecisionRequest(SignupStatus.APPROVED, null), Role.ADMIN);
		assertEquals(0, signupRequestService.getSignupRequests(SignupStatus.PENDING, Role.ADMIN).size());
		assertEquals(1, signupRequestService.getSignupRequests(SignupStatus.APPROVED, Role.ADMIN).size());
	}

	@Test
	@DisplayName("연사 검색에는 승인 전인 가입 신청자가 나오지 않고, 승인되면 나온다.")
	void speakerSearchHidesPendingUsers() {
		Long userId = signupAsTeacher();
		assertTrue(userService.searchUsers("김선생").isEmpty());

		signupRequestService.decide(userId, new SignupDecisionRequest(SignupStatus.APPROVED, null), Role.ADMIN);
		List<UserSummaryResponse> found = userService.searchUsers("김선생");

		assertEquals(1, found.size());
		assertEquals("TEACHER", found.get(0).userType());
	}

	@Test
	@DisplayName("키를 넣지 않은 로그인(카카오)은 준비 중으로 막는다.")
	void unconfiguredProviderIsUnavailable() {
		var exception = assertThrows(ResponseStatusException.class,
				() -> socialAuthService.createLoginRedirect("kakao", "http://localhost:3000/oauth/kakao/callback"));
		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
	}

	@Test
	@DisplayName("등록하지 않은 redirectUri는 거절한다.")
	void loginRejectsUnknownRedirectUri() {
		var exception = assertThrows(ResponseStatusException.class,
				() -> socialAuthService.createLoginRedirect("google", "https://evil.example.com/callback"));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("다른 제공자 콜백에서 만든 state는 받지 않는다.")
	void callbackRejectsStateFromOtherProvider() {
		when(socialOAuthClient.authorizationUrl(eq(OAuthProvider.GOOGLE), anyString(), anyString(), anyString()))
				.thenReturn("https://accounts.google.com/o/oauth2/v2/auth");
		URI location = socialAuthService.createLoginRedirect("google", GOOGLE_REDIRECT);
		assertNotNull(location);

		var exception = assertThrows(ResponseStatusException.class,
				() -> socialAuthService.completeLogin("google", "code", "kakao.some-state"));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}
}
