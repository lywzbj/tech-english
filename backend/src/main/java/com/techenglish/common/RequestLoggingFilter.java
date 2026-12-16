package com.techenglish.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * 统一 HTTP 访问日志：记录每个请求的方法、路径、状态码、耗时和客户端地址。
 *
 * <p>顺序排在 {@link TraceIdFilter} 之后，日志行会自动带上 MDC 中的 traceId，
 * 便于用错误响应里的 X-Trace-Id 在日志文件中定位整条请求。出于安全考虑不打印
 * 请求体、响应体、Authorization 头和 Cookie。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        long started = System.nanoTime();
        boolean failed = false;
        try {
            filterChain.doFilter(request, response);
        } catch (ServletException | IOException | RuntimeException ex) {
            failed = true;
            throw ex;
        } finally {
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            int status = failed && response.getStatus() < 400 ? 500 : response.getStatus();
            String target = request.getRequestURI();
            String query = request.getQueryString();
            if (query != null && !query.isBlank()) {
                target = target + "?" + query;
            }
            String method = request.getMethod();
            String clientIp = clientIp(request);
            if (isHealthCheck(request)) {
                log.debug("HTTP {} {} -> {} ({}ms, client={})", method, target, status, elapsedMs, clientIp);
            } else if (status >= 500) {
                log.error("HTTP {} {} -> {} ({}ms, client={})", method, target, status, elapsedMs, clientIp);
            } else if (status >= 400) {
                log.warn("HTTP {} {} -> {} ({}ms, client={})", method, target, status, elapsedMs, clientIp);
            } else {
                log.info("HTTP {} {} -> {} ({}ms, client={})", method, target, status, elapsedMs, clientIp);
            }
        }
    }

    private boolean isHealthCheck(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "/actuator/health".equals(path) || path.startsWith("/actuator/health/");
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            String first = comma >= 0 ? forwarded.substring(0, comma) : forwarded;
            if (!first.isBlank()) {
                return first.trim();
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
