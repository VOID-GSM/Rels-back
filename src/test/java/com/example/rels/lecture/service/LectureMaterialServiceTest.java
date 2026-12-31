package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.awt.Rectangle;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.junit.jupiter.api.BeforeAll;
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
import com.example.rels.domain.lecture.service.LectureMaterialPreviews;
import com.example.rels.domain.lecture.service.LectureMaterialService;
import com.example.rels.domain.lecture.service.LectureMaterialStorage;
import com.example.rels.domain.lecture.service.SlidePreviewRenderer;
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

	@BeforeAll
	static void headless() {
		System.setProperty("java.awt.headless", "true");
	}

	@BeforeEach
	void setUp() {
		storage = new LectureMaterialStorage(uploadDir.toString());
		service = new LectureMaterialService(materialRepository, userRepository, new LectureAccessValidator(lectureRepository), storage,
				new LectureMaterialPreviews(storage, new SlidePreviewRenderer()));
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

	/** 글자가 있는 한 장짜리 PPTX를 강연 폴더에 만든다. */
	private String savePptx(String storedName) throws Exception {
		Path dir = Files.createDirectories(uploadDir.resolve("10"));
		try (XMLSlideShow show = new XMLSlideShow(); OutputStream out = Files.newOutputStream(dir.resolve(storedName))) {
			XSLFSlide slide = show.createSlide();
			XSLFTextBox box = slide.createTextBox();
			box.setAnchor(new Rectangle(50, 50, 500, 100));
			box.setText("Rels 발표");
			show.write(out);
		}
		return storedName;
	}

	@Test
	@DisplayName("PDF 미리보기는 원본 PDF를 그대로 준다.")
	void previewPdfReturnsOriginal() {
		String storedName = storage.save(10L, file("a.pdf"), "pdf");
		LectureMaterialEntity material = new LectureMaterialEntity(lecture, speaker, "a.pdf", storedName, "application/pdf", 3);
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		when(materialRepository.findByIdAndLectureId(5L, 10L)).thenReturn(Optional.of(material));

		var file = service.preview(10L, 5L, 2L, Role.USER);

		assertEquals("application/pdf", file.contentType());
		assertEquals("a.pdf", file.originalName());
	}

	@Test
	@DisplayName("PPT 미리보기는 첫 장을 PNG로 그려 주고, 만든 이미지를 파일로 남겨 다시 쓴다.")
	void previewPptRendersFirstSlideAndCaches() throws Exception {
		String storedName = savePptx("deck.pptx");
		LectureMaterialEntity material = new LectureMaterialEntity(lecture, speaker, "발표.pptx", storedName,
				"application/vnd.openxmlformats-officedocument.presentationml.presentation", 100);
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		when(materialRepository.findByIdAndLectureId(5L, 10L)).thenReturn(Optional.of(material));

		var file = service.preview(10L, 5L, 2L, Role.USER);

		assertEquals("image/png", file.contentType());
		assertEquals("발표.png", file.originalName());
		byte[] png;
		try (var in = file.resource().getInputStream()) {
			png = in.readAllBytes();
		}
		assertEquals((byte) 0x89, png[0]);
		assertEquals('P', png[1]);
		assertTrue(Files.exists(uploadDir.resolve("10").resolve(storedName + ".preview.png")));
	}

	@Test
	@DisplayName("그릴 수 없는 PPT는 미리보기가 404라서 다운로드로 확인한다.")
	void previewBrokenPptIsNotFound() {
		String storedName = storage.save(10L, file("broken.pptx"), "pptx");
		LectureMaterialEntity material = new LectureMaterialEntity(lecture, speaker, "broken.pptx", storedName,
				"application/vnd.openxmlformats-officedocument.presentationml.presentation", 3);
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		when(materialRepository.findByIdAndLectureId(5L, 10L)).thenReturn(Optional.of(material));

		var exception = assertThrows(ResponseStatusException.class, () -> service.preview(10L, 5L, 2L, Role.USER));

		assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
	}

	@Test
	@DisplayName("자료를 지우면 미리보기 이미지도 같이 지운다.")
	void deleteRemovesPreview() throws Exception {
		String storedName = savePptx("deck.pptx");
		Files.write(uploadDir.resolve("10").resolve(storedName + ".preview.png"), new byte[] {1});
		LectureMaterialEntity material = new LectureMaterialEntity(lecture, speaker, "deck.pptx", storedName,
				"application/vnd.openxmlformats-officedocument.presentationml.presentation", 100);
		when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		when(materialRepository.findByIdAndLectureId(5L, 10L)).thenReturn(Optional.of(material));

		service.delete(10L, 5L, 3L, Role.ADMIN);

		assertFalse(Files.exists(uploadDir.resolve("10").resolve(storedName + ".preview.png")));
	}
}
