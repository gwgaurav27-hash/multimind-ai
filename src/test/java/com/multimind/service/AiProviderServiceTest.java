package com.multimind.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AiProviderServiceTest {
    private MockRestServiceServer server;
    private AiProviderService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        service = new AiProviderService(
            builder.build(),
            "openai-test-key",
            "gemini-test-key",
            "gpt-4.1-mini",
            "gemini-helium",
            "gpt-image-2.5-flare"
        );
    }

    @Test
    void mapsOpenAiChatCompletionAndUsage() {
        server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "Bearer openai-test-key"))
            .andExpect(content().json("""
                {"model":"gpt-4.1-mini","messages":[{"role":"user","content":"Hello"}]}
                """))
            .andRespond(withSuccess("""
                {"choices":[{"message":{"content":"Hello from OpenAI"}}],"usage":{"total_tokens":17}}
                """, MediaType.APPLICATION_JSON));

        AiProviderService.TextResult result = service.generateText("openai", "gpt-4.1-mini", "Hello");

        assertThat(result.content()).isEqualTo("Hello from OpenAI");
        assertThat(result.totalTokens()).isEqualTo(17);
        server.verify();
    }

    @Test
    void mapsGeminiGenerateContentResponse() {
        server.expect(requestTo(
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-helium:generateContent"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("x-goog-api-key", "gemini-test-key"))
            .andExpect(content().json("""
                {"contents":[{"parts":[{"text":"Hello"}]}]}
                """))
            .andRespond(withSuccess("""
                {"candidates":[{"content":{"parts":[{"text":"Hello from Gemini"}]}}],
                 "usageMetadata":{"totalTokenCount":23}}
                """, MediaType.APPLICATION_JSON));

        AiProviderService.TextResult result = service.generateText("gemini", "gemini-helium", "Hello");

        assertThat(result.content()).isEqualTo("Hello from Gemini");
        assertThat(result.totalTokens()).isEqualTo(23);
        server.verify();
    }

    @Test
    void mapsOpenAiImageBase64ToBrowserRenderableDataUrl() {
        server.expect(requestTo("https://api.openai.com/v1/images/generations"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "Bearer openai-test-key"))
            .andExpect(content().json("""
                {"model":"gpt-image-2.5-flare","prompt":"A lion","size":"1024x1024","output_format":"png"}
                """))
            .andRespond(withSuccess("""
                {"data":[{"b64_json":"aGVsbG8="}]}
                """, MediaType.APPLICATION_JSON));

        AiProviderService.ImageResult result = service.generateImage("A lion");

        assertThat(result.model()).isEqualTo("gpt-image-2.5-flare");
        assertThat(result.imageDataUrl()).isEqualTo("data:image/png;base64,aGVsbG8=");
        server.verify();
    }

    @Test
    void reportsMissingCredentialsInsteadOfReturningDemoContent() {
        AiProviderService unconfigured = new AiProviderService(
            RestClient.builder().build(),
            "",
            "",
            "gpt-4.1-mini",
            "gemini-helium",
            "gpt-image-2.5-flare"
        );

        assertThat(unconfigured.providers()).allMatch(provider -> !provider.enabled());
        assertThatThrownBy(() -> unconfigured.generateText("openai", "gpt-4.1-mini", "Hello"))
            .isInstanceOf(AiProviderService.ProviderException.class)
            .hasMessageContaining("Set OPENAI_API_KEY");
        assertThatThrownBy(() -> unconfigured.generateImage("A lion"))
            .isInstanceOf(AiProviderService.ProviderException.class)
            .hasMessageContaining("Set OPENAI_API_KEY");
        assertThatThrownBy(() -> unconfigured.generateText("unsupported", "unknown", "Hello"))
            .isInstanceOf(AiProviderService.ProviderException.class)
            .hasMessageContaining("Unknown AI provider");
    }

    @Test
    void exposesCurrentModelsAndOfficialCredentialSetupLinks() {
        assertThat(service.providers()).extracting(AiProviderService.ProviderInfo::id)
            .containsExactly("openai", "gemini");
        assertThat(service.providers()).extracting(provider -> provider.models().get(0))
            .containsExactly("gpt-4.1-mini", "gemini-helium");
        assertThat(service.providers()).extracting(AiProviderService.ProviderInfo::setupUrl)
            .containsExactly(
                "https://platform.openai.com/api-keys",
                "https://aistudio.google.com/app/apikey"
            );
    }

    @Test
    void explainsProviderRateLimitWithoutExposingCredentials() {
        server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
            .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"test response\"}"));

        assertThatThrownBy(() -> service.generateText("openai", "gpt-4.1-mini", "Hello"))
            .isInstanceOf(AiProviderService.ProviderException.class)
            .hasMessageContaining("HTTP 429")
            .hasMessageContaining("usage quota")
            .hasMessageNotContaining("openai-test-key");
        server.verify();
    }

    @Test
    void retriesTemporaryProviderOutageAndSucceeds() {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-helium:generateContent";
        server.expect(requestTo(url))
            .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo(url))
            .andRespond(withSuccess("""
                {"candidates":[{"content":{"parts":[{"text":"Recovered response"}]}}]}
                """, MediaType.APPLICATION_JSON));

        AiProviderService.TextResult result = service.generateText("gemini", "gemini-helium", "Hello");

        assertThat(result.content()).isEqualTo("Recovered response");
        server.verify();
    }

    @Test
    void explainsTemporaryProviderOutageAfterRetries() {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-helium:generateContent";
        for (int attempt = 0; attempt <= 2; attempt++) {
            server.expect(requestTo(url))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        }

        assertThatThrownBy(() -> service.generateText("gemini", "gemini-helium", "Hello"))
            .isInstanceOf(AiProviderService.ProviderException.class)
            .hasMessageContaining("HTTP 503")
            .hasMessageContaining("temporarily unavailable or overloaded");
        server.verify();
    }
}
