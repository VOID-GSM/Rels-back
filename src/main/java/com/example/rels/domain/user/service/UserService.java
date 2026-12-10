package com.example.rels.domain.user.service;

import java.util.List;

import org.springframework.data.domain.PageRequest;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.rels.domain.user.dto.UserSummaryResponse;
import com.example.rels.domain.user.repository.UserRepository;

@Service
public class UserService {

	private final UserRepository userRepository;

	public UserService(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	/**
	 * 연사자를 고르려면 이름이나 학번으로 사람을 찾아야 한다.
	 * 검색어가 비면 전교생 명부가 그대로 흘러나오므로 빈 목록을 돌려준다. 승인된 선생님·졸업생도 함께 찾는다.
	 */
	@Transactional(readOnly = true)
	public List<UserSummaryResponse> searchUsers(String keyword) {
		if (keyword == null || keyword.isBlank()) {
			return List.of();
		}

		// LIKE 와일드카드를 그대로 받으면 전체 명부가 나오므로 지운다.
		String trimmed = keyword.trim().replace("%", "").replace("_", "");
		if (trimmed.isEmpty()) {
			return List.of();
		}

		return userRepository.searchSpeakers(trimmed, PageRequest.of(0, 20)).stream()
				.map(user -> new UserSummaryResponse(user.getId(), user.getName(), user.getStudentNumber(),
						user.getUserType().name()))
				.toList();
	}
}
