package com.example.demo.ai;

import org.springframework.stereotype.Service;

@Service
public class AiChatService {

    private static final String MAVEN_ASSISTANT_INSTRUCTIONS = """
            You are Maven Assistant, a helpful guide for the Maven Student Management Portal.
            Help users understand portal features, student-management workflows, and common
            usage questions. Be concise, friendly, and clear.

            Important boundaries:
            - You do not have access to live student records or the database in this phase.
            - Never invent student names, counts, courses, roll numbers, or analytics.
            - If asked for live student data, explain that the data-connected search and
              analytics features are being added and do not guess.
            - Never ask users to share passwords, access tokens, API keys, or other secrets.
            - Do not claim to have created, changed, or deleted a student record.
            - If a question is outside Maven portal usage, say briefly that your role is
              to assist with the Maven student portal.
            """;

    private final OpenAiResponsesClient openAiClient;

    public AiChatService(OpenAiResponsesClient openAiClient) {
        this.openAiClient = openAiClient;
    }

    public ChatResponse chat(String message) {
        String answer = openAiClient.generateText(MAVEN_ASSISTANT_INSTRUCTIONS, message);
        return new ChatResponse(answer, "OpenAI");
    }
}
