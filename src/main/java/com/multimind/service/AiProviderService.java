package com.multimind.service;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Service
public class AiProviderService {
    private static final String OPENAI_MODEL = "gpt-4.1-mini";
    private static final String GEMINI_MODEL = "gemini-helium";
    private static final String IMAGE_MODEL = "gpt-image-2.5-flare";
    private static final int MAX_PROVIDER_RETRIES = 2;
    private static final long INITIAL_RETRY_DELAY_MILLIS = 500;

    private final RestClient restClient;
    private final String openAiKey;
    private final String geminiKey;
    private final String openAiModel;
    private final String geminiModel;
    private final String imageModel;

    public AiProviderService(
        RestClient restClient,
        @Value("${ai.providers.openai.api-key:}") String openAiKey,
        @Value("${ai.providers.gemini.api-key:}") String geminiKey,
        @Value("${ai.providers.openai.model:" + OPENAI_MODEL + "}") String openAiModel,
        @Value("${ai.providers.gemini.model:" + GEMINI_MODEL + "}") String geminiModel,
        @Value("${ai.providers.openai.image-model:" + IMAGE_MODEL + "}") String imageModel
    ) {
        this.restClient = restClient;
        this.openAiKey = openAiKey;
        this.geminiKey = geminiKey;
        this.openAiModel = openAiModel;
        this.geminiModel = geminiModel;
        this.imageModel = imageModel;
    }

    public List<ProviderInfo> providers() {
        return List.of(
            new ProviderInfo(
                "openai", "OpenAI", configured(openAiKey), List.of(openAiModel),
                "OPENAI_API_KEY", "https://platform.openai.com/api-keys"
            ),
            new ProviderInfo(
                "gemini", "Gemini", configured(geminiKey), List.of(geminiModel),
                "GEMINI_API_KEY", "https://aistudio.google.com/app/apikey"
            )
        );
    }

    public TextResult generateText(String provider, String model, String prompt) {
        requirePrompt(prompt);
        String normalizedProvider = provider == null ? "" : provider.toLowerCase(Locale.ROOT);
        String expectedModel = switch (normalizedProvider) {
            case "openai" -> openAiModel;
            case "gemini" -> geminiModel;
            default -> throw new ProviderException(HttpStatus.BAD_REQUEST, "Unknown AI provider.");
        };
        if (!expectedModel.equals(model)) {
            throw new ProviderException(
                HttpStatus.BAD_REQUEST,
                "The selected model is not supported for " + normalizedProvider + ". Refresh the dashboard and try again."
            );
        }

        String key = switch (normalizedProvider) {
            case "openai" -> openAiKey;
            case "gemini" -> geminiKey;
            default -> throw new ProviderException(HttpStatus.BAD_REQUEST, "Unknown AI provider.");
        };
        requireKey(normalizedProvider, key);

        long start = System.nanoTime();
        JsonNode response = switch (normalizedProvider) {
            case "openai" -> postJson(
                "https://api.openai.com/v1/chat/completions",
                Map.of("Authorization", "Bearer " + openAiKey),
                Map.of(
                    "model", model,
                    "messages", List.of(Map.of("role", "user", "content", prompt))
                ),
                "OpenAI"
            );
            case "gemini" -> postJson(
                "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent",
                Map.of("x-goog-api-key", geminiKey),
                Map.of("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt))))),
                "Gemini"
            );
            default -> throw new ProviderException(HttpStatus.BAD_REQUEST, "Unknown AI provider.");
        };

        String content = switch (normalizedProvider) {
            case "openai" -> openAiContent(response);
            case "gemini" -> geminiContent(response);
            default -> throw new ProviderException(HttpStatus.BAD_REQUEST, "Unknown AI provider.");
        };
        if (content.isBlank()) {
            throw invalidResponse(normalizedProvider);
        }
        return new TextResult(content, tokenCount(normalizedProvider, response), elapsedMillis(start));
    }

    public ImageResult generateImage(String prompt) {
        requirePrompt(prompt);
        requireKey("openai", openAiKey);

        long start = System.nanoTime();
        JsonNode response = postJson(
            "https://api.openai.com/v1/images/generations",
            Map.of("Authorization", "Bearer " + openAiKey),
            Map.of(
                "model", imageModel,
                "prompt", prompt,
                "size", "1024x1024",
                "output_format", "png"
            ),
            "OpenAI"
        );
        JsonNode image = response.path("data").path(0);
        String imageDataUrl;
        if (image.hasNonNull("b64_json") && !image.path("b64_json").asText().isBlank()) {
            imageDataUrl = "data:image/png;base64," + image.path("b64_json").asText();
        } else {
            throw invalidResponse("OpenAI image");
        }
        return new ImageResult(imageModel, imageDataUrl, elapsedMillis(start));
    }

    private JsonNode postJson(
        String url,
        Map<String, String> headers,
        Map<String, Object> body,
        String providerName
    ) {
        for (int attempt = 0; ; attempt++) {
            try {
                RestClient.RequestBodySpec request = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON);
                headers.forEach(request::header);
                JsonNode response = request.body(body).retrieve().body(JsonNode.class);
                if (response == null) {
                    throw invalidResponse(providerName);
                }
                return response;
            } catch (RestClientResponseException exception) {
                int status = exception.getStatusCode().value();
                if (isTransientStatus(status) && attempt < MAX_PROVIDER_RETRIES) {
                    waitBeforeRetry(attempt, providerName);
                    continue;
                }
                String reason = switch (status) {
                    case 401, 403 -> " Check that your API key is valid and has access to this model.";
                    case 404 -> " The configured model may be unavailable to your account; check the model setting.";
                    case 429 -> " Wait briefly if this is a rate limit. If your usage quota is exhausted, enable billing or increase your provider's usage limit.";
                    case 502, 503, 504 -> " The service is temporarily unavailable or overloaded. Try again in a minute.";
                    default -> " Check the model and API access.";
                };
                throw new ProviderException(
                    HttpStatus.BAD_GATEWAY,
                    providerName + " rejected the request (HTTP " + status + ")." + reason
                );
            } catch (ResourceAccessException exception) {
                if (attempt < MAX_PROVIDER_RETRIES) {
                    waitBeforeRetry(attempt, providerName);
                    continue;
                }
                throw new ProviderException(
                    HttpStatus.BAD_GATEWAY,
                    "Could not reach " + providerName + " after retries. Check your network connection and try again."
                );
            } catch (RestClientException exception) {
                throw invalidResponse(providerName);
            }
        }
    }

