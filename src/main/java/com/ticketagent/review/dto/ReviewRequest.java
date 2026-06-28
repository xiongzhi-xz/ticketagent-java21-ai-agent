package com.ticketagent.review.dto;

/**
 * 审核请求 DTO — 通过或驳回知识候选。
 */
public record ReviewRequest(
        String action  // "APPROVE" or "REJECT"
) {}
