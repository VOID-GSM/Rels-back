package com.example.rels.domain.user.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.user.dto.SignupDecisionRequest;
import com.example.rels.domain.user.dto.SignupRequestResponse;
import com.example.rels.domain.user.entity.SignupStatus;
import com.example.rels.domain.user.service.SignupRequestService;
import com.example.rels.global.security.AuthenticatedUser;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/admin/signup-requests")
public class SignupRequestController {

	private final SignupRequestService signupRequestService;

	public SignupRequestController(SignupRequestService signupRequestService) {
		this.signupRequestService = signupRequestService;
	}

	@GetMapping
	public List<SignupRequestResponse> getSignupRequests(
			@RequestParam(required = false) SignupStatus status,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		return signupRequestService.getSignupRequests(status, requireUser(currentUser).role());
	}

	@PatchMapping("/{userId}")
	public SignupRequestResponse decide(
			@PathVariable Long userId,
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@Valid @RequestBody SignupDecisionRequest request) {
		return signupRequestService.decide(userId, request, requireUser(currentUser).role());
	}

	private AuthenticatedUser requireUser(AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}
		return currentUser;
	}
}