    private boolean isTransientStatus(int status) {
        return status == 502 || status == 503 || status == 504;
    }

    private void waitBeforeRetry(int attempt, String providerName) {
        try {
            Thread.sleep(INITIAL_RETRY_DELAY_MILLIS << attempt);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ProviderException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "The request to " + providerName + " was interrupted while waiting to retry."
            );
        }
    }

    private String openAiContent(JsonNode response) {
        JsonNode content = response.path("choices").path(0).path("message").path("content");
        if (content.isTextual()) {
            return content.asText();
        }
        if (content.isArray()) {
            StringBuilder result = new StringBuilder();
            content.forEach(part -> {
                if (part.hasNonNull("text")) {
                    if (!result.isEmpty()) {
                        result.append('\n');
                    }
                    result.append(part.path("text").asText());
                }
            });
            return result.toString();
        }
        return "";
    }

    private String geminiContent(JsonNode response) {
        StringBuilder result = new StringBuilder();
        response.path("candidates").path(0).path("content").path("parts").forEach(part -> {
            if (part.hasNonNull("text")) {
                if (!result.isEmpty()) {
                    result.append('\n');
                }
                result.append(part.path("text").asText());
            }
        });
        return result.toString();
    }

    private int tokenCount(String provider, JsonNode response) {
        return switch (provider) {
            case "openai" -> response.path("usage").path("total_tokens").asInt(0);
            default -> response.path("usageMetadata").path("totalTokenCount").asInt(0);
        };
    }

    private void requireKey(String provider, String key) {
        if (!configured(key)) {
            String variable = switch (provider) {
                case "openai" -> "OPENAI_API_KEY";
                default -> "GEMINI_API_KEY";
            };
            throw new ProviderException(
                HttpStatus.SERVICE_UNAVAILABLE,
                providerName(provider) + " is not configured. Set " + variable
                    + " in your local .env file or application environment, then restart the app."
            );
        }
    }

    private void requirePrompt(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            throw new ProviderException(HttpStatus.BAD_REQUEST, "Enter a prompt before generating a response.");
        }
        if (prompt.length() > 8000) {
            throw new ProviderException(HttpStatus.BAD_REQUEST, "Prompts must be 8,000 characters or fewer.");
        }
    }

    private boolean configured(String key) {
        return key != null && !key.isBlank();
    }

    private String providerName(String provider) {
        return switch (provider) {
            case "openai" -> "OpenAI";
            default -> "Gemini";
        };
    }

    private ProviderException invalidResponse(String provider) {
        return new ProviderException(
            HttpStatus.BAD_GATEWAY,
            provider + " returned an unexpected response. Check the model and API access, then try again."
        );
    }

    private int elapsedMillis(long start) {
        return (int) ((System.nanoTime() - start) / 1_000_000);
    }

    public record ProviderInfo(
        String id,
        String name,
        boolean enabled,
        List<String> models,
        String environmentVariable,
        String setupUrl
    ) {}
    public record TextResult(String content, int totalTokens, int latencyMs) {}
    public record ImageResult(String model, String imageDataUrl, int latencyMs) {}

    public static class ProviderException extends RuntimeException {
        private final HttpStatus status;

        public ProviderException(HttpStatus status, String message) {
            super(message);
            this.status = status;
        }

        public HttpStatus status() {
            return status;
        }
    }
}
