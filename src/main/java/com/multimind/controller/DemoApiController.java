package com.multimind.controller;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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

    @GetMapping("/providers")
    public List<Provider> providers() {
        return List.of(
            new Provider("openai", "OpenAI (demo)", true, List.of("gpt-4o-mini", "gpt-4.1-mini")),
            new Provider("gemini", "Gemini (demo)", true, List.of("gemini-2.0-flash")),
            new Provider("claude", "Claude (demo)", true, List.of("claude-3-5-haiku"))
        );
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
        String id = request.conversationId() == null || request.conversationId().isBlank()
            ? UUID.randomUUID().toString()
            : request.conversationId();
        List<ChatResponse> responses = request.models().stream()
            .map(model -> new ChatResponse(
                model.provider(),
                model.model(),
                "This is a demo response from " + model.model() + " (" + model.provider()
                    + "). No external AI service was contacted.\n\n"
                    + "Your prompt: " + request.prompt(),
                120,
                Math.max(1, request.prompt().length() / 4),
                null
            ))
            .toList();
        conversations.put(id, new Conversation(id, request.prompt(), responses));
        return new CompareResponse(id, responses);
    }

    @PostMapping("/chat/judge")
    public JudgeResponse judge(@RequestBody JudgeRequest request) {
        Conversation conversation = conversations.get(request.conversationId());
        if (conversation == null) {
            throw new IllegalArgumentException("Conversation not found");
        }
        String summary = conversation.responses().stream()
            .map(response -> response.provider() + ": " + response.content())
            .reduce((first, second) -> first + "\n\n" + second)
            .orElse("No model responses are available.");
        return new JudgeResponse(
            "Demo combined answer\n\n" + summary,
            "This is a mock judge result. No external AI service was contacted."
        );
    }

    @PostMapping("/prompts/enhance")
    public EnhanceResponse enhance(@RequestBody EnhanceRequest request) {
        return new EnhanceResponse(
            "Please provide a clear, accurate, and well-structured response to the following request:\n\n"
                + request.prompt()
        );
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
            throw new IllegalArgumentException("Conversation not found");
        }
        return conversation;
    }

    public record Provider(String id, String name, boolean enabled, List<String> models) {}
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
    public record EnhanceRequest(String prompt) {}
    public record EnhanceResponse(String enhancedPrompt) {}
    public record ConversationSummary(String id, String title) {}
    public record Conversation(String id, String lastPrompt, List<ChatResponse> responses) {}
}
