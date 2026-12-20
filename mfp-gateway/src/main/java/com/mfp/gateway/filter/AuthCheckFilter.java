package com.mfp.gateway.filter;

import com.mfp.common.R;
import com.mfp.common.json.JsonUtil;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * 令牌前置校验：仅做存在性校验（白名单放行），真正的会话校验在各服务的 Sa-Token 完成。
 * 未携带令牌的请求在网关层直接拒绝，减少无效转发（A0003 未登录）。
 *
 * /api/open/** 是服务间调用接口（无会话校验，含转派任务、按发起人撤单等写操作），
 * 只允许内部网络直达服务端口，一律不得经网关进入：否则带任意非空 Authorization 即可未登录调用。
 */
@Component
public class AuthCheckFilter implements GlobalFilter, Ordered {

    private static final Set<String> WHITELIST = Set.of(
            "/api/web/auth/login",
            "/actuator/health"
    );

    /** 服务间调用前缀，外部一律拒绝 */
    private static final String INTERNAL_PREFIX = "/api/open/";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        if (isWhitelisted(path)) {
            return chain.filter(exchange);
        }
        if (path.startsWith(INTERNAL_PREFIX)) {
            return reject(exchange, 10004, "接口仅限服务间调用");
        }
        String auth = exchange.getRequest().getHeaders().getFirst("Authorization");
        if (auth == null || auth.isBlank()) {
            return reject(exchange, 10003, "未登录或会话已过期");
        }
        return chain.filter(exchange);
    }

    private boolean isWhitelisted(String path) {
        return WHITELIST.stream().anyMatch(p -> path.startsWith(p));
    }

    private Mono<Void> reject(ServerWebExchange exchange, int code, String message) {
        ServerHttpResponse resp = exchange.getResponse();
        resp.setStatusCode(HttpStatus.OK);
        resp.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] body = JsonUtil.toJson(R.fail(code, message)).getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = resp.bufferFactory().wrap(body);
        return resp.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
