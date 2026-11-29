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

    private final RedditCredentialsProperties redditCredentialsProperties;

    public StubSocialNetworkBot(
            BrowserAgent browserAgent,
            LlmClient llmClient,
            ContentExtractor contentExtractor,
            LanguageDetector languageDetector,
            BotProperties botProperties,
            RedditCredentialsProperties redditCredentialsProperties
    ) {
        super(browserAgent, llmClient, contentExtractor, languageDetector, botProperties);
        this.redditCredentialsProperties = redditCredentialsProperties;
    }

    @Override
    public SocialNetwork network() {
        return SocialNetwork.REDDIT;
    }

    @Override
    public void login() {
        browserAgent.start();

        String username = redditCredentialsProperties.username();
        String password = redditCredentialsProperties.password();
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            log.info("No reddit.username/reddit.password configured — continuing anonymously.");
            return;
        }

        try {
            browserAgent.navigateTo(BASE_URL + "/login");
            browserAgent.type("input[name=\"user\"]", username);
            browserAgent.type("input[name=\"passwd\"]", password);
            browserAgent.click("#login_login-main button[type=\"submit\"]");
        } catch (RuntimeException exception) {
            // Don't fail the whole session over a login hiccup (CAPTCHA,
            // selector drift, 2FA prompt) — fall back to an anonymous session.
            log.warn("Reddit login failed, continuing anonymously: {}", exception.getMessage());
        }
    }

    @Override
    protected String buildGoal(ExtractionTarget target) {
        String url = targetUrl(target);
        return """
            Open %s and extract the most recent public Reddit posts shown on the page.
            Use EXTRACT once the listing has loaded, then SCROLL and EXTRACT again a few
            times to collect more posts, then FINISH. Do not attempt to log in or post
            anything.
            """.formatted(url);
    }

    private String targetUrl(ExtractionTarget target) {
        return switch (target.getType()) {
            case PROFILE -> BASE_URL + "/user/" + stripPrefix(target.getValue(), "u/");
            case HASHTAG, KEYWORD -> BASE_URL + "/search?q=" + target.getValue() + "&sort=new";
            case FEED_URL -> target.getValue();
        };
    }

    private String stripPrefix(String value, String prefix) {
        return value.startsWith(prefix) ? value.substring(prefix.length()) : value;
    }
}