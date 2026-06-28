package com.ticketagent.common;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
    }

    // ========== mapHttpStatus 各 ErrorCode 分支验证 ==========

    @Test
    void handleBusiness_UNAUTHORIZED_mapsTo401() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ErrorCode.UNAUTHORIZED));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(resp.getBody().code()).isEqualTo(ErrorCode.UNAUTHORIZED.getCode());
    }

    @Test
    void handleBusiness_AUTH_FAILED_mapsTo401() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ErrorCode.AUTH_FAILED));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void handleBusiness_FORBIDDEN_mapsTo403() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ErrorCode.FORBIDDEN));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void handleBusiness_NOT_FOUND_mapsTo404() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ErrorCode.NOT_FOUND));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void handleBusiness_DOCUMENT_NOT_FOUND_mapsTo404() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void handleBusiness_TICKET_NOT_FOUND_mapsTo404() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ErrorCode.TICKET_NOT_FOUND));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void handleBusiness_CANDIDATE_NOT_FOUND_mapsTo404() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ErrorCode.CANDIDATE_NOT_FOUND));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void handleBusiness_PARAM_INVALID_mapsTo400() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ErrorCode.PARAM_INVALID));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void handleBusiness_defaultBranch_mapsTo500() {
        // 以下 ErrorCode 不在 switch 显式分支中，走 default → 500
        Stream.of(
                ErrorCode.USER_DISABLED,
                ErrorCode.EMBEDDING_FAILED,
                ErrorCode.ASK_FAILED,
                ErrorCode.LLM_TIMEOUT,
                ErrorCode.LLM_UNAVAILABLE,
                ErrorCode.TICKET_STATE_INVALID,
                ErrorCode.TICKET_ALREADY_ASSIGNED,
                ErrorCode.CANDIDATE_ALREADY_REVIEWED,
                ErrorCode.INTERNAL_ERROR
        ).forEach(ec -> {
            ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ec));
            assertThat(resp.getStatusCode())
                    .overridingErrorMessage("ErrorCode %s should map to 500 but was %s", ec.name(), resp.getStatusCode())
                    .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        });
    }

    // ========== detail 覆盖 message ==========

    @Test
    void handleBusiness_withDetail_usesDetailAsMessage() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(
                new BusinessException(ErrorCode.PARAM_INVALID, "name 不能为空"));
        assertThat(resp.getBody().message()).isEqualTo("name 不能为空");
    }

    @Test
    void handleBusiness_withoutDetail_usesErrorCodeMessage() {
        ResponseEntity<R<Void>> resp = handler.handleBusiness(new BusinessException(ErrorCode.FORBIDDEN));
        assertThat(resp.getBody().message()).isEqualTo(ErrorCode.FORBIDDEN.getMessage());
    }

    // ========== Validation 异常 ==========

    @Test
    void handleValidation_returns400() {
        // 构造一个最简 MethodArgumentNotValidException
        var binder = mock(org.springframework.validation.BindException.class);
        when(binder.getBindingResult()).thenReturn(mock(org.springframework.validation.BindingResult.class));
        when(binder.getBindingResult().getFieldErrors()).thenReturn(java.util.List.of());

        // 直接测试边界：无 field error 时的默认消息
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        when(ex.getBindingResult()).thenReturn(mock(org.springframework.validation.BindingResult.class));
        when(ex.getBindingResult().getFieldErrors()).thenReturn(java.util.List.of());

        ResponseEntity<R<Void>> resp = handler.handleValidation(ex);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().code()).isEqualTo(ErrorCode.PARAM_INVALID.getCode());
        assertThat(resp.getBody().message()).isEqualTo("参数校验失败");
    }

    // ========== 未知异常兜底 ==========

    @Test
    void handleUnknown_returns500() {
        ResponseEntity<R<Void>> resp = handler.handleUnknown(new RuntimeException("something broke"));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(resp.getBody().code()).isEqualTo(ErrorCode.INTERNAL_ERROR.getCode());
    }
}
