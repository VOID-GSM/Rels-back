package com.example.rels.domain.lecture.service;

import java.util.Locale;
import java.util.Map;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.response.LectureMaterialResponse;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureMaterialEntity;
import com.example.rels.domain.lecture.repository.LectureMaterialRepository;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

@Service
public class LectureMaterialService {

	static final int MAX_MATERIAL_COUNT = 10;
	static final long MAX_FILE_SIZE = 50L * 1024 * 1024;

	static final String PDF_CONTENT_TYPE = "application/pdf";

	/** 허용 확장자와 응답에 쓸 Content-Type. 브라우저가 보낸 Content-Type은 믿지 않는다. */
	private static final Map<String, String> CONTENT_TYPES = Map.of(
			"ppt", "application/vnd.ms-powerpoint",
			"pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
			"pdf", "application/pdf");

	private final LectureMaterialRepository lectureMaterialRepository;
	private final UserRepository userRepository;
	private final LectureAccessValidator accessValidator;
	private final LectureMaterialStorage storage;
	private final LectureMaterialPreviews previews;

	public LectureMaterialService(LectureMaterialRepository lectureMaterialRepository,
								  UserRepository userRepository,
								  LectureAccessValidator accessValidator,
								  LectureMaterialStorage storage,
								  LectureMaterialPreviews previews) {
		this.lectureMaterialRepository = lectureMaterialRepository;
		this.userRepository = userRepository;
		this.accessValidator = accessValidator;
		this.storage = storage;
		this.previews = previews;
	}

	/**
	 * 연사만 올린다. 파일은 락 없이 먼저 저장하고, 강연에 락을 건 뒤에는 개수 확인과 DB 저장만 한다.
	 * 수강 신청도 같은 강연 락을 쓰므로 파일 복사 동안 신청이 막히지 않게 하려는 것이다.
	 * 락 안에서 10개를 넘으면 롤백되고, 미리 저장한 파일은 롤백 때 지운다.
	 */
	@Transactional
	public LectureMaterialResponse upload(Long lectureId, Long userId, MultipartFile file) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		if (!lecture.isSpeaker(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "연사만 자료를 올릴 수 있습니다.");
		}
		if (file == null || file.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "업로드할 파일이 없습니다.");
		}
		if (file.getSize() > MAX_FILE_SIZE) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "파일은 50MB 이하만 올릴 수 있습니다.");
		}
		String originalName = cleanFileName(file.getOriginalFilename());
		String extension = extensionOf(originalName);
		if (!CONTENT_TYPES.containsKey(extension)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PPT(.ppt, .pptx) 또는 PDF 파일만 올릴 수 있습니다.");
		}
		// 이미 가득 찼으면 파일을 쓰기 전에 거절한다. 동시에 올리는 경우는 아래 락 안에서 다시 본다.
		validateMaterialCount(lectureId);
		UserEntity uploader = userRepository.findById(userId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));

		String storedName = storage.save(lectureId, file, extension);
		storage.deleteIfRolledBack(lectureId, storedName);

		accessValidator.requireLectureForUpdate(lectureId);
		validateMaterialCount(lectureId);

		LectureMaterialEntity saved = lectureMaterialRepository.save(new LectureMaterialEntity(
				lecture, uploader, originalName, storedName, CONTENT_TYPES.get(extension), file.getSize()));
		if (!PDF_CONTENT_TYPE.equals(saved.getContentType())) {
			// PPT는 첫 장 미리보기를 커밋 뒤 백그라운드에서 미리 만들어 둔다.
			storage.runAfterCommit(() -> previews.generateInBackground(lectureId, storedName));
		}
		return LectureMaterialResponse.from(saved);
	}

	/**
	 * 미리보기. PDF는 원본을 그대로 주고(브라우저가 바로 연다), PPT는 첫 장 이미지(PNG)를 준다.
	 * 미리보기를 만들 수 없는 PPT(아주 큰 파일, 깨진 파일 등)는 404이고, 그 자료는 다운로드로 확인한다.
	 * 열람 규칙은 다운로드와 같다.
	 */
	public MaterialFile preview(Long lectureId, Long materialId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		accessValidator.validateApprovalVisibility(lecture, userId, role);
		LectureMaterialEntity material = requireMaterial(lectureId, materialId);
		if (PDF_CONTENT_TYPE.equals(material.getContentType())) {
			return new MaterialFile(storage.load(lectureId, material.getStoredName()),
					material.getOriginalName(), material.getContentType());
		}
		Resource image = previews.getOrCreate(lectureId, material.getStoredName())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "이 자료는 미리보기를 만들 수 없습니다. 다운로드 후 확인해 주세요."));
		return new MaterialFile(image, baseName(material.getOriginalName()) + ".png", "image/png");
	}

	private String baseName(String fileName) {
		int dot = fileName.lastIndexOf('.');
		return dot <= 0 ? fileName : fileName.substring(0, dot);
	}

	/** 로그인한 사람이면 누구나 받는다. 승인 전 강연은 기존 열람 규칙(연사·학생회만)을 따른다. */
	@Transactional(readOnly = true)
	public MaterialFile download(Long lectureId, Long materialId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		accessValidator.validateApprovalVisibility(lecture, userId, role);
		LectureMaterialEntity material = requireMaterial(lectureId, materialId);
		return new MaterialFile(storage.load(lectureId, material.getStoredName()),
				material.getOriginalName(), material.getContentType());
	}

	/** 연사와 학생회만 지운다. 파일은 DB 커밋 뒤에 지운다. */
	@Transactional
	public void delete(Long lectureId, Long materialId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		if (role != Role.ADMIN && !lecture.isSpeaker(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "연사 또는 학생회만 자료를 삭제할 수 있습니다.");
		}
		LectureMaterialEntity material = requireMaterial(lectureId, materialId);
		lectureMaterialRepository.delete(material);
		storage.deleteAfterCommit(lectureId, material.getStoredName());
	}

	private void validateMaterialCount(Long lectureId) {
		if (lectureMaterialRepository.countByLectureId(lectureId) >= MAX_MATERIAL_COUNT) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "자료는 강연당 최대 " + MAX_MATERIAL_COUNT + "개까지 올릴 수 있습니다.");
		}
	}

	private LectureMaterialEntity requireMaterial(Long lectureId, Long materialId) {
		return lectureMaterialRepository.findByIdAndLectureId(materialId, lectureId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "자료를 찾을 수 없습니다."));
	}

	/** 일부 브라우저가 보내는 전체 경로에서 파일 이름만 남긴다. */
	private String cleanFileName(String originalFilename) {
		if (originalFilename == null) {
			return "";
		}
		String name = originalFilename.substring(Math.max(originalFilename.lastIndexOf('/'), originalFilename.lastIndexOf('\\')) + 1).trim();
		return name.length() > 255 ? name.substring(name.length() - 255) : name;
	}

	private String extensionOf(String fileName) {
		int dot = fileName.lastIndexOf('.');
		return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
	}

	public record MaterialFile(Resource resource, String originalName, String contentType) {
	}
}
