package com.ticketagent.ticket.controller;

import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.common.R;
import com.ticketagent.ticket.dto.CloseRequest;
import com.ticketagent.ticket.dto.ResolveRequest;
import com.ticketagent.ticket.dto.TicketDetail;
import com.ticketagent.ticket.dto.TicketListItem;
import com.ticketagent.ticket.entity.TicketEvent;
import com.ticketagent.ticket.service.TicketService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 工单操作接口。
 *
 * 权限规则：
 * - AGENT 可认领、处理、提交答复
 * - ADMIN 可直接关闭工单
 * - USER 可查看自己提问产生的工单（通过 ask_record）
 */
@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    /**
     * 按状态查询工单列表。
     * GET /api/tickets?status=OPEN
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    public R<List<TicketListItem>> listByStatus(@RequestParam(defaultValue = "OPEN") String status) {
        return R.ok(ticketService.listByStatus(status));
    }

    /**
     * 查询当前坐席的工单列表。
     * GET /api/tickets/mine
     */
    @GetMapping("/mine")
    @PreAuthorize("hasRole('AGENT')")
    public R<List<TicketListItem>> listMine() {
        Long agentId = resolveUserId();
        return R.ok(ticketService.listByAssignee(agentId));
    }

    /**
     * 查询工单详情。
     * GET /api/tickets/{id}
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    public R<TicketDetail> getDetail(@PathVariable Long id) {
        return R.ok(ticketService.getDetail(id));
    }

    /**
     * 坐席认领工单。
     * POST /api/tickets/{id}/claim
     */
    @PostMapping("/{id}/claim")
    @PreAuthorize("hasRole('AGENT')")
    public R<Void> claim(@PathVariable Long id) {
        Long agentId = resolveUserId();
        ticketService.claim(id, agentId);
        return R.ok();
    }

    /**
     * 坐席开始处理。
     * POST /api/tickets/{id}/progress
     */
    @PostMapping("/{id}/progress")
    @PreAuthorize("hasRole('AGENT')")
    public R<Void> startProgress(@PathVariable Long id) {
        Long agentId = resolveUserId();
        ticketService.startProgress(id, agentId);
        return R.ok();
    }

    /**
     * 坐席提交答复（RESOLVED）。
     * POST /api/tickets/{id}/resolve
     */
    @PostMapping("/{id}/resolve")
    @PreAuthorize("hasRole('AGENT')")
    public R<Void> resolve(@PathVariable Long id,
                           @RequestBody ResolveRequest request) {
        Long agentId = resolveUserId();
        ticketService.resolve(id, agentId, request);
        return R.ok();
    }

    /**
     * 工单解决后标记知识候选。
     * POST /api/tickets/{id}/nominate
     */
    @PostMapping("/{id}/nominate")
    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    public R<Void> nominateKnowledge(@PathVariable Long id) {
        Long operatorId = resolveUserId();
        ticketService.nominateKnowledge(id, operatorId);
        return R.ok();
    }

    /**
     * 关闭工单（不沉淀知识）。
     * POST /api/tickets/{id}/close
     */
    @PostMapping("/{id}/close")
    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    public R<Void> close(@PathVariable Long id) {
        Long operatorId = resolveUserId();
        ticketService.close(id, operatorId);
        return R.ok();
    }

    /**
     * 关闭已沉淀的工单。
     * POST /api/tickets/{id}/close-after-nomination
     */
    @PostMapping("/{id}/close-after-nomination")
    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    public R<Void> closeAfterNomination(@PathVariable Long id) {
        Long operatorId = resolveUserId();
        ticketService.closeAfterNomination(id, operatorId);
        return R.ok();
    }

    /**
     * 查询工单事件流水。
     * GET /api/tickets/{id}/events
     */
    @GetMapping("/{id}/events")
    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    public R<List<TicketEvent>> getEvents(@PathVariable Long id) {
        return R.ok(ticketService.getEvents(id));
    }

    // ========== 辅助方法 ==========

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
