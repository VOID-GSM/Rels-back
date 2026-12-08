package com.example.rels.domain.lecture.entity;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 중점 학년 {2, 3}을 강연 테이블의 한 컬럼에 "2,3"으로 저장한다.
 * 별도 테이블 없이 강연과 함께 읽혀서 목록 조회에 쿼리가 늘지 않는다. 비어 있으면 null(전체 학년)로 저장한다.
 */
@Converter
public class TargetGradesConverter implements AttributeConverter<Set<Integer>, String> {

	@Override
	public String convertToDatabaseColumn(Set<Integer> grades) {
		if (grades == null || grades.isEmpty()) {
			return null;
		}
		return new TreeSet<>(grades).stream().map(String::valueOf).collect(Collectors.joining(","));
	}

	@Override
	public Set<Integer> convertToEntityAttribute(String value) {
		if (value == null || value.isBlank()) {
			return new TreeSet<>();
		}
		return Arrays.stream(value.split(","))
				.map(String::trim)
				.filter(grade -> !grade.isEmpty())
				.map(Integer::valueOf)
				.collect(Collectors.toCollection(TreeSet::new));
	}
}
