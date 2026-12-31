package com.example.rels.domain.lecture.service;

import java.util.Optional;

import org.springframework.core.io.Resource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * PPT 자료의 첫 장 미리보기 이미지를 만들고 꺼낸다. 만든 이미지는 원본 옆에 파일로 남겨 다시 그리지 않는다.
 * 업로드 직후에는 백그라운드에서 미리 만들어 두고, 이 기능 전에 올린 자료는 처음 볼 때 만든다.
 */
@Component
public class LectureMaterialPreviews {

	private final LectureMaterialStorage storage;
	private final SlidePreviewRenderer renderer;

	public LectureMaterialPreviews(LectureMaterialStorage storage, SlidePreviewRenderer renderer) {
		this.storage = storage;
		this.renderer = renderer;
	}

	/** 업로드가 커밋된 뒤 불린다. 업로드 응답을 기다리게 하지 않으려고 별도 스레드에서 그린다. */
	@Async
	public void generateInBackground(Long lectureId, String storedName) {
		getOrCreate(lectureId, storedName);
	}

	/**
	 * 만들어 둔 이미지가 있으면 그것을, 없으면 지금 그려서 돌려준다. 그릴 수 없는 자료면 빈 값이다.
	 * 지금 그리는 경우는 이 기능 전에 올린 자료나 백그라운드 생성이 끝나기 전에 연 경우뿐이다.
	 */
	public Optional<Resource> getOrCreate(Long lectureId, String storedName) {
		Optional<Resource> cached = storage.loadPreview(lectureId, storedName);
		if (cached.isPresent()) {
			return cached;
		}
		return renderer.renderFirstSlide(storage.pathOf(lectureId, storedName))
				.flatMap(png -> {
					storage.savePreview(lectureId, storedName, png);
					return storage.loadPreview(lectureId, storedName);
				});
	}
}
