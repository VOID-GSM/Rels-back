package com.example.rels.domain.user.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.auth.store.RefreshTokenRepository;
import com.example.rels.domain.user.dto.SignupDecisionRequest;
import com.example.rels.domain.user.dto.SignupRequestResponse;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.SignupStatus;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

/** 학생회가 선생님·졸업생 가입 신청을 보고 승인·거절한다. DataGSM 학생 계정은 대상이 아니다. */
@Service
public class SignupRequestService {

	private final UserRepository userRepository;
	private final RefreshTokenRepository refreshTokenRepository;

	public SignupRequestService(UserRepository userRepository, RefreshTokenRepository refreshTokenRepository) {
		this.userRepository = userRepository;
		this.refreshTokenRepository = refreshTokenRepository;
	}

	@Transactional(readOnly = true)
	public List<SignupRequestResponse> getSignupRequests(SignupStatus status, Role role) {
		validateAdmin(role);
		SignupStatus target = status == null ? SignupStatus.PENDING : status;
		return userRepository.findAllBySignupStatusOrderBySignupRequestedAtAscIdAsc(target).stream()
				.map(SignupRequestResponse::from)
				.toList();
	}

	/** 승인하면 다음 로그인부터 토큰을 받는다. 거절하면 이미 받은 리프레시 토큰도 지워 바로 로그아웃시킨다. */
	@Transactional
	public SignupRequestResponse decide(Long userId, SignupDecisionRequest request, Role role) {
		validateAdmin(role);
		if (request.status() == SignupStatus.PENDING) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "승인(APPROVED) 또는 거절(REJECTED)만 할 수 있습니다.");
		}
		UserEntity user = userRepository.findById(userId)
				.filter(found -> found.getOauthProvider() != null)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "가입 신청을 찾을 수 없습니다."));

		String reason = request.rejectionReason() == null || request.rejectionReason().isBlank()
				? null
				: request.rejectionReason().trim();
		user.decideSignup(request.status(), reason);
		if (request.status() == SignupStatus.REJECTED) {
			refreshTokenRepository.deleteByUserId(userId);
		}
		return SignupRequestResponse.from(user);
	}

	private void validateAdmin(Role role) {
		if (role != Role.ADMIN) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "학생회만 가입 신청을 관리할 수 있습니다.");
		}
	}
}
