package com.ticketagent.ask.controller;

import com.ticketagent.ask.dto.AskRequest;
import com.ticketagent.ask.dto.AskResponse;
import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.ask.service.AskService;
import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.common.R;
import com.ticketagent.llm.LlmService;
import com.ticketagent.rag.dto.ConfidenceDetail;
import com.ticketagent.rag.dto.ConfidenceResult;
import com.ticketagent.rag.dto.KeywordSearchResult;
import com.ticketagent.rag.dto.RagSearchResult;
import com.ticketagent.rag.dto.VectorSearchResult;
import com.ticketagent.rag.service.ConfidenceEvaluator;
import com.ticketagent.rag.service.KeywordSearchService;
import com.ticketagent.rag.service.RrfMergeService;
import com.ticketagent.rag.service.VectorSearchService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * 提问控制器 — SSE 流式 + 历史记录 + 详情。
 *
 * SSE 事件：
 * - event: token  data: 文本片段
 * - event: meta   data: JSON（recordId, confidence, citations, latencyMs, status）
 * - event: done   data: [DONE]
 * - event: error  data: 错误信息
 */
@RestController
@RequestMapping("/api/ask")
public class AskController {

    private static final Logger log = LoggerFactory.getLogger(AskController.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final AskService askService;
    private final AskRecordRepository askRecordRepository;

    private final ExecutorService sseExecutor = Executors.newCachedThreadPool();

    public AskController(AskService askService, AskRecordRepository askRecordRepository) {
        this.askService = askService;
        this.askRecordRepository = askRecordRepository;
    }

    /**
     * 提问接口 — SSE 流式返回。
     * POST /api/ask Content-Type: application/json Accept: text/event-stream
     */
    @PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasRole('USER')")
    public SseEmitter ask(@Valid @RequestBody AskRequest request) {
        SseEmitter emitter = new SseEmitter(60_000L);
        Long userId = resolveUserId();
        String question = request.question();

        sseExecutor.execute(() -> {
            long startMs = System.currentTimeMillis();
            StringBuilder fullAnswer = new StringBuilder();
            final Long[] recordIdHolder = new Long[1];

            try {
                // 委托 AskService 完成完整流程
                askService.streamAsk(userId, request, new AskService.SseEmitterHolder(emitter))
                        .doOnNext(token -> {
                            fullAnswer.append(token);
                            try {
                                emitter.send(SseEmitter.event()
                                        .name("token")
                                        .data(token));
                            } catch (IOException e) {
                                log.warn("SSE send token failed, client may have disconnected", e);
                            }
                        })
                        .doOnComplete(() -> {
                            long latencyMs = System.currentTimeMillis() - startMs;
                            // AskService.doOnComplete 已做三票否决评估并持久化记录
                            // 从 DB 读取最终状态，避免 Controller 重复判断
                            try {
                                // 短暂等待确保 Service 的 doOnComplete 写完
                                Thread.sleep(200);
                            } catch (InterruptedException ignored) {}

                            String confidenceLabel = askService.extractConfidenceLabel(fullAnswer.toString());
                            List<Integer> citationIndices = askService.extractCitations(fullAnswer.toString());

                            // 从 DB 读取 AskService 写入的最终状态
                            String status = confidenceLabel;
                            // 尝试从最近创建的 record 获取真实状态
                            try {
                                List<AskRecord> recent = askRecordRepository.findByUserIdOrderByCreatedAtDesc(userId);
                                if (!recent.isEmpty()) {
                                    status = recent.get(0).getStatus();
                                }
                            } catch (Exception e) {
                                log.warn("Failed to read record status from DB", e);
                            }

                            try {
                                LinkedHashMap<String, Object> meta = new LinkedHashMap<>();
                                meta.put("confidence", confidenceLabel);
                                meta.put("citations", citationIndices);
                                meta.put("latencyMs", latencyMs);
                                meta.put("status", status);
                                String metaJson = objectMapper.writeValueAsString(meta);
                                emitter.send(SseEmitter.event()
                                        .name("meta")
                                        .data(metaJson));
                                emitter.send(SseEmitter.event()
                                        .name("done")
                                        .data("[DONE]"));
                                emitter.complete();
                            } catch (IOException e) {
                                log.warn("SSE send meta/done failed", e);
                            }
                        })
                        .doOnError(e -> {
                            try {
                                emitter.send(SseEmitter.event()
                                        .name("error")
                                        .data("AI 服务暂时不可用，请稍后重试"));
                            } catch (IOException ioEx) {
                                log.warn("SSE send error failed", ioEx);
                            }
                            emitter.completeWithError(e);
                        })
                        .subscribe();

            } catch (Exception e) {
                log.error("Ask processing failed", e);
                try {
                    emitter.send(SseEmitter.event()
                            .name("error")
                            .data("处理失败：" + e.getMessage()));
                } catch (IOException ioEx) {
                    log.warn("SSE send error failed", ioEx);
                }
                emitter.completeWithError(e);
            }
        });

        emitter.onTimeout(() -> log.warn("SSE emitter timeout"));
        emitter.onCompletion(() -> log.debug("SSE emitter completed"));

        return emitter;
    }

    /**
     * 查询当前用户的提问历史。
     */
    @GetMapping("/history")
    @PreAuthorize("hasRole('USER')")
    public R<List<AskResponse>> history() {
        Long userId = resolveUserId();
        List<AskResponse> responses = askService.getHistory(userId);
        return R.ok(responses);
    }

    /**
     * 查询单条提问详情。
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasRole('USER')")
    public R<AskResponse> detail(@PathVariable Long id) {
        AskResponse response = askService.getDetail(id);
        return R.ok(response);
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
