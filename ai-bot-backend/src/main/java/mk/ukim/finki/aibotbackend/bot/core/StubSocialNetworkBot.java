package mk.ukim.finki.aibotbackend.bot.core;

import lombok.extern.slf4j.Slf4j;
import mk.ukim.finki.aibotbackend.bot.browser.BrowserAgent;
import mk.ukim.finki.aibotbackend.bot.extraction.ContentExtractor;
import mk.ukim.finki.aibotbackend.bot.extraction.LanguageDetector;
import mk.ukim.finki.aibotbackend.bot.llm.LlmClient;
import mk.ukim.finki.aibotbackend.config.BotProperties;
import mk.ukim.finki.aibotbackend.model.domain.ExtractionTarget;
import mk.ukim.finki.aibotbackend.model.enums.SocialNetwork;
import org.springframework.stereotype.Component;

/**
 * Placeholder so the application boots before the assignment is implemented.
 *
 * <p>TODO(student): Replace this bean with a bot for YOUR assigned social
 * network, e.g. {@code InstagramBot extends AbstractSocialNetworkBot}, and
 * implement {@link #network()}, {@link #login()} and
 * {@link #buildGoal(ExtractionTarget)}. Do not override
 * {@code execute(...)} — the loop is shared.</p>
 */

// Reddit bot: reads public listings on old.reddit.com, which does not
// require authentication for public subreddits/profiles.
@Component
@Slf4j
public class StubSocialNetworkBot extends AbstractSocialNetworkBot {
    private static final String BASE_URL = "https://old.reddit.com";

    public StubSocialNetworkBot(
            BrowserAgent browserAgent,
            LlmClient llmClient,
            ContentExtractor contentExtractor,
            LanguageDetector languageDetector,
            BotProperties botProperties
    ) {
        super(browserAgent, llmClient, contentExtractor, languageDetector, botProperties);
    }

    @Override
    public SocialNetwork network() {
        return SocialNetwork.REDDIT;
    }

    @Override
    public void login() {
        // Public listings on old.reddit.com are readable without auth
        browserAgent.start();
    }

    @Override
    protected String buildGoal(ExtractionTarget target) {
        String url = targetUrl(target);
        log.info("Reddit target {} '{}' -> {}", target.getType(), target.getValue(), url);

        // Deterministic first step: the loop must never start on about:blank.
        try {
            browserAgent.navigateTo(url);
        } catch (RuntimeException exception) {
            log.warn("Initial navigation to {} failed: {}", url, exception.getMessage());
        }

        return """
            The browser is already on %s (an old.reddit.com listing).
            Call EXTRACT on the current page, then follow the next-page link
            (CSS selector "span.next-button a") and EXTRACT again, up to 3 pages,
            then FINISH. Never report the goal as reached before calling EXTRACT at least once.
            Do not attempt to log in or post anything.
            """.formatted(url);
    }

    private String targetUrl(ExtractionTarget target) {
        String value = target.getValue().trim();
        return switch (target.getType()) {
            case PROFILE -> BASE_URL + "/user/" + stripPrefix(value, "u/") + "/submitted/?sort=new";
            case HASHTAG, KEYWORD -> BASE_URL + "/search?q="
                    + java.net.URLEncoder.encode(stripPrefix(value, "#"), java.nio.charset.StandardCharsets.UTF_8)
                    + "&sort=new";
            case FEED_URL -> normalizeFeedUrl(value);
        };
    }

    private String normalizeFeedUrl(String value) {
        // force the old.reddit host for www./new./bare reddit.com links
        String url = value.replaceFirst("^(?i)https?://(www\\.|new\\.)?reddit\\.com", BASE_URL);
        // a bare subreddit (https://old.reddit.com/r/mkd/) shows "hot"; prefer newest
        if (url.matches("(?i)^" + BASE_URL + "/r/[A-Za-z0-9_]+/?$")) {
            url = url.replaceAll("/+$", "") + "/new/";
        }
        return url;
    }

    private String stripPrefix(String value, String prefix) {
        return value.startsWith(prefix) ? value.substring(prefix.length()) : value;
    }
}