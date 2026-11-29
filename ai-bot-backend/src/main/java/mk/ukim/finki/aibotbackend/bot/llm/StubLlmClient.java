package mk.ukim.finki.aibotbackend.bot.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import mk.ukim.finki.aibotbackend.bot.browser.PageSnapshot;
import mk.ukim.finki.aibotbackend.model.enums.BotActionType;
import mk.ukim.finki.aibotbackend.model.exception.BotExecutionException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

/**
 * LLM-backed decision maker with a deterministic fallback. If the LLM is
 * unavailable, misconfigured or answers nonsense, the bot still extracts.
 */
@Component
@Slf4j
public class StubLlmClient implements LlmClient {
    private static final int MAX_DOM_CHARS = 8000;
    private static final int MAX_PAGES = 3;
    private static final String NEXT_LINK = "span.next-button a";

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
        log.info("Decide: url={} title='{}' domLength={} history={}",
                snapshot.url(), snapshot.title(),
                snapshot.domContent() == null ? 0 : snapshot.domContent().length(),
                history.size());

        if (looksBlocked(snapshot)) {
            return finish("Page looks like a block/login/over-18 wall: " + snapshot.title());
        }

        if (llmProperties.apiKey() == null || llmProperties.apiKey().isBlank()) {
            log.warn("llm.api-key is empty (set LLM_API_KEY in .env). Using the built-in fallback strategy.");
            return fallback(history, "no LLM API key configured");
        }

        try {
            BotDecision decision = askModel(snapshot, goal, history);
            log.info("LLM decision: action={} target={} goalReached={} rationale={}",
                    decision.action().type(), decision.action().target(),
                    decision.goalReached(), decision.rationale());

            if (decision.goalReached() && extractCount(history) == 0) {
                log.warn("LLM claimed the goal was reached before any EXTRACT. Overriding.");
                return fallback(history, "premature goalReached from LLM");
            }
            if (!decision.goalReached() && needsTarget(decision.action()) && decision.action().target() == null) {
                return fallback(history, "LLM action without a target");
            }
            return decision;
        } catch (Exception e) {
            log.warn("LLM decision failed ({}). Using the built-in fallback strategy.", e.getMessage());
            return fallback(history, "LLM error: " + e.getMessage());
        }
    }

    private BotDecision askModel(PageSnapshot snapshot, String goal, List<BotAction> history) throws Exception {
        String system = """
            You control a web browser to extract Macedonian social-media content.
            Respond with ONLY a JSON object, no prose, no markdown fences, matching:
            {"actionType":"NAVIGATE|CLICK|TYPE|SCROLL|WAIT|EXTRACT|LOGIN|FINISH",
             "target":"string or null","value":"string or null",
             "reasoning":"short string","goalReached":true|false,"rationale":"short string"}
            Use EXTRACT on a page that lists posts. Use CLICK with the CSS selector
            "span.next-button a" to go to the next page of a listing.
            """;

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
            PAGE TEXT (truncated):
            %s
            """.formatted(goal, snapshot.url(), snapshot.title(), historyText, pageText(snapshot));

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
        JsonNode json = objectMapper.readTree(stripFences(raw));

        BotActionType type = BotActionType.valueOf(json.path("actionType").asText("WAIT"));
        BotAction action = new BotAction(
                type,
                textOrNull(json, "target"),
                textOrNull(json, "value"),
                json.path("reasoning").asText("")
        );
        return new BotDecision(action, json.path("goalReached").asBoolean(false), json.path("rationale").asText(""));
    }

    /**
     * Fixed plan: EXTRACT, next page, EXTRACT, next page, EXTRACT, FINISH.
     */
    private BotDecision fallback(List<BotAction> history, String why) {
        long extracts = extractCount(history);
        BotAction last = history.isEmpty() ? null : history.get(history.size() - 1);

        BotAction action;
        if (extracts >= MAX_PAGES) {
            action = new BotAction(BotActionType.FINISH, null, null, "Collected " + extracts + " pages (" + why + ")");
        } else if (last == null || last.type() != BotActionType.EXTRACT) {
            action = new BotAction(BotActionType.EXTRACT, null, null, "Extract posts from this page (" + why + ")");
        } else {
            action = new BotAction(BotActionType.CLICK, NEXT_LINK, null, "Go to the next page (" + why + ")");
        }
        return new BotDecision(action, false, "fallback strategy: " + why);
    }

    private BotDecision finish(String reason) {
        log.warn("Finishing: {}", reason);
        return new BotDecision(new BotAction(BotActionType.FINISH, null, null, reason), false, reason);
    }

    private static boolean looksBlocked(PageSnapshot snapshot) {
        String title = snapshot.title() == null ? "" : snapshot.title().toLowerCase();
        String dom = snapshot.domContent() == null ? "" : snapshot.domContent();
        return title.contains("blocked")
                || title.contains("log in")
                || dom.contains("Whoa there, pardner")
                || dom.contains("you must be 18 or older");
    }

    private static boolean needsTarget(BotAction action) {
        return action.type() == BotActionType.NAVIGATE
                || action.type() == BotActionType.CLICK
                || action.type() == BotActionType.TYPE;
    }

    private static long extractCount(List<BotAction> history) {
        return history.stream().filter(a -> a.type() == BotActionType.EXTRACT).count();
    }

    /**
     * Old reddit pages start with huge head/script blocks; send only visible text.
     */
    private static String pageText(PageSnapshot snapshot) {
        if (snapshot.domContent() == null) {
            return "";
        }
        Document doc = Jsoup.parse(snapshot.domContent(), snapshot.url());
        doc.select("script, style, noscript, svg, head").remove();
        String text = doc.body() == null ? "" : doc.body().text();
        return text.substring(0, Math.min(MAX_DOM_CHARS, text.length()));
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