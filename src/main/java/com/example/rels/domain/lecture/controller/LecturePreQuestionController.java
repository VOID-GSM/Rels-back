package com.example.rels.domain.lecture.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.request.PreQuestionRequest;
import com.example.rels.domain.lecture.dto.response.PreQuestionResponse;
import com.example.rels.domain.lecture.service.LecturePreQuestionService;
import com.example.rels.global.security.AuthenticatedUser;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/lectures/{lectureId}/pre-questions")
public class LecturePreQuestionController {

	private final LecturePreQuestionService preQuestionService;

	public LecturePreQuestionController(LecturePreQuestionService preQuestionService) {
		this.preQuestionService = preQuestionService;
	}

	@PostMapping
	public ResponseEntity<PreQuestionResponse> create(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@Valid @RequestBody PreQuestionRequest request) {
		AuthenticatedUser user = requireUser(currentUser);
		return ResponseEntity.status(HttpStatus.CREATED).body(preQuestionService.create(lectureId, user.userId(), request));
	}

	@GetMapping
	public List<PreQuestionResponse> getPreQuestions(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		return preQuestionService.getPreQuestions(lectureId, user.userId(), user.role());
	}

	@GetMapping("/me")
	public List<PreQuestionResponse> getMyPreQuestions(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		return preQuestionService.getMyPreQuestions(lectureId, user.userId());
	}

	@PatchMapping("/{preQuestionId}")
	public PreQuestionResponse update(
			@PathVariable Long lectureId,
			@PathVariable Long preQuestionId,
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@Valid @RequestBody PreQuestionRequest request) {
		AuthenticatedUser user = requireUser(currentUser);
		return preQuestionService.update(lectureId, preQuestionId, user.userId(), request);
	}

	@DeleteMapping("/{preQuestionId}")
	public ResponseEntity<Void> delete(
			@PathVariable Long lectureId,
			@PathVariable Long preQuestionId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		preQuestionService.delete(lectureId, preQuestionId, user.userId(), user.role());
		return ResponseEntity.noContent().build();
	}

	private AuthenticatedUser requireUser(AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}
		return currentUser;
	}
}
