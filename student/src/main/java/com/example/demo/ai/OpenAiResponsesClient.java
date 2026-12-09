package com.example.demo.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class OpenAiResponsesClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiResponsesClient.class);
    private static final URI RESPONSES_URI = URI.create("https://api.openai.com/v1/responses");

    private final String apiKey;
    private final String model;
    private final Duration requestTimeout;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public OpenAiResponsesClient(
            @Value("${app.openai.api-key:}") String apiKey,
            @Value("${app.openai.model:gpt-6.2-astra}") String model,
            @Value("${app.openai.timeout-seconds:30}") long timeoutSeconds,
            ObjectMapper objectMapper) {
        if (timeoutSeconds < 1 || timeoutSeconds > 120) {
            throw new IllegalArgumentException("OpenAI timeout must be between 1 and 120 seconds");
        }
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.requestTimeout = Duration.ofSeconds(timeoutSeconds);
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public String generateText(String instructions, String userInput) {
        if (apiKey.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "AI assistant is not configured");
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", model);
            payload.put("instructions", instructions);
            payload.put("input", userInput);
            payload.put("store", false);

            HttpRequest request = HttpRequest.newBuilder(RESPONSES_URI)
                    .timeout(requestTimeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("OpenAI Responses API returned HTTP {}", response.statusCode());
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY, "AI provider request failed");
            }

            JsonNode root = objectMapper.readTree(response.body());
            String outputText = extractOutputText(root);
            if (outputText == null || outputText.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY, "AI provider returned an empty response");
            }
            return outputText.trim();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "AI request was interrupted");
        } catch (java.net.http.HttpTimeoutException exception) {
            throw new ResponseStatusException(
                    HttpStatus.GATEWAY_TIMEOUT, "AI provider request timed out");
        } catch (IOException exception) {
            log.warn("Unable to communicate with OpenAI Responses API", exception);
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "Unable to communicate with AI provider");
        }
    }

    private String extractOutputText(JsonNode root) {
        JsonNode output = root.path("output");
        if (!output.isArray()) {
            return null;
        }

        StringBuilder text = new StringBuilder();
        for (JsonNode item : output) {
            if (!"message".equals(item.path("type").asText())) {
                continue;
            }
            JsonNode content = item.path("content");
            if (!content.isArray()) {
                continue;
            }
            for (JsonNode part : content) {
                if ("output_text".equals(part.path("type").asText())) {
                    if (text.length() > 0) {
                        text.append('\n');
                    }
                    text.append(part.path("text").asText(""));
                }
            }
        }
        return text.toString();
    }
}
