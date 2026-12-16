package com.example.rels.domain.lecture.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.response.LiveApplicantResponse;
import com.example.rels.domain.lecture.service.LectureLiveApplicationService;
import com.example.rels.global.security.AuthenticatedUser;

@RestController
@RequestMapping("/api/lectures/{lectureId}/live/applications")
public class LectureLiveApplicationController {

	private final LectureLiveApplicationService liveApplicationService;

	public LectureLiveApplicationController(LectureLiveApplicationService liveApplicationService) {
		this.liveApplicationService = liveApplicationService;
	}

	@PostMapping
	public ResponseEntity<Void> apply(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		liveApplicationService.apply(lectureId, user.userId(), user.role());
		return ResponseEntity.status(HttpStatus.CREATED).build();
	}

	@DeleteMapping
	public ResponseEntity<Void> cancel(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		liveApplicationService.cancel(lectureId, requireUser(currentUser).userId());
		return ResponseEntity.noContent().build();
	}

	@GetMapping
	public List<LiveApplicantResponse> getApplicants(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		return liveApplicationService.getApplicants(lectureId, user.userId(), user.role());
	}

	private AuthenticatedUser requireUser(AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}
		return currentUser;
	}
}
