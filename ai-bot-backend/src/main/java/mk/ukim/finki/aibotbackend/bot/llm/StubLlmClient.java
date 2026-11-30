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
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Component;

/**
 * LLM-backed decision maker with a deterministic extraction fallback.
 * Reddit's old interface includes a generic "Welcome to Reddit" banner even
 * on normal subreddit listings, so block detection checks for actual post
 * records before deciding that a page is inaccessible.
 */
@Component
@Slf4j
public class StubLlmClient implements LlmClient {
    private static final int MAX_DOM_CHARS = 16000;
    private static final int MAX_PAGES = 3;
    private static final String NEXT_LINK = "span.next-button a";
    private static final String POST_SELECTOR = "div.thing[data-fullname]";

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
        } catch (Exception exception) {
            throw new BotExecutionException("LlmClient.complete() failed.", exception);
        }
    }

    @Override
    public BotDecision decideNextAction(
            PageSnapshot snapshot,
            String goal,
            List<BotAction> history
    ) {
        log.info("Decide: url={} title='{}' domLength={} history={}",
                snapshot.url(), snapshot.title(),
                snapshot.domContent() == null ? 0 : snapshot.domContent().length(),
                history.size());

        int visiblePostCount = countPostCards(snapshot);
        log.info("Reddit post cards detected on current page: {}", visiblePostCount);

        if (looksBlocked(snapshot)) {
            return finish("Reddit returned a login/block/age-verification page at " + snapshot.url());
        }

        if (llmProperties.apiKey() == null || llmProperties.apiKey().isBlank()) {
            log.warn("llm.api-key is empty (set LLM_API_KEY in .env). Using the built-in extraction fallback.");
            return fallback(history, "no LLM API key configured");
        }

        try {
            BotDecision decision = askModel(snapshot, goal, history);
            log.info("LLM decision: action={} target={} goalReached={} rationale={}",
                    decision.action().type(), decision.action().target(),
                    decision.goalReached(), decision.rationale());

            BotActionType actionType = decision.action().type();
            if (actionType == BotActionType.LOGIN
                    || actionType == BotActionType.NAVIGATE
                    || actionType == BotActionType.TYPE
                    || (actionType == BotActionType.CLICK
                    && decision.action().target() != null
                    && decision.action().target().toLowerCase().contains("login"))) {
                log.warn("Ignoring login/navigation/typing action during anonymous Reddit extraction.");
                return fallback(history, "only listing extraction actions are allowed");
            }

            if ((decision.goalReached() || actionType == BotActionType.FINISH)
                    && extractCount(history) == 0) {
                log.warn("LLM tried to finish before any EXTRACT. Overriding with extraction.");
                return fallback(history, "premature finish from LLM");
            }

            if (!decision.goalReached()
                    && needsTarget(decision.action())
                    && decision.action().target() == null) {
                return fallback(history, "LLM action without a target");
            }

            return decision;
        } catch (Exception exception) {
            log.warn("LLM decision failed ({}). Using the built-in fallback strategy.",
                    exception.getMessage());
            return fallback(history, "LLM error: " + exception.getMessage());
        }
    }

    private BotDecision askModel(
            PageSnapshot snapshot,
            String goal,
            List<BotAction> history
    ) throws Exception {
        String system = """
                You extract posts from a public Reddit listing for Macedonian-language analysis.
                The browser is already on the requested subreddit. The page may contain a
                generic "Welcome to Reddit" banner; that banner does NOT mean the page is
                blocked or requires login. If POST records are present in PAGE TEXT, extract
                them. Never log in, ask for credentials, navigate to another URL, or type
                into a form. Respond with ONLY a JSON object, no prose or markdown fences:
                {"actionType":"CLICK|SCROLL|WAIT|EXTRACT|FINISH",
                 "target":"string or null","value":"string or null",
                 "reasoning":"short string","goalReached":true|false,"rationale":"short string"}
                Use EXTRACT when posts are shown. To go to the next listing page, use CLICK
                with the CSS selector "span.next-button a". Focus on post titles and self-text,
                not Reddit navigation, sidebar, or welcome-banner text.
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
                POST CARDS DETECTED: %d
                ACTIONS SO FAR:
                %s
                PAGE TEXT (truncated):
                %s
                """.formatted(
                goal,
                snapshot.url(),
                snapshot.title(),
                countPostCards(snapshot),
                historyText,
                pageText(snapshot)
        );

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
        return new BotDecision(
                action,
                json.path("goalReached").asBoolean(false),
                json.path("rationale").asText("")
        );
    }

    /**
     * Deterministic plan used when the LLM is unavailable or gives an invalid
     * action: EXTRACT, next page, EXTRACT, next page, EXTRACT, FINISH.
     */
    private BotDecision fallback(List<BotAction> history, String reason) {
        long extracts = extractCount(history);
        BotAction last = history.isEmpty() ? null : history.get(history.size() - 1);

        BotAction action;
        if (extracts >= MAX_PAGES) {
            action = new BotAction(
                    BotActionType.FINISH,
                    null,
                    null,
                    "Collected " + extracts + " pages (" + reason + ")"
            );
        } else if (last == null || last.type() != BotActionType.EXTRACT) {
            action = new BotAction(
                    BotActionType.EXTRACT,
                    null,
                    null,
                    "Extract posts from this page (" + reason + ")"
            );
        } else {
            action = new BotAction(
                    BotActionType.CLICK,
                    NEXT_LINK,
                    null,
                    "Go to the next page (" + reason + ")"
            );
        }

        return new BotDecision(action, false, "fallback strategy: " + reason);
    }

    private BotDecision finish(String reason) {
        log.warn("Finishing Reddit extraction: {}", reason);
        return new BotDecision(
                new BotAction(BotActionType.FINISH, null, null, reason),
                false,
                reason
        );
    }

    /**
     * A real Reddit block/login page is only reported when no post records are
     * present. In particular, the "Welcome to Reddit" banner on a normal old
     * Reddit page is not a block condition.
     */
    private static boolean looksBlocked(PageSnapshot snapshot) {
        Document document = Jsoup.parse(
                snapshot.domContent() == null ? "" : snapshot.domContent(),
                snapshot.url() == null ? "" : snapshot.url()
        );
        Elements postCards = document.select(POST_SELECTOR);
        if (!postCards.isEmpty()) {
            return false;
        }

        document.select("script, style, noscript, svg, head, [hidden], [aria-hidden=true]").remove();
        String title = snapshot.title() == null ? "" : snapshot.title().toLowerCase().trim();
        String url = snapshot.url() == null ? "" : snapshot.url().toLowerCase();
        String visibleText = document.body() == null
                ? ""
                : document.body().text().toLowerCase();

        return title.contains("blocked")
                || title.equals("log in")
                || title.equals("login")
                || url.contains("/login")
                || visibleText.contains("whoa there, pardner")
                || visibleText.contains("you must be 18 or older")
                || visibleText.contains("confirm your age to continue");
    }

    private static int countPostCards(PageSnapshot snapshot) {
        if (snapshot.domContent() == null || snapshot.domContent().isBlank()) {
            return 0;
        }
        Document document = Jsoup.parse(snapshot.domContent(), snapshot.url());
        return document.select(POST_SELECTOR).size();
    }

    private static boolean needsTarget(BotAction action) {
        return action.type() == BotActionType.NAVIGATE
                || action.type() == BotActionType.CLICK
                || action.type() == BotActionType.TYPE;
    }

    private static long extractCount(List<BotAction> history) {
        return history.stream().filter(action -> action.type() == BotActionType.EXTRACT).count();
    }

    /** Sends post titles and self-text to the selected LLM, not page chrome. */
    private static String pageText(PageSnapshot snapshot) {
        if (snapshot.domContent() == null) {
            return "";
        }

        Document document = Jsoup.parse(snapshot.domContent(), snapshot.url());
        document.select("script, style, noscript, svg, head, [hidden], [aria-hidden=true]").remove();
        Elements things = document.select(POST_SELECTOR);

        if (things.isEmpty()) {
            String fallbackText = document.body() == null ? "" : document.body().text();
            return truncate(fallbackText);
        }

        StringBuilder postsText = new StringBuilder();
        int index = 1;
        for (Element thing : things) {
            Element titleElement = thing.selectFirst("a.title");
            Element bodyElement = thing.selectFirst("div.usertext-body div.md");
            String author = thing.attr("data-author");
            String title = titleElement == null ? "" : titleElement.text();
            String body = bodyElement == null ? "" : bodyElement.text();

            if (title.isBlank() && body.isBlank()) {
                continue;
            }

            postsText.append("POST ").append(index++)
                    .append(" [").append(thing.attr("data-fullname")).append("]");
            if (!author.isBlank()) {
                postsText.append(" by u/").append(author);
            }
            if (!title.isBlank()) {
                postsText.append("\nTITLE: ").append(title);
            }
            if (!body.isBlank()) {
                postsText.append("\nTEXT: ").append(body);
            }
            postsText.append("\n\n");

            if (postsText.length() >= MAX_DOM_CHARS) {
                break;
            }
        }

        return truncate(postsText.toString());
    }

    private static String truncate(String value) {
        return value.substring(0, Math.min(MAX_DOM_CHARS, value.length()));
    }

    private JsonNode post(Map<String, Object> body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(llmProperties.baseUrl() + "/chat/completions"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + llmProperties.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
        if (response.statusCode() >= 400) {
            throw new BotExecutionException(
                    "LLM provider returned HTTP " + response.statusCode() + ": " + response.body()
            );
        }
        return objectMapper.readTree(response.body());
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String stripFences(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```[a-zA-Z]*\\s*", "");
            trimmed = trimmed.replaceFirst("```$", "");
        }
        return trimmed.trim();
    }
}