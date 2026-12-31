package com.example.rels.domain.lecture.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * 강연 자료 파일을 서버 폴더({rels.upload.dir}/{강연 ID}/{UUID}.{확장자})에 저장한다.
 * 파일 삭제는 DB 커밋이 끝난 뒤에 한다. 롤백되면 방금 저장한 파일을 지운다.
 */
@Component
public class LectureMaterialStorage {

	private static final Logger log = LoggerFactory.getLogger(LectureMaterialStorage.class);

	private final Path rootDir;

	public LectureMaterialStorage(@Value("${rels.upload.dir:${user.home}/rels-uploads}") String uploadDir) {
		this.rootDir = Path.of(uploadDir).toAbsolutePath().normalize();
	}

	public String save(Long lectureId, MultipartFile file, String extension) {
		String storedName = UUID.randomUUID() + "." + extension;
		Path target = resolve(lectureId, storedName);
		try (InputStream in = file.getInputStream()) {
			Files.createDirectories(target.getParent());
			Files.copy(in, target);
		} catch (IOException e) {
			log.error("강연 자료 저장 실패: lectureId={}, storedName={}", lectureId, storedName, e);
			throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "파일을 저장하지 못했습니다.");
		}
		return storedName;
	}

	public Resource load(Long lectureId, String storedName) {
		Path path = resolve(lectureId, storedName);
		if (!Files.isRegularFile(path)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "파일을 찾을 수 없습니다.");
		}
		return new FileSystemResource(path);
	}

	/** 원본 파일 경로. 미리보기를 그릴 때 읽는다. */
	public Path pathOf(Long lectureId, String storedName) {
		return resolve(lectureId, storedName);
	}

	/** 만들어 둔 미리보기 이미지({저장 이름}.preview.png). 없으면 빈 값이다. */
	public Optional<Resource> loadPreview(Long lectureId, String storedName) {
		Path path = resolve(lectureId, previewName(storedName));
		return Files.isRegularFile(path) ? Optional.of(new FileSystemResource(path)) : Optional.empty();
	}

	/** 미리보기 이미지를 임시 파일에 쓴 뒤 옮긴다. 두 요청이 동시에 만들어도 반쯤 쓴 파일을 읽지 않는다. */
	public void savePreview(Long lectureId, String storedName, byte[] png) {
		Path target = resolve(lectureId, previewName(storedName));
		try {
			Files.createDirectories(target.getParent());
			Path temp = Files.createTempFile(target.getParent(), "preview-", ".tmp");
			Files.write(temp, png);
			Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			log.warn("강연 자료 미리보기 저장 실패: lectureId={}, storedName={}", lectureId, storedName, e);
		}
	}

	public void delete(Long lectureId, String storedName) {
		try {
			Files.deleteIfExists(resolve(lectureId, previewName(storedName)));
			Files.deleteIfExists(resolve(lectureId, storedName));
		} catch (IOException e) {
			log.warn("강연 자료 삭제 실패: lectureId={}, storedName={}", lectureId, storedName, e);
		}
	}

	public void deleteAll(Long lectureId) {
		try {
			FileSystemUtils.deleteRecursively(lectureDir(lectureId));
		} catch (IOException e) {
			log.warn("강연 자료 폴더 삭제 실패: lectureId={}", lectureId, e);
		}
	}

	/** DB에서 자료를 지운 트랜잭션이 커밋된 뒤에 파일을 지운다. */
	public void deleteAfterCommit(Long lectureId, String storedName) {
		runAfterCommit(() -> delete(lectureId, storedName));
	}

	/** 강연을 지운 트랜잭션이 커밋된 뒤에 그 강연의 자료 폴더를 통째로 지운다. */
	public void deleteAllAfterCommit(Long lectureId) {
		runAfterCommit(() -> deleteAll(lectureId));
	}

	/** 파일은 저장했는데 DB 저장이 롤백되면 파일만 남지 않게 지운다. */
	public void deleteIfRolledBack(Long lectureId, String storedName) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				if (status == STATUS_ROLLED_BACK) {
					delete(lectureId, storedName);
				}
			}
		});
	}

	/** 지금 트랜잭션이 커밋된 뒤에 실행한다. 트랜잭션 밖이면 바로 실행한다. */
	public void runAfterCommit(Runnable task) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			task.run();
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				task.run();
			}
		});
	}

	private String previewName(String storedName) {
		return storedName + ".preview.png";
	}

	private Path lectureDir(Long lectureId) {
		return rootDir.resolve(String.valueOf(lectureId));
	}

	private Path resolve(Long lectureId, String storedName) {
		Path path = lectureDir(lectureId).resolve(storedName).normalize();
		if (!path.startsWith(lectureDir(lectureId))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "잘못된 파일 경로입니다.");
		}
		return path;
	}
}
