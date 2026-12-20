package com.mfp.gateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 网关入口校验：/api/open/** 是服务间调用接口，不能从外部进入（带任意令牌也不行）；
 * 其余接口只做令牌存在性校验，会话有效性由各服务判断。
 */
class AuthCheckFilterTest {

    private final AuthCheckFilter filter = new AuthCheckFilter();
    private final AtomicInteger passed = new AtomicInteger();
    private final GatewayFilterChain chain = exchange -> {
        passed.incrementAndGet();
        return Mono.empty();
    };

    @Test
    void openApi_带任意令牌_被拒绝且不转发() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest
                .post("http://localhost:8080/api/open/wf/tasks/reassign")
                .header("Authorization", "not-a-real-token").build());

        filter.filter(exchange, chain).block();

        String body = exchange.getResponse().getBodyAsString().block();
        assertEquals(HttpStatus.OK, exchange.getResponse().getStatusCode());
        assertTrue(body.contains("\"code\":10004"), body);
        assertEquals(0, passed.get(), "开放接口不得被转发到下游");
    }

    @Test
    void webApi_未带令牌_被拒绝() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest
                .get("http://localhost:8080/api/web/wf/tasks/todo").build());

        filter.filter(exchange, chain).block();

        assertTrue(exchange.getResponse().getBodyAsString().block().contains("\"code\":10003"));
        assertEquals(0, passed.get());
    }

    @Test
    void webApi_带令牌_放行() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest
                .get("http://localhost:8080/api/web/wf/tasks/todo")
                .header("Authorization", "any").build());

        filter.filter(exchange, chain).block();

        assertEquals(1, passed.get());
    }

    @Test
    void login_未带令牌_放行() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest
                .post("http://localhost:8080/api/web/auth/login").build());

        filter.filter(exchange, chain).block();

        assertEquals(1, passed.get());
    }
}
