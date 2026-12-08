package com.example.demo.auth;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

public class EmailVerificationRequest {

    @NotBlank(message = "Verification token is required")
    @Size(max = 128, message = "Verification token is invalid")
    private String token;

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
}
