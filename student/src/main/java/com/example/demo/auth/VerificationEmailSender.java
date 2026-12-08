package com.example.demo.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class VerificationEmailSender {

    private final JavaMailSender mailSender;
    private final String from;
    private final String verificationUrl;

    public VerificationEmailSender(
            JavaMailSender mailSender,
            @Value("${app.mail.from:no-reply@example.com}") String from,
            @Value("${app.email-verification.url:http://localhost:3000/verify-email}") String verificationUrl) {
        this.mailSender = mailSender;
        this.from = from;
        this.verificationUrl = verificationUrl;
    }

    public void send(String email, String rawToken) {
        String separator = verificationUrl.contains("?") ? "&" : "?";
        String link = verificationUrl + separator + "token=" + rawToken;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("Verify your Student API account");
        message.setText("Please verify your email address using the link below. "
                + "This link expires in 24 hours and can only be used once.\n\n"
                + link + "\n\nIf you did not create this account, you can ignore this email.");
        mailSender.send(message);
    }
}
