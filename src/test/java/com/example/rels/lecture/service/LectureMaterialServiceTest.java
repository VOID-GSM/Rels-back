package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.response.LectureMaterialResponse;
import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureMaterialEntity;
import com.example.rels.domain.lecture.repository.LectureMaterialRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.lecture.service.LectureAccessValidator;
import com.example.rels.domain.lecture.service.LectureMaterialService;
import com.example.rels.domain.lecture.service.LectureMaterialStorage;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class LectureMaterialServiceTest {

	@Mock
	private LectureMaterialRepository materialRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private LectureRepository lectureRepository;

	@TempDir
	Path uploadDir;

	private LectureMaterialService service;
	private LectureMaterialStorage storage;
	private UserEntity speaker;
	private LectureEntity lecture;

	@BeforeEach
	void setUp() {
		storage = new LectureMaterialStorage(uploadDir.toString());
		service = new LectureMaterialService(materialRepository, userRepository, new LectureAccessValidator(lectureRepository), storage);
		speaker = TestEntityFactory.createUser("speaker@test.com", "speaker", "1000000000", Role.USER, 1L);
		lecture = TestEntityFactory.createLecture("title", "description", speaker, "장소",
				LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusHours(12), 20, 10L);
		lecture.updateSpeakers(Set.of(speaker));
	}

	private MockMultipartFile file(String name) {
		return new MockMultipartFile("file", name, "application/octet-stream", new byte[] {1, 2, 3});
	}

	@Test
	@DisplayName("연사가 PPT를 올리면 서버 폴더에 UUID 이름으로 저장한다.")
	void uploadStoresFile() throws Exception {
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		when(lectureRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(lecture));
		when(materialRepository.countByLectureId(10L)).thenReturn(0L);
		when(userRepository.findById(1L)).thenReturn(Optional.of(speaker));
		when(materialRepository.save(any(LectureMaterialEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

		LectureMaterialResponse response = service.upload(10L, 1L, file("발표.PPTX"));

		assertEquals("발표.PPTX", response.originalName());
		assertEquals("application/vnd.openxmlformats-officedocument.presentationml.presentation", response.contentType());
		try (var files = Files.list(uploadDir.resolve("10"))) {
			assertEquals(1, files.count());
		}
	}

	@Test
	@DisplayName("연사가 아니면 자료를 올릴 수 없다.")
	void uploadRejectsNonSpeaker() {
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));

		var exception = assertThrows(ResponseStatusException.class, () -> service.upload(10L, 2L, file("a.pdf")));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("PPT, PDF가 아닌 파일은 거절한다.")
	void uploadRejectsOtherExtension() {
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));

		var exception = assertThrows(ResponseStatusException.class, () -> service.upload(10L, 1L, file("a.exe")));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("강연당 10개를 넘게 올릴 수 없다.")
	void uploadRejectsOverLimit() {
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		when(materialRepository.countByLectureId(10L)).thenReturn(10L);

		var exception = assertThrows(ResponseStatusException.class, () -> service.upload(10L, 1L, file("a.pdf")));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verify(lectureRepository, never()).findByIdForUpdate(10L);
		assertFalse(Files.exists(uploadDir.resolve("10")));
	}

	@Test
	@DisplayName("동시에 올려 락 안에서 다시 세었을 때 10개가 차 있으면 거절한다.")
	void uploadRechecksCountUnderLock() {
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		when(lectureRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(lecture));
		when(materialRepository.countByLectureId(10L)).thenReturn(9L, 10L);
		when(userRepository.findById(1L)).thenReturn(Optional.of(speaker));

		var exception = assertThrows(ResponseStatusException.class, () -> service.upload(10L, 1L, file("a.pdf")));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verify(materialRepository, never()).save(any());
	}

	@Test
	@DisplayName("승인된 강연의 자료는 로그인한 누구나 받는다.")
	void downloadAllowsAnyUserForApprovedLecture() {
		lecture.updateApprovalStatus(ApprovalStatus.APPROVED, null);
		String storedName = storage.save(10L, file("a.pdf"), "pdf");
		LectureMaterialEntity material = new LectureMaterialEntity(lecture, speaker, "a.pdf", storedName, "application/pdf", 3);
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		when(materialRepository.findByIdAndLectureId(5L, 10L)).thenReturn(Optional.of(material));

		var file = service.download(10L, 5L, 2L, Role.USER);

		assertEquals("a.pdf", file.originalName());
		assertTrue(file.resource().exists());
	}

	@Test
	@DisplayName("연사도 학생회도 아니면 자료를 지울 수 없다.")
	void deleteRejectsOthers() {
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));

		var exception = assertThrows(ResponseStatusException.class, () -> service.delete(10L, 5L, 2L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("학생회가 자료를 지우면 DB 행과 파일을 같이 지운다.")
	void deleteAllowsAdmin() {
		String storedName = storage.save(10L, file("a.pdf"), "pdf");
		LectureMaterialEntity material = new LectureMaterialEntity(lecture, speaker, "a.pdf", storedName, "application/pdf", 3);
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		when(materialRepository.findByIdAndLectureId(5L, 10L)).thenReturn(Optional.of(material));

		service.delete(10L, 5L, 3L, Role.ADMIN);

		verify(materialRepository).delete(material);
		assertFalse(Files.exists(uploadDir.resolve("10").resolve(storedName)));
	}
}
