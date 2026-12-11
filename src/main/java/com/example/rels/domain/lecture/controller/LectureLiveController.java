package com.example.rels.domain.lecture.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.request.LiveStartRequest;
import com.example.rels.domain.lecture.dto.response.LiveStatusResponse;
import com.example.rels.domain.lecture.dto.response.LiveTokenResponse;
import com.example.rels.domain.lecture.service.LectureLiveService;
import com.example.rels.global.security.AuthenticatedUser;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/lectures/{lectureId}/live")
public class LectureLiveController {

	private final LectureLiveService lectureLiveService;

	public LectureLiveController(LectureLiveService lectureLiveService) {
		this.lectureLiveService = lectureLiveService;
	}

	@GetMapping
	public LiveStatusResponse getStatus(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		return lectureLiveService.getStatus(lectureId, user.userId(), user.role());
	}

	@PostMapping("/start")
	public LiveStatusResponse start(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@Valid @RequestBody LiveStartRequest request) {
		AuthenticatedUser user = requireUser(currentUser);
		return lectureLiveService.start(lectureId, user.userId(), request);
	}

	@PostMapping("/end")
	public LiveStatusResponse end(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		return lectureLiveService.end(lectureId, user.userId(), user.role());
	}

	@PostMapping("/token")
	public LiveTokenResponse issueToken(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		return lectureLiveService.issueToken(lectureId, user.userId(), user.role());
	}

	private AuthenticatedUser requireUser(AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}
		return currentUser;
	}
}
