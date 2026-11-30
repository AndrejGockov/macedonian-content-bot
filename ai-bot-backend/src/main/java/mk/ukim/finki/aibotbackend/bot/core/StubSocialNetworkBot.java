package mk.ukim.finki.aibotbackend.bot.core;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import lombok.extern.slf4j.Slf4j;
import mk.ukim.finki.aibotbackend.bot.browser.BrowserAgent;
import mk.ukim.finki.aibotbackend.bot.extraction.ContentExtractor;
import mk.ukim.finki.aibotbackend.bot.extraction.LanguageDetector;
import mk.ukim.finki.aibotbackend.bot.llm.LlmClient;
import mk.ukim.finki.aibotbackend.config.BotProperties;
import mk.ukim.finki.aibotbackend.model.domain.ExtractionTarget;
import mk.ukim.finki.aibotbackend.model.enums.SocialNetwork;
import mk.ukim.finki.aibotbackend.model.exception.BotExecutionException;
import org.springframework.stereotype.Component;

/**
 * Reddit bot for public subreddit listings. It deliberately runs anonymously:
 * the requested subreddit is opened directly and no Reddit login page is used.
 */
@Component
@Slf4j
public class StubSocialNetworkBot extends AbstractSocialNetworkBot {
    private static final String BASE_URL = "https://old.reddit.com";
    private static final String[] ALLOWED_HOSTS = {
            "old.reddit.com", "www.reddit.com", "reddit.com", "m.reddit.com"
    };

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

    /** Starts the browser only. Public subreddit scraping does not log in. */
    @Override
    public void login() {
        browserAgent.start();
        log.info("Reddit browser started in anonymous mode; no login request will be made.");
    }

    @Override
    protected boolean allowsLoginAction() {
        return false;
    }

    /** Open the target before the LLM takes its first page snapshot. */
    @Override
    protected void prepareTarget(ExtractionTarget target) {
        // Do not rely exclusively on BotOrchestratorImpl calling login() first.
        // execute() can also be invoked directly, so make the browser lifecycle
        // safe at the point where the target is prepared. StubBrowserAgent.start()
        // is idempotent and will not create a second browser when already started.
        browserAgent.start();

        String url = targetUrl(target);
        log.info("Opening public Reddit target directly: {}", url);
        browserAgent.navigateTo(url);
    }

    @Override
    protected String buildGoal(ExtractionTarget target) {
        String url = targetUrl(target);
        return """
                The browser is already on this public Reddit target: %s
                Extract the post titles and self-text from the listing. Do not log in,
                request credentials, or navigate to a login page. Use EXTRACT when
                posts are visible. To collect more posts, use the listing's next-page
                link or scroll. Finish after the requested pages have been processed.
                """.formatted(url);
    }

    private String targetUrl(ExtractionTarget target) {
        return switch (target.getType()) {
            case PROFILE -> BASE_URL + "/user/"
                    + encodePathSegment(stripPrefix(target.getValue(), "u/"))
                    + "/submitted/new/";
            case HASHTAG, KEYWORD -> BASE_URL + "/search?q="
                    + encodeQuery(target.getValue()) + "&sort=new";
            case FEED_URL -> normalizeSubredditUrl(target.getValue());
        };
    }

    /**
     * Accepts "mkd", "r/mkd", "/r/mkd/" or a public Reddit subreddit URL.
     * The browser is always directed to old.reddit.com, whose listing HTML is
     * supported by the existing Jsoup ContentExtractor.
     */
    private String normalizeSubredditUrl(String value) {
        if (value == null || value.isBlank()) {
            throw new BotExecutionException(
                    "A subreddit is required, for example https://old.reddit.com/r/mkd/."
            );
        }

        String candidate = value.trim();
        if (!candidate.contains("://")) {
            if (candidate.startsWith("/")) {
                candidate = BASE_URL + candidate;
            } else if (candidate.regionMatches(true, 0, "r/", 0, 2)) {
                candidate = BASE_URL + "/" + candidate;
            } else {
                candidate = BASE_URL + "/r/" + candidate;
            }
        }

        final URI uri;
        try {
            uri = URI.create(candidate);
        } catch (IllegalArgumentException exception) {
            throw new BotExecutionException("Invalid Reddit subreddit URL: " + value, exception);
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null
                || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                || host == null
                || !isAllowedHost(host)
                || uri.getUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 80 && uri.getPort() != 443)) {
            throw new BotExecutionException("Only public Reddit subreddit URLs are supported: " + value);
        }

        String path = uri.normalize().getRawPath();
        if (path == null
                || !path.matches("(?i)^/r/[a-z0-9_]+(?:/(?:new|hot|rising|top|controversial))?/?$")) {
            throw new BotExecutionException(
                    "Enter a subreddit URL such as https://old.reddit.com/r/mkd/."
            );
        }

        // Default to newest submissions when only /r/<subreddit>/ is supplied.
        if (path.matches("(?i)^/r/[a-z0-9_]+/?$")) {
            path = path.replaceAll("/$", "") + "/new/";
        }

        String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
        return BASE_URL + path + query;
    }

    private static boolean isAllowedHost(String host) {
        for (String allowedHost : ALLOWED_HOSTS) {
            if (allowedHost.equalsIgnoreCase(host)) {
                return true;
            }
        }
        return false;
    }

    private static String encodeQuery(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String encodePathSegment(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8)
                .replace("+", "%20");
    }

    private static String stripPrefix(String value, String prefix) {
        if (value == null) {
            return "";
        }
        return value.startsWith(prefix) ? value.substring(prefix.length()) : value;
    }
}