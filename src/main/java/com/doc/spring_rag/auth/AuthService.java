package com.doc.spring_rag.auth;

import com.doc.spring_rag.common.ApiException;
import com.doc.spring_rag.common.LogUtils;
import com.doc.spring_rag.security.*;
import com.doc.spring_rag.user.User;
import com.doc.spring_rag.user.UserRepository;
import com.doc.spring_rag.user.UserRole;
import com.doc.spring_rag.user.UserStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProperties jwtProperties;

    @Transactional
    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(normalizedEmail)) {
            log.warn("Registration rejected: email already registered email={}", LogUtils.maskEmail(normalizedEmail));
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "An account with this email already exists");
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setRole(UserRole.USER);
        user = userRepository.save(user);

        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = issueRefreshToken(user.getId());
        log.info("User registered userId={} role={} email={}", user.getId(), user.getRole(), LogUtils.maskEmail(normalizedEmail));
        return new AuthDtos.AuthResponse(accessToken, refreshToken, jwtService.getAccessTokenTtlSeconds(), AuthDtos.UserDto.from(user));
    }

    @Transactional
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> {
                    log.warn("Login failed: unknown email={}", LogUtils.maskEmail(normalizedEmail));
                    return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
                });

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            log.warn("Login failed: invalid password userId={} email={}", user.getId(), LogUtils.maskEmail(normalizedEmail));
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            log.warn("Login blocked: account not active userId={} status={}", user.getId(), user.getStatus());
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "User account is not active");
        }

        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = issueRefreshToken(user.getId());
        log.info("User logged in userId={} role={}", user.getId(), user.getRole());
        return new AuthDtos.AuthResponse(accessToken, refreshToken, jwtService.getAccessTokenTtlSeconds(), AuthDtos.UserDto.from(user));
    }

    @Transactional
    public AuthDtos.RefreshResponse refresh(AuthDtos.RefreshRequest request) {
        String tokenHash = sha256Hex(request.refreshToken().trim());
        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> {
                    log.warn("Token refresh failed: unknown refresh token hashPrefix={}", LogUtils.shortHash(tokenHash));
                    return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Refresh token is invalid");
                });

        if (existing.isRevoked() || existing.getExpiresAt().isBefore(Instant.now())) {
            log.warn("Token refresh failed: token revoked or expired userId={} revoked={} expiresAt={}",
                    existing.getUserId(), existing.isRevoked(), existing.getExpiresAt());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Refresh token is expired or revoked");
        }

        User user = userRepository.findById(existing.getUserId())
                .orElseThrow(() -> {
                    log.warn("Token refresh failed: user no longer exists userId={}", existing.getUserId());
                    return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "User no longer exists");
                });
        if (user.getStatus() != UserStatus.ACTIVE) {
            log.warn("Token refresh blocked: account not active userId={} status={}", user.getId(), user.getStatus());
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "User account is not active");
        }

        existing.setRevoked(true);
        refreshTokenRepository.save(existing);

        String newAccessToken = jwtService.generateAccessToken(user);
        String newRefreshToken = issueRefreshToken(user.getId());
        log.info("Refresh token rotated userId={}", user.getId());
        return new AuthDtos.RefreshResponse(newAccessToken, newRefreshToken, jwtService.getAccessTokenTtlSeconds());
    }

    @Transactional
    public void logout(AuthenticatedUser currentUser, AuthDtos.LogoutRequest request) {
        String tokenHash = sha256Hex(request.refreshToken().trim());
        refreshTokenRepository.findByTokenHash(tokenHash).ifPresentOrElse(token -> {
            if (token.getUserId().equals(currentUser.userId()) && !token.isRevoked()) {
                token.setRevoked(true);
                refreshTokenRepository.save(token);
                log.info("User logged out (single token revoked) userId={}", currentUser.userId());
            } else {
                log.debug("Logout ignored: token already revoked or belongs to another user userId={}", currentUser.userId());
            }
        }, () -> log.debug("Logout ignored: refresh token not found userId={}", currentUser.userId()));
    }

    @Transactional
    public int logoutAll(AuthenticatedUser currentUser) {
        int revoked = refreshTokenRepository.revokeAllByUserId(currentUser.userId());
        log.info("User logged out from all sessions userId={} revokedTokens={}", currentUser.userId(), revoked);
        return revoked;
    }

    @Transactional
    public int purgeStaleRefreshTokens() {
        Instant cutoff = Instant.now().minus(jwtProperties.refreshTokenCleanupRetentionDays(), ChronoUnit.DAYS);
        int deleted = refreshTokenRepository.deleteExpiredOrRevokedBefore(cutoff);
        if (deleted > 0) {
            log.info("Purged {} stale refresh token(s) older than {}", deleted, cutoff);
        } else {
            log.debug("No stale refresh tokens found older than {}", cutoff);
        }
        return deleted;
    }

    @Transactional(readOnly = true)
    public AuthDtos.UserDto getCurrentUser(AuthenticatedUser currentUser) {
        User user = userRepository.findById(currentUser.userId())
                .orElseThrow(() -> {
                    log.warn("Authenticated user not found in database userId={}", currentUser.userId());
                    return new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found");
                });
        return AuthDtos.UserDto.from(user);
    }

    private String issueRefreshToken(UUID userId) {
        byte[] randomBytes = new byte[48];
        SECURE_RANDOM.nextBytes(randomBytes);
        String opaqueToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

        RefreshToken entity = new RefreshToken();
        entity.setId(UUID.randomUUID());
        entity.setUserId(userId);
        entity.setTokenHash(sha256Hex(opaqueToken));
        entity.setExpiresAt(Instant.now().plusSeconds(jwtService.getRefreshTokenTtlSeconds()));
        entity.setRevoked(false);
        refreshTokenRepository.save(entity);

        return opaqueToken;
    }

    static String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
