package com.example.demo.auth;

public class AuthResponse {

    private final String accessToken;
    private final String tokenType;
    private final long expiresIn;
    private final String refreshToken;
    private final long refreshExpiresIn;

    public AuthResponse(
            String accessToken, long expiresIn, String refreshToken, long refreshExpiresIn) {
        this.accessToken = accessToken;
        this.tokenType = "Bearer";
        this.expiresIn = expiresIn;
        this.refreshToken = refreshToken;
        this.refreshExpiresIn = refreshExpiresIn;
    }

    public String getAccessToken() { return accessToken; }
    public String getTokenType() { return tokenType; }
    public long getExpiresIn() { return expiresIn; }
    public String getRefreshToken() { return refreshToken; }
    public long getRefreshExpiresIn() { return refreshExpiresIn; }
}
