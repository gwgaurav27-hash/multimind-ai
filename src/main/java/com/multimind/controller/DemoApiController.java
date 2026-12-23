package com.multimind.controller;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ConcurrentHashMap;

import com.multimind.service.AiProviderService;
import com.multimind.service.AiProviderService.ProviderException;
import com.multimind.service.AiProviderService.ProviderInfo;
import com.multimind.service.AiProviderService.TextResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class DemoApiController {
    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();
    private final AiProviderService aiProviderService;

    public DemoApiController(AiProviderService aiProviderService) {
        this.aiProviderService = aiProviderService;
    }

    @GetMapping("/providers")
    public List<ProviderInfo> providers() {
        return aiProviderService.providers();
    }

    @PostMapping("/auth/register")
    public Map<String, Boolean> register(@RequestBody AuthRequest request) {
        return Map.of("success", true);
    }

    @PostMapping("/auth/login")
    public Map<String, Boolean> login(@RequestBody AuthRequest request) {
        return Map.of("success", true);
    }

    @PostMapping("/chat/compare")
    public CompareResponse compare(@RequestBody CompareRequest request) {
        requireRequest(request != null, "A comparison request is required.");
        requireRequest(request.models() != null && !request.models().isEmpty(), "Select at least one model.");
        String prompt = request.prompt();
        requireRequest(prompt != null && !prompt.isBlank(), "Enter a prompt before generating a response.");

        String id = request.conversationId() == null || request.conversationId().isBlank()
            ? UUID.randomUUID().toString()
            : request.conversationId();
        List<ChatResponse> responses;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<CompletableFuture<ChatResponse>> pending = request.models().stream()
                .map(choice -> CompletableFuture.supplyAsync(() -> generateResponse(choice, prompt), executor))
                .toList();
            responses = pending.stream().map(CompletableFuture::join).toList();
        }
        conversations.put(id, new Conversation(id, prompt, responses));
        return new CompareResponse(id, responses);
    }

    @PostMapping("/chat/judge")
    public JudgeResponse judge(@RequestBody JudgeRequest request) {
        requireRequest(request != null, "A judge request is required.");
        Conversation conversation = request.conversationId() == null
            ? null
            : conversations.get(request.conversationId());
        if (conversation == null) {
            throw new ProviderException(
                org.springframework.http.HttpStatus.NOT_FOUND,
                "Conversation not found. Generate model responses before using the AI Judge."
            );
        }
        String comparison = conversation.responses().stream()
            .filter(response -> response.error() == null)
            .map(response -> response.provider() + " (" + response.model() + "):\n" + response.content())
            .reduce((first, second) -> first + "\n\n" + second)
            .orElseThrow(() -> new ProviderException(
                org.springframework.http.HttpStatus.BAD_REQUEST,
                "There are no successful model responses to judge."
            ));
        ModelChoice judge = request.judge();
        requireRequest(judge != null, "Select a model to act as judge.");
        TextResult result = aiProviderService.generateText(
            judge.provider(),
            judge.model(),
            "You are a neutral AI response evaluator. Compare the candidate answers to the user's prompt, "
                + "identify the most accurate and useful points, and provide one concise combined answer. "
                + "Do not claim certainty where the candidates disagree.\n\nUser prompt:\n"
                + conversation.lastPrompt() + "\n\nCandidate answers:\n" + comparison
        );
        return new JudgeResponse(
            result.content(),
            "Evaluated by " + judge.provider() + " using " + judge.model() + "."
        );
    }

    @PostMapping("/prompts/enhance")
    public EnhanceResponse enhance(@RequestBody EnhanceRequest request) {
        requireRequest(request != null, "An enhance request is required.");
        requireRequest(request.prompt() != null && !request.prompt().isBlank(), "Enter a prompt before enhancing it.");
        requireRequest(request.model() != null, "Select a configured model to enhance the prompt.");
        TextResult result = aiProviderService.generateText(
            request.model().provider(),
            request.model().model(),
            "Rewrite the following as a clear, specific prompt while preserving its original intent. "
                + "Return only the rewritten prompt.\n\n" + request.prompt()
        );
        return new EnhanceResponse(result.content());
    }

    @PostMapping("/images/generate")
    public ImageResponse generateImage(@RequestBody ImageRequest request) {
        requireRequest(request != null, "An image request is required.");
        AiProviderService.ImageResult result = aiProviderService.generateImage(request.prompt());
        return new ImageResponse("openai", result.model(), result.imageDataUrl(), result.latencyMs());
    }

    @GetMapping("/conversations")
    public List<ConversationSummary> conversations(@RequestParam(defaultValue = "") String q) {
        String query = q.toLowerCase();
        return conversations.values().stream()
            .filter(conversation -> conversation.lastPrompt().toLowerCase().contains(query))
            .sorted(Comparator.comparing(Conversation::id).reversed())
            .map(conversation -> new ConversationSummary(
                conversation.id(),
                conversation.lastPrompt().length() > 60
                    ? conversation.lastPrompt().substring(0, 60) + "…"
                    : conversation.lastPrompt()
            ))
            .toList();
    }

    @GetMapping("/conversations/{id}")
    public Conversation conversation(@PathVariable String id) {
        Conversation conversation = conversations.get(id);
        if (conversation == null) {
            throw new ProviderException(
                org.springframework.http.HttpStatus.NOT_FOUND,
                "Conversation not found."
            );
        }
        return conversation;
    }

    @ExceptionHandler(ProviderException.class)
    public ResponseEntity<Map<String, String>> handleProviderException(ProviderException exception) {
        return ResponseEntity.status(exception.status()).body(Map.of("message", exception.getMessage()));
    }

    private ChatResponse generateResponse(ModelChoice choice, String prompt) {
        if (choice == null) {
            return new ChatResponse("unknown", "unknown", null, 0, 0, "Select a valid provider and model.");
        }
        try {
            TextResult result = aiProviderService.generateText(choice.provider(), choice.model(), prompt);
            return new ChatResponse(
                choice.provider(),
                choice.model(),
                result.content(),
                result.latencyMs(),
                result.totalTokens(),
                null
            );
        } catch (ProviderException exception) {
            return new ChatResponse(
                choice.provider(),
                choice.model(),
                null,
                0,
                0,
                exception.getMessage()
            );
        }
    }

    private void requireRequest(boolean condition, String message) {
        if (!condition) {
            throw new ProviderException(org.springframework.http.HttpStatus.BAD_REQUEST, message);
        }
    }

    public record AuthRequest(String username, String password, String email) {}
    public record ModelChoice(String provider, String model) {}
    public record CompareRequest(String conversationId, String prompt, List<ModelChoice> models) {}
    public record ChatResponse(
        String provider,
        String model,
        String content,
        int latencyMs,
        int totalTokens,
        String error
    ) {}
    public record CompareResponse(String conversationId, List<ChatResponse> responses) {}
    public record JudgeRequest(String conversationId, ModelChoice judge) {}
    public record JudgeResponse(String finalAnswer, String reasoning) {}
    public record EnhanceRequest(String prompt, ModelChoice model) {}
    public record EnhanceResponse(String enhancedPrompt) {}
    public record ImageRequest(String prompt) {}
    public record ImageResponse(String provider, String model, String imageDataUrl, int latencyMs) {}
    public record ConversationSummary(String id, String title) {}
    public record Conversation(String id, String lastPrompt, List<ChatResponse> responses) {}
}
