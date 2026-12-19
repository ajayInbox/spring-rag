package com.doc.spring_rag.security;

import com.doc.spring_rag.common.ApiError;
import com.doc.spring_rag.common.LogUtils;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
@Slf4j
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/api/v1";
    private final ObjectMapper objectMapper;
    private final JwtService jwtService;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final AntPathMatcher matcher = new AntPathMatcher();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Limit limit = resolveLimit(request);
        if (limit == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = limit.category() + ":" + resolveKey(request);
        Bucket bucket = buckets.computeIfAbsent(key, k -> newBucket(limit.capacity(), limit.period()));

        if (!bucket.tryConsume(1)) {
            log.warn("Rate limit exceeded category={} bucketKey={} method={} path={} clientIp={} limit={}/{}",
                    limit.category(), LogUtils.sanitize(key), LogUtils.sanitize(request.getMethod()),
                    LogUtils.sanitize(request.getRequestURI()), LogUtils.sanitize(clientIp(request)),
                    limit.capacity(), limit.period());
            writeRateLimited(request, response);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private void writeRateLimited(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setAttribute(RequestIdFilter.ERROR_CODE_ATTR, "TOO_MANY_REQUESTS");
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ApiError error = new ApiError(
                "TOO_MANY_REQUESTS",
                "Too Many Requests",
                RequestIdFilter.currentRequestId(request),
                Instant.now()
        );
        objectMapper.writeValue(response.getOutputStream(), error);
    }

    private Bucket newBucket(int capacity, Duration duration) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(capacity)
                .refillIntervally(capacity, duration)
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private record Limit(String category, int capacity, Duration period) {}

    private Limit resolveLimit(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI();
        }
        String method = request.getMethod();

        if (matches(method, HttpMethod.POST, path, API_PREFIX + "/auth/login")) {
            return new Limit("login", 5, Duration.ofMinutes(1));
        }

        if (matches(method, HttpMethod.POST, path, API_PREFIX + "/auth/register")) {
            return new Limit("register", 5, Duration.ofMinutes(1));
        }

        if (path.startsWith(API_PREFIX)) {
            return new Limit("general", 120, Duration.ofMinutes(1));
        }
        return null;
    }

    private boolean matches(String actualMethod, HttpMethod httpMethod, String actualPath, String pattern) {
        return actualMethod.equals(httpMethod.name()) && matcher.match(pattern, actualPath);
    }

    private String resolveKey(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            if (!token.isEmpty()) {
                Optional<AuthenticatedUser> authenticatedUser = jwtService.parseAccessToken(token);
                if (authenticatedUser.isPresent()) {
                    return "user:" + authenticatedUser.get().userId();
                }
            }
        }
        return "clientIp:" + clientIp(request);
    }

    private String clientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor == null || forwardedFor.isBlank()) {
            return request.getRemoteAddr();
        }
        return forwardedFor.split(",")[0].trim();
    }
}
