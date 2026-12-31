package com.example.rels.user.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;
import com.example.rels.domain.user.service.UserService;

@ExtendWith(MockitoExtension.class)
class UserServiceTutorialTest {

	@Mock
	private UserRepository userRepository;

	@Test
	@DisplayName("튜토리얼을 끝내면 계정에 남고, 다시 불러도 처음 끝낸 시각을 유지한다.")
	void completeTutorialOnce() {
		UserEntity user = new UserEntity("s@test.com", "학생", "1101", Role.USER);
		when(userRepository.findById(1L)).thenReturn(Optional.of(user));
		UserService service = new UserService(userRepository);
		assertFalse(user.isTutorialCompleted());

		service.completeTutorial(1L);
		LocalDateTime first = (LocalDateTime) ReflectionTestUtils.getField(user, "tutorialCompletedAt");
		service.completeTutorial(1L);

		assertTrue(user.isTutorialCompleted());
		assertEquals(first, ReflectionTestUtils.getField(user, "tutorialCompletedAt"));
	}
}
