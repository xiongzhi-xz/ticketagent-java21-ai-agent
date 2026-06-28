package com.ticketagent.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ErrorCodeTest {

    @Test
    void allCodesAreUnique() {
        var codes = java.util.Arrays.stream(ErrorCode.values())
                .map(ErrorCode::getCode)
                .toList();
        assertEquals(codes.size(), codes.stream().distinct().count());
    }

    @Test
    void businessExceptionCarriesErrorCode() {
        var ex = new BusinessException(ErrorCode.TICKET_NOT_FOUND);
        assertEquals(5001, ex.getErrorCode().getCode());
        assertEquals("工单不存在", ex.getMessage());
    }

    @Test
    void businessExceptionWithDetail() {
        var ex = new BusinessException(ErrorCode.PARAM_INVALID, "name 不能为空");
        assertEquals(1001, ex.getErrorCode().getCode());
        assertEquals("name 不能为空", ex.getDetail());
    }

    @Test
    void responseWrapperOk() {
        R<String> r = R.ok("hello");
        assertEquals(0, r.code());
        assertEquals("hello", r.data());
    }

    @Test
    void responseWrapperFail() {
        R<Void> r = R.fail(ErrorCode.FORBIDDEN);
        assertEquals(1003, r.code());
        assertEquals("权限不足", r.message());
        assertNull(r.data());
    }

    @Test
    void responseWrapperFailWithCodeAndMessage() {
        R<Void> r = R.fail(9999, "自定义错误");
        assertEquals(9999, r.code());
        assertEquals("自定义错误", r.message());
        assertNull(r.data());
    }

    @Test
    void responseWrapperOkNoArgs() {
        R<Void> r = R.ok();
        assertEquals(0, r.code());
        assertEquals("success", r.message());
        assertNull(r.data());
    }
}
