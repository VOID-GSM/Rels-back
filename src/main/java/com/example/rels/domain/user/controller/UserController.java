package com.example.rels.domain.user.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.user.dto.UserSummaryResponse;
import com.example.rels.domain.user.service.UserService;
import com.example.rels.global.security.AuthenticatedUser;

@RestController
@RequestMapping("/api/users")
public class UserController {

	private final UserService userService;

	public UserController(UserService userService) {
		this.userService = userService;
	}

	/** 연사자 선택용 사용자 검색. 이름 또는 학번 일부로 찾는다. */
	@GetMapping
	public List<UserSummaryResponse> searchUsers(
			@RequestParam(name = "keyword", required = false) String keyword) {
		return userService.searchUsers(keyword);
	}

	/** 첫 로그인 튜토리얼을 끝냈다고 남긴다(건너뛰기 포함). 여러 번 불러도 결과가 같다. */
	@PatchMapping("/me/tutorial")
	public ResponseEntity<Void> completeTutorial(@AuthenticationPrincipal AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}
		userService.completeTutorial(currentUser.userId());
		return ResponseEntity.noContent().build();
	}
}
