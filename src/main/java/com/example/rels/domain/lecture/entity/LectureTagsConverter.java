package com.example.rels.domain.lecture.entity;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 태그 목록을 강연 테이블의 한 컬럼에 JSON 배열(["Spring","백엔드"])로 저장한다.
 * 태그 안에 쉼표가 들어가도 깨지지 않게 JSON을 쓴다. 비어 있으면 null로 저장한다.
 */
@Converter
public class LectureTagsConverter implements AttributeConverter<List<String>, String> {

	private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
	private static final TypeReference<List<String>> TAG_LIST = new TypeReference<>() {
	};

	@Override
	public String convertToDatabaseColumn(List<String> tags) {
		if (tags == null || tags.isEmpty()) {
			return null;
		}
		try {
			return OBJECT_MAPPER.writeValueAsString(tags);
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("태그를 저장할 수 없습니다.", e);
		}
	}

	@Override
	public List<String> convertToEntityAttribute(String value) {
		if (value == null || value.isBlank()) {
			return new ArrayList<>();
		}
		try {
			return new ArrayList<>(OBJECT_MAPPER.readValue(value, TAG_LIST));
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("저장된 태그를 읽을 수 없습니다.", e);
		}
	}
}
