package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.example.rels.domain.lecture.entity.LectureTagsConverter;
import com.example.rels.domain.lecture.entity.TargetGradesConverter;

class LectureConvertersTest {

    private final TargetGradesConverter gradesConverter = new TargetGradesConverter();
    private final LectureTagsConverter tagsConverter = new LectureTagsConverter();

    @Test
    @DisplayName("중점 학년은 정렬된 \"2,3\"으로 저장하고 다시 읽는다")
    void targetGradesRoundTrip() {
        String column = gradesConverter.convertToDatabaseColumn(Set.of(3, 2));

        assertEquals("2,3", column);
        assertEquals(Set.of(2, 3), gradesConverter.convertToEntityAttribute(column));
    }

    @Test
    @DisplayName("쉼표가 들어간 태그도 JSON으로 저장해 그대로 읽는다")
    void tagsRoundTripWithComma() {
        List<String> tags = List.of("Spring", "AI, 데이터");

        assertEquals(tags, tagsConverter.convertToEntityAttribute(tagsConverter.convertToDatabaseColumn(tags)));
    }

    @Test
    @DisplayName("비어 있으면 null로 저장하고, null은 빈 값으로 읽는다")
    void emptyValuesAreStoredAsNull() {
        assertNull(gradesConverter.convertToDatabaseColumn(Set.of()));
        assertNull(tagsConverter.convertToDatabaseColumn(List.of()));
        assertEquals(Set.of(), gradesConverter.convertToEntityAttribute(null));
        assertEquals(List.of(), tagsConverter.convertToEntityAttribute(null));
    }
}
