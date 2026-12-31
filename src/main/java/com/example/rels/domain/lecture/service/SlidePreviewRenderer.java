package com.example.rels.domain.lecture.service;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import org.apache.poi.sl.usermodel.Slide;
import org.apache.poi.sl.usermodel.SlideShow;
import org.apache.poi.sl.usermodel.SlideShowFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * PPT(.ppt, .pptx) 첫 장을 PNG 이미지로 그린다. 별도 프로그램 없이 Apache POI로 그려서
 * 글꼴·효과가 원본과 조금 다를 수 있다. 한글이 네모로 나오지 않으려면 서버에 한글 글꼴(fonts-nanum)이 있어야 한다.
 *
 * PPT를 통째로 메모리에 올려서, 큰 파일은 건너뛰고 한 번에 하나씩만 그린다(서버 메모리 보호).
 * 실패하면 빈 값을 돌려주고, 그 자료는 미리보기 없이 다운로드만 된다.
 */
@Component
public class SlidePreviewRenderer {

	private static final Logger log = LoggerFactory.getLogger(SlidePreviewRenderer.class);
	private static final int TARGET_WIDTH = 1280;
	static final long MAX_SOURCE_BYTES = 30L * 1024 * 1024;
	private static final long WAIT_SECONDS = 20;

	private final Semaphore permits = new Semaphore(1);

	public Optional<byte[]> renderFirstSlide(Path source) {
		try {
			if (!Files.isRegularFile(source) || Files.size(source) > MAX_SOURCE_BYTES) {
				return Optional.empty();
			}
			if (!permits.tryAcquire(WAIT_SECONDS, TimeUnit.SECONDS)) {
				log.warn("미리보기를 그리는 요청이 밀려 건너뜀: {}", source.getFileName());
				return Optional.empty();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Optional.empty();
		} catch (Exception e) {
			return Optional.empty();
		}

		try (InputStream in = Files.newInputStream(source);
			 SlideShow<?, ?> slideShow = SlideShowFactory.create(in)) {
			List<? extends Slide<?, ?>> slides = slideShow.getSlides();
			if (slides.isEmpty()) {
				return Optional.empty();
			}
			Dimension page = slideShow.getPageSize();
			double scale = (double) TARGET_WIDTH / page.getWidth();
			int width = TARGET_WIDTH;
			int height = (int) Math.round(page.getHeight() * scale);

			BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
			Graphics2D graphics = image.createGraphics();
			try {
				graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
				graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
				graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
				graphics.setPaint(Color.WHITE);
				graphics.fillRect(0, 0, width, height);
				graphics.scale(scale, scale);
				slides.get(0).draw(graphics);
			} finally {
				graphics.dispose();
			}

			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, "png", out);
			return Optional.of(out.toByteArray());
		} catch (Exception e) {
			log.warn("PPT 첫 장 미리보기를 그리지 못함: {}", source.getFileName(), e);
			return Optional.empty();
		} finally {
			permits.release();
		}
	}
}
