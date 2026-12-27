package org.myfx.controls.aione.ServiceCommon.exception;

import lombok.Getter;

/**
 * 通用业务异常：用来表达用户操作导致的、可预期且可向用户展示的业务失败。
 *
 * <p>code 既作为响应体里的错误码，也作为 HTTP 状态码使用；
 * 默认是 400（请求参数/业务规则不满足），常见可用 400、401、403、404、409。</p>
 */
@Getter
public class BusinessException extends RuntimeException {

    private final int code;

    public BusinessException(String message) {
        this(400, message);
    }

    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }
}