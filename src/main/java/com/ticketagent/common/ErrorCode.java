package com.ticketagent.common;

public enum ErrorCode {

    // 通用
    SUCCESS(0, "success"),
    PARAM_INVALID(1001, "参数无效"),
    UNAUTHORIZED(1002, "未登录或 token 已过期"),
    FORBIDDEN(1003, "权限不足"),
    NOT_FOUND(1004, "资源不存在"),
    INTERNAL_ERROR(1005, "系统内部错误"),

    // 认证
    AUTH_FAILED(2001, "用户名或密码错误"),
    USER_DISABLED(2002, "账号已禁用"),

    // 知识库
    DOCUMENT_NOT_FOUND(3001, "文档不存在"),
    EMBEDDING_FAILED(3002, "Embedding 生成失败"),

    // 提问
    ASK_FAILED(4001, "提问处理失败"),
    LLM_TIMEOUT(4002, "AI 响应超时"),
    LLM_UNAVAILABLE(4003, "AI 服务不可用"),

    // 工单
    TICKET_NOT_FOUND(5001, "工单不存在"),
    TICKET_STATE_INVALID(5002, "工单状态不允许此操作"),
    TICKET_ALREADY_ASSIGNED(5003, "工单已被认领"),

    // 知识候选
    CANDIDATE_NOT_FOUND(6001, "知识候选不存在"),
    CANDIDATE_ALREADY_REVIEWED(6002, "知识候选已审核");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
