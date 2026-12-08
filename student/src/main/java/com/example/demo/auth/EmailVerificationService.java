package com.example.demo.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmailVerificationService {

    private final AppUserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final VerificationEmailSender emailSender;
    private final SecureRandom secureRandom = new SecureRandom();

    public EmailVerificationService(
            AppUserRepository userRepository,
            EmailVerificationTokenRepository tokenRepository,
            VerificationEmailSender emailSender) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.emailSender = emailSender;
    }

    @Transactional
    public void createAndSend(AppUser user) {
        tokenRepository.deleteByUserId(user.getId());

        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = sha256(rawToken);

        tokenRepository.save(new EmailVerificationToken(
                user.getId(), tokenHash, Instant.now().plus(24, ChronoUnit.HOURS)));
        emailSender.send(user.getEmail(), rawToken);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void verify(String rawToken) {
        String tokenHash = sha256(rawToken);
        EmailVerificationToken token = tokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(this::invalidToken);

        if (!token.getExpiresAt().isAfter(Instant.now())) {
            tokenRepository.delete(token);
            throw invalidToken();
        }

        AppUser user = userRepository.findById(token.getUserId())
                .orElseThrow(this::invalidToken);
        user.markEmailVerified();
        userRepository.save(user);
        tokenRepository.delete(token);
    }

    private ResponseStatusException invalidToken() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Verification link is invalid or has expired");
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
