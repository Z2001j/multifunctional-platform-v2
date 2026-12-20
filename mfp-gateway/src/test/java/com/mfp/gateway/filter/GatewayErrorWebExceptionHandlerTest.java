package com.mfp.gateway.filter;

import com.mfp.common.ErrorCode;
import com.mfp.common.R;
import com.mfp.common.json.JsonUtil;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 网关层异常统一响应单测：未匹配路由 / 方法不支持 / 下游不可达 都要返回 R，而不是 Spring 默认错误 JSON。
 */
class GatewayErrorWebExceptionHandlerTest {

    private final GatewayErrorWebExceptionHandler handler = new GatewayErrorWebExceptionHandler();

    @Test
    void unknownRoute_returnsUnifiedNotFoundBody() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("http://localhost:8080/api/web/no-such-route").build());

        handler.handle(exchange, new ResponseStatusException(HttpStatus.NOT_FOUND)).block();

        String body = exchange.getResponse().getBodyAsString().block();
        assertEquals(HttpStatus.OK, exchange.getResponse().getStatusCode());
        assertTrue(body.contains("\"code\":90002"), body);
        assertTrue(body.contains("接口不存在"), body);
        assertTrue(body.contains("/api/web/no-such-route"), body);
    }

    @Test
    void downstreamUnreachable_returnsInternalErrorCode() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("http://localhost:8080/api/web/wf/forms").build());

        handler.handle(exchange, new ResponseStatusException(HttpStatus.BAD_GATEWAY)).block();

        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body.contains("\"code\":95000"), body);
    }

    @Test
    void methodNotSupported_returnsParamError() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("http://localhost:8080/api/web/auth/me").build());

        handler.handle(exchange, new ResponseStatusException(HttpStatus.METHOD_NOT_ALLOWED)).block();

        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body.contains("\"code\":90001"), body);
    }
}
