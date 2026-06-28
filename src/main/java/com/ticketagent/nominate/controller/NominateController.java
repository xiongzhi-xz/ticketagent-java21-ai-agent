package com.ticketagent.nominate.controller;

import com.ticketagent.common.R;
import com.ticketagent.nominate.dto.CandidateDetail;
import com.ticketagent.nominate.dto.CandidateListItem;
import com.ticketagent.nominate.service.NominateService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 知识候选接口。
 *
 * 权限规则：
 * - AGENT/ADMIN 可查看候选列表
 * - 知识候选的生成由 TicketService.nominateKnowledge() 内部触发
 */
@RestController
@RequestMapping("/api/candidates")
public class NominateController {

    private final NominateService nominateService;

    public NominateController(NominateService nominateService) {
        this.nominateService = nominateService;
    }

    /**
     * 按状态查询知识候选列表。
     * GET /api/candidates?status=PENDING
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    public R<List<CandidateListItem>> list(@RequestParam(required = false) String status) {
        return R.ok(nominateService.listByStatus(status));
    }

    /**
     * 查询知识候选详情。
     * GET /api/candidates/{id}
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    public R<CandidateDetail> getDetail(@PathVariable Long id) {
        return R.ok(nominateService.getDetail(id));
    }

    /**
     * 查询某工单关联的知识候选。
     * GET /api/candidates/ticket/{ticketId}
     */
    @GetMapping("/ticket/{ticketId}")
    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    public R<List<CandidateListItem>> listByTicketId(@PathVariable Long ticketId) {
        return R.ok(nominateService.listByTicketId(ticketId));
    }
}
