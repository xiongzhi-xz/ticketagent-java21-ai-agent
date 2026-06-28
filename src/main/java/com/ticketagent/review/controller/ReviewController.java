package com.ticketagent.review.controller;

import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.common.R;
import com.ticketagent.review.dto.ReviewRequest;
import com.ticketagent.review.dto.ReviewResult;
import com.ticketagent.review.service.IngestService;
import com.ticketagent.review.service.ReviewService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

/**
 * 知识候选审核接口。
 *
 * 权限规则：仅 ADMIN 可审核知识候选、手动触发入库。
 */
@RestController
@RequestMapping("/api/candidates")
public class ReviewController {

    private final ReviewService reviewService;
    private final IngestService ingestService;

    public ReviewController(ReviewService reviewService, IngestService ingestService) {
        this.reviewService = reviewService;
        this.ingestService = ingestService;
    }

    /**
     * 审核知识候选（通过/驳回）。
     * POST /api/candidates/{id}/review
     */
    @PostMapping("/{id}/review")
    @PreAuthorize("hasRole('ADMIN')")
    public R<ReviewResult> review(@PathVariable Long id,
                                   @RequestBody ReviewRequest request) {
        Long reviewerId = resolveUserId();
        return R.ok(reviewService.review(id, reviewerId, request));
    }

    /**
     * 手动触发 Embedding 入库（用于入库失败的 APPROVED 候选重试）。
     * POST /api/candidates/{id}/ingest
     */
    @PostMapping("/{id}/ingest")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Long> ingest(@PathVariable Long id) {
        Long docId = ingestService.ingestCandidate(id);
        return R.ok(docId);
    }

    /**
     * 从 SecurityContext 解析用户 ID。
     * JwtAuthenticationFilter 将 userId（Long）设为 principal。
     */
    private Long resolveUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Long userId) {
            return userId;
        }
        throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
}
