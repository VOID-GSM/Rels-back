package com.example.rels.domain.lecture.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.request.SurveyAnswersRequest;
import com.example.rels.domain.lecture.dto.response.SurveyAnswerResponse;
import com.example.rels.domain.lecture.dto.response.SurveyRespondentResponse;
import com.example.rels.domain.lecture.service.LectureSurveyService;
import com.example.rels.global.security.AuthenticatedUser;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/lectures/{lectureId}/survey-answers")
public class LectureSurveyController {

	private final LectureSurveyService surveyService;

	public LectureSurveyController(LectureSurveyService surveyService) {
		this.surveyService = surveyService;
	}

	@PutMapping("/me")
	public List<SurveyAnswerResponse> submitMyAnswers(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@Valid @RequestBody SurveyAnswersRequest request) {
		AuthenticatedUser user = requireUser(currentUser);
		return surveyService.submitMyAnswers(lectureId, user.userId(), request);
	}

	@GetMapping("/me")
	public List<SurveyAnswerResponse> getMyAnswers(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		return surveyService.getMyAnswers(lectureId, user.userId());
	}

	@GetMapping
	public List<SurveyRespondentResponse> getAnswers(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		return surveyService.getAnswers(lectureId, user.userId(), user.role());
	}

	private AuthenticatedUser requireUser(AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}
		return currentUser;
	}
}
