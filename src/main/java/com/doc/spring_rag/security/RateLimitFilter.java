package com.doc.spring_rag.security;

import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/auth/login";
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final AntPathMatcher matcher = new AntPathMatcher();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

    }

    private record Limit (String category, int capacity, Duration period) {}

    private Limit resolveLimit(HttpServletRequest request) {

        String path = request.getServletPath();
        String method = request.getMethod();

        if(matches(method, HttpMethod.POST, path, API_PREFIX + "/auth/login")){
            return new Limit("login", 5, Duration.ofMinutes(1));
        }

        if(matches(method, HttpMethod.POST, path, API_PREFIX + "/auth/register")){
            return new Limit("register", 5, Duration.ofMinutes(1));
        }

        if(path.startsWith(API_PREFIX)){
            return new Limit("general", 120, Duration.ofMinutes(1));
        }
        return null;

    }

    private boolean matches(String actualMethod, HttpMethod httpMethod, String actualPath, String pattern) {
        return actualMethod.equals(httpMethod.name()) && matcher.match(pattern, actualPath);
    }
}
