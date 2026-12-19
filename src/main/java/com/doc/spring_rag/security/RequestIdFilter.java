package com.doc.spring_rag.security;

import com.doc.spring_rag.common.LogUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_ATTR = "requestId";
    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String USER_ID_ATTR = "authUserId";
    public static final String USER_ROLE_ATTR = "authUserRole";
    public static final String USER_ID_MDC_KEY = "userId";
    public static final String WORKSPACE_ID_MDC_KEY = "workspaceId";
    public static final String DOCUMENT_ID_MDC_KEY = "documentId";
    public static final String ERROR_CODE_ATTR = "apiErrorCode";
    private static final int MAX_REQUEST_ID_LENGTH = 64;

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String requestId = sanitizeRequestId(request.getHeader(REQUEST_ID_HEADER));
        long startNanos = System.nanoTime();
        Throwable failure = null;

        request.setAttribute(REQUEST_ID_ATTR, requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);
        MDC.put(REQUEST_ID_ATTR, requestId);
        try {
            filterChain.doFilter(request, response);
        } catch (Throwable ex) {
            failure = ex;
            throw ex;
        } finally {
            logAccess(request, response, LogUtils.elapsedMs(startNanos), failure);
            MDC.remove(DOCUMENT_ID_MDC_KEY);
            MDC.remove(WORKSPACE_ID_MDC_KEY);
            MDC.remove(USER_ID_MDC_KEY);
            MDC.remove(REQUEST_ID_ATTR);
        }
    }

    private void logAccess(
        HttpServletRequest request,
        HttpServletResponse response,
        long durationMs,
        Throwable failure
    ) {
        String method = LogUtils.sanitize(request.getMethod());
        String uri = LogUtils.sanitize(request.getRequestURI());
        int status = failure != null ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : response.getStatus();
        String clientIp = LogUtils.sanitize(resolveClientIp(request));
        String userId = String.valueOf(request.getAttribute(USER_ID_ATTR) != null ? request.getAttribute(USER_ID_ATTR) : "anonymous");
        String role = request.getAttribute(USER_ROLE_ATTR) instanceof String r ? r : "-";
        String errorCode = request.getAttribute(ERROR_CODE_ATTR) instanceof String code ? code : "-";

        if (isNoisyStaticPath(uri) && status < 400 && failure == null) {
            log.debug("HTTP {} {} status={} durationMs={} clientIp={}", method, uri, status, durationMs, clientIp);
            return;
        }

        if (failure != null) {
            log.error("HTTP {} {} status={} durationMs={} userId={} role={} clientIp={} errorCode={} exception={}",
                method, uri, status, durationMs, userId, role, clientIp, errorCode, failure.getClass().getSimpleName(), failure);
        } else if (status >= 500) {
            log.error("HTTP {} {} status={} durationMs={} userId={} role={} clientIp={} errorCode={}",
                method, uri, status, durationMs, userId, role, clientIp, errorCode);
        } else if (status >= 400) {
            log.warn("HTTP {} {} status={} durationMs={} userId={} role={} clientIp={} errorCode={}",
                method, uri, status, durationMs, userId, role, clientIp, errorCode);
        } else {
            log.info("HTTP {} {} status={} durationMs={} userId={} role={} clientIp={}",
                method, uri, status, durationMs, userId, role, clientIp);
        }
    }

    private static boolean isNoisyStaticPath(String uri) {
        return uri.startsWith("/swagger-ui") || uri.startsWith("/v3/api-docs") || uri.equals("/favicon.ico");
    }

    private static String resolveClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor == null || forwardedFor.isBlank()) {
            return request.getRemoteAddr();
        }
        return forwardedFor.split(",")[0].trim();
    }

    private static String sanitizeRequestId(String incoming) {
        if (incoming == null) {
            return generateRequestId();
        }
        String cleaned = incoming.replaceAll("[\\r\\n\\t]", "").trim();
        if (cleaned.isEmpty()) {
            return generateRequestId();
        }
        return cleaned.length() > MAX_REQUEST_ID_LENGTH
            ? cleaned.substring(0, MAX_REQUEST_ID_LENGTH)
            : cleaned;
    }

    private static String generateRequestId() {
        return "req_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    public static String currentRequestId(HttpServletRequest request) {
        if (request != null) {
            Object attr = request.getAttribute(REQUEST_ID_ATTR);
            if (attr instanceof String s && !s.isBlank()) {
                return s;
            }
        }
        String mdc = MDC.get(REQUEST_ID_ATTR);
        return (mdc != null && !mdc.isBlank()) ? mdc : "req_unknown";
    }
}