package com.example.rels.domain.lecture.entity;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 체크리스트 선택지(질문의 선택지, 답변에서 고른 선택지)를 한 컬럼에 JSON 배열로 저장한다.
 * 선택지에 쉼표가 들어가도 깨지지 않게 JSON을 쓴다. 비어 있으면 null로 저장한다.
 */
@Converter
public class SurveyOptionsConverter implements AttributeConverter<List<String>, String> {

	private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
	private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
	};

	@Override
	public String convertToDatabaseColumn(List<String> options) {
		if (options == null || options.isEmpty()) {
			return null;
		}
		try {
			return OBJECT_MAPPER.writeValueAsString(options);
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("선택지를 저장할 수 없습니다.", e);
		}
	}

	@Override
	public List<String> convertToEntityAttribute(String value) {
		if (value == null || value.isBlank()) {
			return new ArrayList<>();
		}
		try {
			return new ArrayList<>(OBJECT_MAPPER.readValue(value, STRING_LIST));
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("선택지를 읽을 수 없습니다.", e);
		}
	}
}
