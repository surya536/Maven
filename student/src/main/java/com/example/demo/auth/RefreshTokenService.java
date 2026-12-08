package com.example.demo.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RefreshTokenService {

    private final RefreshTokenRepository tokenRepository;
    private final AppUserRepository userRepository;
    private final JwtTokenService jwtTokenService;
    private final long refreshExpirationMillis;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(
            RefreshTokenRepository tokenRepository,
            AppUserRepository userRepository,
            JwtTokenService jwtTokenService,
            @Value("${app.jwt.refresh-expiration-ms:2592000000}") long refreshExpirationMillis) {
        if (refreshExpirationMillis < 60_000) {
            throw new IllegalArgumentException("Refresh token expiry must be at least one minute");
        }
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
        this.jwtTokenService = jwtTokenService;
        this.refreshExpirationMillis = refreshExpirationMillis;
    }

    @Transactional
    public AuthResponse issue(AppUser user) {
        String familyId = UUID.randomUUID().toString();
        Instant expiresAt = Instant.now().plusMillis(refreshExpirationMillis);
        return createToken(user, familyId, expiresAt);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthResponse rotate(String rawToken) {
        String tokenHash = sha256(rawToken);
        RefreshToken current = tokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(this::invalidToken);

        if (current.isRevoked()) {
            // A consumed token was presented again: revoke the entire token family.
            tokenRepository.revokeActiveFamily(current.getFamilyId());
            throw invalidToken();
        }

        Instant now = Instant.now();
        if (!current.getExpiresAt().isAfter(now)) {
            tokenRepository.revokeActiveFamily(current.getFamilyId());
            throw invalidToken();
        }

        AppUser user = userRepository.findById(current.getUserId())
                .filter(AppUser::isEmailVerified)
                .orElseThrow(() -> {
                    tokenRepository.revokeActiveFamily(current.getFamilyId());
                    return invalidToken();
                });

        String replacementRawToken = generateRawToken();
        String replacementHash = sha256(replacementRawToken);
        current.revoke(now, replacementHash);
        tokenRepository.save(current);

        // Keep the original session's absolute expiry; rotation must not extend it forever.
        tokenRepository.save(new RefreshToken(
                user.getId(), current.getFamilyId(), replacementHash, current.getExpiresAt()));

        String accessToken = jwtTokenService.generateToken(user);
        long refreshExpiresIn = Math.max(0, Duration.between(now, current.getExpiresAt()).getSeconds());
        return new AuthResponse(accessToken, jwtTokenService.getExpirationMillis() / 1000,
                replacementRawToken, refreshExpiresIn);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void revoke(String rawToken) {
        String tokenHash = sha256(rawToken);
        tokenRepository.findByTokenHashForUpdate(tokenHash).ifPresent(token -> {
            tokenRepository.revokeActiveFamily(token.getFamilyId());
        });
    }

    private AuthResponse createToken(AppUser user, String familyId, Instant expiresAt) {
        String rawToken = generateRawToken();
        tokenRepository.save(new RefreshToken(
                user.getId(), familyId, sha256(rawToken), expiresAt));
        String accessToken = jwtTokenService.generateToken(user);
        long refreshExpiresIn = Math.max(0, Duration.between(Instant.now(), expiresAt).getSeconds());
        return new AuthResponse(accessToken, jwtTokenService.getExpirationMillis() / 1000,
                rawToken, refreshExpiresIn);
    }

    private String generateRawToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private ResponseStatusException invalidToken() {
        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED, "Refresh token is invalid, expired, or revoked");
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
