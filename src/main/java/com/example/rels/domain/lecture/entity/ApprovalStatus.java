package com.example.rels.domain.lecture.entity;

public enum ApprovalStatus {
    PENDING,
    APPROVED,
    /** 정규 릴스가 승인 마감(목 16:20)까지 처리되지 않아 그 주 개설이 안 된 상태. 다시 승인할 수 없다. */
    EXPIRED
}
