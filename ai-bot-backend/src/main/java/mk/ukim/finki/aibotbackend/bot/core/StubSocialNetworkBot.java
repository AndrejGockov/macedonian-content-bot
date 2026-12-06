package mk.ukim.finki.aibotbackend.bot.core;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import lombok.extern.slf4j.Slf4j;
import mk.ukim.finki.aibotbackend.bot.browser.BrowserAgent;
import mk.ukim.finki.aibotbackend.bot.browser.CookieAwareBrowserAgent;
import mk.ukim.finki.aibotbackend.bot.extraction.ContentExtractor;
import mk.ukim.finki.aibotbackend.bot.extraction.LanguageDetector;
import mk.ukim.finki.aibotbackend.bot.llm.LlmClient;
import mk.ukim.finki.aibotbackend.config.BotProperties;
import mk.ukim.finki.aibotbackend.model.domain.ExtractionTarget;
import mk.ukim.finki.aibotbackend.model.enums.SocialNetwork;
import mk.ukim.finki.aibotbackend.model.exception.BotExecutionException;
import org.springframework.stereotype.Component;

/**
 * Reddit bot for subreddit listings on old.reddit.com.
 *
 * Reddit requires a logged-in session, and automated logins are often blocked
 * by captchas/2FA, so login() opens the login page and waits for a MANUAL
 * login in the browser window. The browser uses a persistent profile, so this
 * is normally needed only once.
 */
@Component
@Slf4j
public class StubSocialNetworkBot extends AbstractSocialNetworkBot {
    private static final String BASE_URL = "https://old.reddit.com";
    private static final String LOGIN_URL = "https://www.reddit.com/login/";
    private static final String SESSION_COOKIE = "reddit_session";
    private static final long LOGIN_TIMEOUT_MS = 5 * 60 * 1000;
    private static final long POLL_INTERVAL_MS = 2000;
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

    @Override
    public void login() {
        browserAgent.start();

        if (!(browserAgent instanceof CookieAwareBrowserAgent cookies)) {
            throw new BotExecutionException("The BrowserAgent must support cookie inspection for Reddit login.");
        }

        if (cookies.hasCookie(BASE_URL, SESSION_COOKIE)) {
            log.info("Existing Reddit session found in the browser profile.");
            return;
        }

        log.warn("Not logged in. Log in to Reddit in the opened browser window "
                + "(you have {} seconds). Do NOT close the window.", LOGIN_TIMEOUT_MS / 1000);
        browserAgent.navigateTo(LOGIN_URL);

        // Do not touch the page while the user logs in; just watch for the session cookie.
        long deadline = System.currentTimeMillis() + LOGIN_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            sleep(POLL_INTERVAL_MS);
            if (cookies.hasCookie(BASE_URL, SESSION_COOKIE)) {
                log.info("Reddit login detected.");
                sleep(2000); // let the login redirect finish
                return;
            }
        }
        throw new BotExecutionException("Timed out waiting for a manual Reddit login.");
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    protected boolean allowsLoginAction() {
        // Login happens explicitly in login(), before the agentic loop starts.
        return false;
    }

    /** Open the target after login, before the LLM takes its first page snapshot. */
    @Override
    protected void prepareTarget(ExtractionTarget target) {
        browserAgent.start();

        String url = targetUrl(target);
        log.info("Opening Reddit target: {}", url);
        browserAgent.navigateTo(url);

        String landed = browserAgent.snapshot().url();
        if (landed == null || !landed.contains("old.reddit.com") || landed.contains("/login")) {
            throw new BotExecutionException("Expected " + url + " but the browser is at " + landed
                    + ". The Reddit session may be invalid: delete .browser-profile/ and log in again.");
        }
    }

    @Override
    protected String buildGoal(ExtractionTarget target) {
        String url = targetUrl(target);
        return """
                The browser is already on this Reddit target: %s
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