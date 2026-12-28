package com.example.rels.domain.lecture.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.response.PrivateLectureRequestResponse;
import com.example.rels.domain.lecture.service.LecturePrivateRequestService;
import com.example.rels.global.security.AuthenticatedUser;

/** 사설 강연 신청 수락·거절. 개설자와 학생회만 쓴다. */
@RestController
@RequestMapping("/api/lectures/{lectureId}/requests")
public class LecturePrivateRequestController {

	private final LecturePrivateRequestService privateRequestService;

	public LecturePrivateRequestController(LecturePrivateRequestService privateRequestService) {
		this.privateRequestService = privateRequestService;
	}

	@GetMapping
	public List<PrivateLectureRequestResponse> getRequests(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		return privateRequestService.getRequests(lectureId, user.userId(), user.role());
	}

	@PostMapping("/{userId}/accept")
	public ResponseEntity<Void> accept(
			@PathVariable Long lectureId,
			@PathVariable Long userId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		privateRequestService.accept(lectureId, userId, user.userId(), user.role());
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/{userId}/reject")
	public ResponseEntity<Void> reject(
			@PathVariable Long lectureId,
			@PathVariable Long userId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		privateRequestService.reject(lectureId, userId, user.userId(), user.role());
		return ResponseEntity.noContent().build();
	}

	private AuthenticatedUser requireUser(AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}
		return currentUser;
	}
}
