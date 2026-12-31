package com.example.rels.domain.lecture.controller;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.response.LectureMaterialResponse;
import com.example.rels.domain.lecture.service.LectureMaterialService;
import com.example.rels.domain.lecture.service.LectureMaterialService.MaterialFile;
import com.example.rels.global.security.AuthenticatedUser;

@RestController
@RequestMapping("/api/lectures/{lectureId}/materials")
public class LectureMaterialController {

	private final LectureMaterialService materialService;

	public LectureMaterialController(LectureMaterialService materialService) {
		this.materialService = materialService;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<LectureMaterialResponse> upload(
			@PathVariable Long lectureId,
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@RequestPart("file") MultipartFile file) {
		AuthenticatedUser user = requireUser(currentUser);
		return ResponseEntity.status(HttpStatus.CREATED).body(materialService.upload(lectureId, user.userId(), file));
	}

	@GetMapping("/{materialId}")
	public ResponseEntity<Resource> download(
			@PathVariable Long lectureId,
			@PathVariable Long materialId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		MaterialFile file = materialService.download(lectureId, materialId, user.userId(), user.role());
		ContentDisposition disposition = ContentDisposition.attachment()
				.filename(file.originalName(), StandardCharsets.UTF_8)
				.build();
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(file.contentType()))
				.header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
				.body(file.resource());
	}

	/**
	 * 미리보기. PDF는 원본 PDF, PPT는 첫 장 PNG를 inline으로 준다(브라우저가 바로 보여 준다).
	 * PPT 미리보기를 만들 수 없으면 404이고, 그때는 다운로드로 확인한다.
	 */
	@GetMapping("/{materialId}/preview")
	public ResponseEntity<Resource> preview(
			@PathVariable Long lectureId,
			@PathVariable Long materialId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		MaterialFile file = materialService.preview(lectureId, materialId, user.userId(), user.role());
		ContentDisposition disposition = ContentDisposition.inline()
				.filename(file.originalName(), StandardCharsets.UTF_8)
				.build();
		// 자료는 올린 뒤 바뀌지 않아(바꾸면 새 자료가 된다) 본인 브라우저에서만 1시간 캐시한다. 로그인 자료라 공용 캐시는 막는다.
		return ResponseEntity.ok()
				.cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
				.contentType(MediaType.parseMediaType(file.contentType()))
				.header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
				.body(file.resource());
	}

	@DeleteMapping("/{materialId}")
	public ResponseEntity<Void> delete(
			@PathVariable Long lectureId,
			@PathVariable Long materialId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		AuthenticatedUser user = requireUser(currentUser);
		materialService.delete(lectureId, materialId, user.userId(), user.role());
		return ResponseEntity.noContent().build();
	}

	private AuthenticatedUser requireUser(AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}
		return currentUser;
	}
}
