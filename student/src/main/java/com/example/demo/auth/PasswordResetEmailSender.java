package com.example.demo.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class PasswordResetEmailSender {

    private final JavaMailSender mailSender;
    private final String from;
    private final String resetUrl;

    public PasswordResetEmailSender(
            JavaMailSender mailSender,
            @Value("${app.mail.from:no-reply@example.com}") String from,
            @Value("${app.password-reset.url:http://localhost:3000/reset-password}") String resetUrl) {
        this.mailSender = mailSender;
        this.from = from;
        this.resetUrl = resetUrl;
    }

    public void send(String email, String rawToken) {
        String separator = resetUrl.contains("?") ? "&" : "?";
        String link = resetUrl + separator + "token=" + rawToken;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("Reset your Student API password");
        message.setText("A password reset was requested for your account. "
                + "Use the link below to choose a new password. "
                + "This link expires in 1 hour and can only be used once.\n\n"
                + link + "\n\nIf you did not request this change, ignore this email. "
                + "Your current password will remain unchanged.");
        mailSender.send(message);
    }
}
