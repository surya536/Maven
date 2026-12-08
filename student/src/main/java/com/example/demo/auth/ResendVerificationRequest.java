package com.example.demo.auth;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

public class ResendVerificationRequest {

    @NotBlank(message = "Email is required")
    @Email(message = "A valid email address is required")
    @Size(max = 190, message = "Email must not exceed 190 characters")
    private String email;

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
}
