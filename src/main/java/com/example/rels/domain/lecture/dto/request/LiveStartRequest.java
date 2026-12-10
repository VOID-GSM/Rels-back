package com.example.rels.domain.lecture.dto.request;

import com.example.rels.domain.lecture.entity.LiveMode;

import jakarta.validation.constraints.NotNull;

public record LiveStartRequest(
		@NotNull LiveMode mode
) {
}
