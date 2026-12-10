package com.example.rels.domain.auth.service;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.auth.dto.SignupRequest;
import com.example.rels.domain.auth.dto.SocialSignInResponse;
import com.example.rels.domain.auth.social.SignupTokenProvider;
import com.example.rels.domain.auth.social.SocialOAuthClient;
import com.example.rels.domain.auth.social.SocialOAuthProperties;
import com.example.rels.domain.auth.social.SocialProfile;
import com.example.rels.domain.auth.store.OAuthStateStore;
import com.example.rels.domain.user.entity.OAuthProvider;
import com.example.rels.domain.user.entity.SignupStatus;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.entity.UserType;
import com.example.rels.domain.user.repository.UserRepository;

/**
 * 선생님·졸업생의 구글·카카오 로그인과 가입 신청.
 * 처음 온 사람은 가입 신청(이름, 구분)을 하고, 학생회가 승인해야 토큰을 받는다. 거절돼도 다시 신청할 수 있다.
 */
@Service
public class SocialAuthService {

	private static final Duration STATE_TTL = Duration.ofMinutes(5);
	private static final SecureRandom RANDOM = new SecureRandom();

	private final SocialOAuthClient socialOAuthClient;
	private final SocialOAuthProperties properties;
	private final OAuthStateStore oauthStateStore;
	private final SignupTokenProvider signupTokenProvider;
	private final UserRepository userRepository;
	private final AuthService authService;
	private final TransactionTemplate transactionTemplate;

	public SocialAuthService(SocialOAuthClient socialOAuthClient,
							 SocialOAuthProperties properties,
							 OAuthStateStore oauthStateStore,
							 SignupTokenProvider signupTokenProvider,
							 UserRepository userRepository,
							 AuthService authService,
							 TransactionTemplate transactionTemplate) {
		this.socialOAuthClient = socialOAuthClient;
		this.properties = properties;
		this.oauthStateStore = oauthStateStore;
		this.signupTokenProvider = signupTokenProvider;
		this.userRepository = userRepository;
		this.authService = authService;
		this.transactionTemplate = transactionTemplate;
	}

	/** 구글·카카오 로그인 화면 주소. state 앞에 제공자를 붙여 다른 제공자 콜백에서 못 쓰게 한다. */
	public URI createLoginRedirect(String providerPath, String redirectUri) {
		OAuthProvider provider = requireProvider(providerPath);
		assertAllowedRedirectUri(provider, redirectUri);

		String state = provider.pathName() + "." + UUID.randomUUID();
		String codeVerifier = newCodeVerifier();
		oauthStateStore.save(state, redirectUri, codeVerifier, STATE_TTL);
		return URI.create(socialOAuthClient.authorizationUrl(provider, redirectUri, state, codeVerifier));
	}

	/** 콜백. start에서 저장한 state로 redirectUri와 codeVerifier를 찾는다. */
	public SocialSignInResponse completeLogin(String providerPath, String code, String state) {
		OAuthProvider provider = requireProvider(providerPath);
		if (code == null || code.isBlank() || state == null || state.isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "code/state 값이 필요합니다.");
		}
		OAuthStateStore.LoginState loginState = Optional.of(state)
				.filter(value -> value.startsWith(provider.pathName() + "."))
				.flatMap(oauthStateStore::peek)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "state가 유효하지 않거나 만료되었습니다."));

		SocialSignInResponse response = signIn(provider, code, loginState.redirectUri(), loginState.codeVerifier());
		oauthStateStore.remove(state);
		return response;
	}

	/** 프론트가 인가 코드를 직접 받아 온 경우. */
	public SocialSignInResponse signIn(String providerPath, String code, String redirectUri, String codeVerifier) {
		OAuthProvider provider = requireProvider(providerPath);
		assertAllowedRedirectUri(provider, redirectUri);
		return signIn(provider, code, redirectUri, codeVerifier);
	}

	/** 가입 신청(처음, 승인 대기 중 수정, 거절 뒤 재신청). 승인된 계정은 다시 신청할 수 없다. */
	@Transactional
	public SocialSignInResponse signup(SignupRequest request) {
		if (request.userType() == UserType.STUDENT) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "학생은 DataGSM으로 로그인해 주세요.");
		}
		SocialProfile profile = signupTokenProvider.parse(request.signupToken());
		String name = request.name().trim();
		LocalDateTime now = LocalDateTime.now();

		Optional<UserEntity> existing = userRepository.findByOauthProviderAndOauthProviderId(
				profile.provider(), profile.providerId());
		if (existing.isPresent()) {
			UserEntity user = existing.get();
			if (user.isApproved()) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 승인된 계정입니다. 다시 로그인해 주세요.");
			}
			user.reapply(name, request.userType(), now);
			return SocialSignInResponse.pending();
		}

		// 졸업생이 재학 때 쓰던 학교 메일로 가입하면 기존 학생 계정과 이메일이 겹친다. 이메일 없이 저장한다.
		String email = profile.email() != null && userRepository.existsByEmail(profile.email()) ? null : profile.email();
		userRepository.save(UserEntity.signupRequest(profile.provider(), profile.providerId(), email, name,
				request.userType(), now));
		return SocialSignInResponse.pending();
	}

	private SocialSignInResponse signIn(OAuthProvider provider, String code, String redirectUri, String codeVerifier) {
		// 외부 호출 동안 DB 커넥션을 잡지 않도록 저장 단계만 트랜잭션으로 묶는다.
		SocialProfile profile = socialOAuthClient.fetchProfile(provider, code, redirectUri, codeVerifier);
		return transactionTemplate.execute(status -> resolve(profile));
	}

	private SocialSignInResponse resolve(SocialProfile profile) {
		Optional<UserEntity> found = userRepository.findByOauthProviderAndOauthProviderId(
				profile.provider(), profile.providerId());
		if (found.isEmpty()) {
			return SocialSignInResponse.signupRequired(signupTokenProvider.create(profile), profile.name());
		}
		UserEntity user = found.get();
		SignupStatus status = user.getSignupStatus();
		if (status == SignupStatus.PENDING) {
			return SocialSignInResponse.pending();
		}
		if (status == SignupStatus.REJECTED) {
			// 재신청할 때는 지난번에 적은 이름을 기본값으로 보여 준다.
			return SocialSignInResponse.rejected(signupTokenProvider.create(profile), user.getName(),
					user.getSignupRejectionReason());
		}
		return SocialSignInResponse.signedIn(authService.issueTokens(user));
	}

	private OAuthProvider requireProvider(String providerPath) {
		OAuthProvider provider = OAuthProvider.fromPath(providerPath)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "지원하지 않는 로그인입니다."));
		if (!properties.get(provider).isConfigured()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "아직 준비되지 않은 로그인입니다.");
		}
		return provider;
	}

	private void assertAllowedRedirectUri(OAuthProvider provider, String redirectUri) {
		if (redirectUri == null || !properties.get(provider).redirectUris().contains(redirectUri)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "허용되지 않은 redirectUri입니다.");
		}
	}

	private static String newCodeVerifier() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
