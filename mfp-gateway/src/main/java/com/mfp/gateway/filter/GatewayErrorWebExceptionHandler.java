package com.mfp.gateway.filter;

import com.mfp.common.ErrorCode;
import com.mfp.common.R;
import com.mfp.common.json.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * 网关层异常统一为 R：未匹配路由、方法不支持、下游不可达等不再返回 Spring 默认的错误 JSON。
 * 与各服务约定一致：HTTP 200 + 业务码。
 * 必须排在 Spring Boot 的 WebFluxResponseStatusExceptionHandler 之前，否则 404 会先被它吃掉（空响应体）。
 */
@Component
@Order(-2)
public class GatewayErrorWebExceptionHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrorWebExceptionHandler.class);

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse resp = exchange.getResponse();
        if (resp.isCommitted()) {
            return Mono.error(ex);
        }
        String path = exchange.getRequest().getPath().value();
        int status = ex instanceof ResponseStatusException rse ? rse.getStatusCode().value() : 500;
        ErrorCode code;
        String message;
        if (status == 404) {
            code = ErrorCode.NOT_FOUND;
            message = "接口不存在：" + path;
        } else if (status < 500) {
            code = ErrorCode.PARAM_ERROR;
            message = "请求不被支持（HTTP " + status + "）";
        } else {
            code = ErrorCode.INTERNAL_ERROR;
            message = "服务暂不可用，请稍后重试";
            log.warn("网关请求失败: {} {}", path, rootMessage(ex));
        }
        resp.setStatusCode(HttpStatus.OK);
        resp.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] body = JsonUtil.toJson(R.fail(code, message)).getBytes(StandardCharsets.UTF_8);
        return resp.writeWith(Mono.just(resp.bufferFactory().wrap(body)));
    }

    private String rootMessage(Throwable ex) {
        Throwable t = ex;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.toString();
    }
}
