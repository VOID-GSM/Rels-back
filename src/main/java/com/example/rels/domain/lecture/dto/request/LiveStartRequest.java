package com.example.rels.domain.lecture.dto.request;

import com.example.rels.domain.lecture.entity.LiveMode;

/** 송출 방식. 비우거나 본문 없이 보내면 강연 개설 때 정한 송출 방식으로 켠다. */
public record LiveStartRequest(
		LiveMode mode
) {
}
