package com.doc.spring_rag.security;

import com.doc.spring_rag.common.LogUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@Component
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            if (!token.isEmpty()) {
                Optional<AuthenticatedUser> parsed = jwtService.parseAccessToken(token);
                if (parsed.isPresent()) {
                    AuthenticatedUser user = parsed.get();
                    String userId = user.userId().toString();
                    var authority = new SimpleGrantedAuthority("ROLE_" + user.role().name());
                    var authentication = new UsernamePasswordAuthenticationToken(
                        user,
                        null,
                        List.of(authority)
                    );
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);

                    request.setAttribute(RequestIdFilter.USER_ID_ATTR, userId);
                    request.setAttribute(RequestIdFilter.USER_ROLE_ATTR, user.role().name());
                    MDC.put(RequestIdFilter.USER_ID_MDC_KEY, userId);
                } else {
                    log.debug("Rejected invalid or expired Bearer token on {} {}",
                        LogUtils.sanitize(request.getMethod()), LogUtils.sanitize(request.getRequestURI()));
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}