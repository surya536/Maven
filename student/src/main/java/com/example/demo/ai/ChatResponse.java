package com.example.demo.ai;

public class ChatResponse {

    private final String answer;
    private final String provider;

    public ChatResponse(String answer, String provider) {
        this.answer = answer;
        this.provider = provider;
    }

    public String getAnswer() {
        return answer;
    }

    public String getProvider() {
        return provider;
    }
}
