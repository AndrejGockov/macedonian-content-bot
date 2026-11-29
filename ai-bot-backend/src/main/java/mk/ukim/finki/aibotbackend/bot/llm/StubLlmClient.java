package mk.ukim.finki.aibotbackend.bot.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import mk.ukim.finki.aibotbackend.bot.browser.PageSnapshot;
import mk.ukim.finki.aibotbackend.model.enums.BotActionType;
import mk.ukim.finki.aibotbackend.model.exception.BotExecutionException;
import org.springframework.stereotype.Component;

/**
 * Placeholder so the application boots before the assignment is implemented.
 * TODO(student): Replace this bean with an implementation backed by a real LLM.
 */
@Component
public class StubLlmClient implements LlmClient {
    private static final int MAX_DOM_CHARS = 8000;

    private final LlmProperties llmProperties;
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public StubLlmClient(LlmProperties llmProperties) {
        this.llmProperties = llmProperties;
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        try {
            Map<String, Object> body = Map.of(
                    "model", llmProperties.model(),
                    "messages", List.of(
                            Map.of("role", "system", "content", systemPrompt),
                            Map.of("role", "user", "content", userPrompt)
                    ),
                    "temperature", 0.2
            );
            JsonNode response = post(body);
            return response.at("/choices/0/message/content").asText();
        } catch (Exception e) {
            throw new BotExecutionException("LlmClient.complete() failed.", e);
        }
    }

    @Override
    public BotDecision decideNextAction(PageSnapshot snapshot, String goal, List<BotAction> history) {
        String system = """
            You control a web browser to extract Macedonian social-media content.
            Respond with ONLY a JSON object, no prose, no markdown fences, matching:
            {"actionType":"NAVIGATE|CLICK|TYPE|SCROLL|WAIT|EXTRACT|LOGIN|FINISH",
             "target":"string or null","value":"string or null",
             "reasoning":"short string","goalReached":true|false,"rationale":"short string"}
            """;

        String domExcerpt = snapshot.domContent() == null
                ? ""
                : snapshot.domContent().substring(0, Math.min(MAX_DOM_CHARS, snapshot.domContent().length()));

        StringBuilder historyText = new StringBuilder();
        for (BotAction action : history) {
            historyText.append("- ").append(action.type())
                    .append(action.target() != null ? " -> " + action.target() : "")
                    .append('\n');
        }

        String user = """
            GOAL: %s
            CURRENT URL: %s
            PAGE TITLE: %s
            ACTIONS SO FAR:
            %s
            PAGE CONTENT (truncated):
            %s
            """.formatted(goal, snapshot.url(), snapshot.title(), historyText, domExcerpt);

        try {
            Map<String, Object> body = Map.of(
                    "model", llmProperties.model(),
                    "messages", List.of(
                            Map.of("role", "system", "content", system),
                            Map.of("role", "user", "content", user)
                    ),
                    "temperature", 0.0
            );
            JsonNode response = post(body);
            String raw = response.at("/choices/0/message/content").asText();
            JsonNode decisionJson = objectMapper.readTree(stripFences(raw));

            BotActionType type = BotActionType.valueOf(decisionJson.path("actionType").asText("WAIT"));
            BotAction action = new BotAction(
                    type,
                    textOrNull(decisionJson, "target"),
                    textOrNull(decisionJson, "value"),
                    decisionJson.path("reasoning").asText("")
            );
            return new BotDecision(
                    action,
                    decisionJson.path("goalReached").asBoolean(false),
                    decisionJson.path("rationale").asText("")
            );
        } catch (Exception e) {
            // Fail safe: stop the loop for this target rather than crash the session.
            return new BotDecision(
                    new BotAction(BotActionType.FINISH, null, null, "LLM decision failed: " + e.getMessage()),
                    true,
                    "Stopping after an LLM error."
            );
        }
    }

    private JsonNode post(Map<String, Object> body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(llmProperties.baseUrl() + "/chat/completions"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + llmProperties.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new BotExecutionException("LLM provider returned HTTP " + response.statusCode() + ": " + response.body());
        }
        return objectMapper.readTree(response.body());
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String stripFences(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```[a-zA-Z]*\\n", "");
            trimmed = trimmed.replaceFirst("```$", "");
        }
        return trimmed.trim();
    }
}