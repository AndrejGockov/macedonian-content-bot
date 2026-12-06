package mk.ukim.finki.aibotbackend.bot.browser;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import mk.ukim.finki.aibotbackend.config.BotProperties;
import mk.ukim.finki.aibotbackend.model.exception.BotExecutionException;
import org.springframework.stereotype.Component;

/**
 * Playwright-backed BrowserAgent.
 *
 * Uses a persistent browser profile (.browser-profile/) so a manual Reddit
 * login survives between runs, and recovers when the active tab is closed or
 * replaced (e.g. by a login popup).
 */
@Component
public class StubBrowserAgent implements BrowserAgent, CookieAwareBrowserAgent {
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
    private static final Path PROFILE_DIR = Path.of(".browser-profile");

    private final BotProperties botProperties;

    private Playwright playwright;
    private BrowserContext context;
    private Page page;

    public StubBrowserAgent(BotProperties botProperties) {
        this.botProperties = botProperties;
    }

    @Override
    public void start() {
        if (context != null) {
            return;
        }
        playwright = Playwright.create();
        context = playwright.chromium().launchPersistentContext(
                PROFILE_DIR,
                new BrowserType.LaunchPersistentContextOptions()
                        .setHeadless(Boolean.TRUE.equals(botProperties.headless()))
                        .setUserAgent(USER_AGENT)
                        .setLocale("en-US")
                        .setViewportSize(1366, 900));
        page = context.pages().isEmpty() ? context.newPage() : context.pages().get(0);
    }

    @Override
    public void navigateTo(String url) {
        activePage().navigate(url);
    }

    @Override
    public void click(String elementDescription) {
        resolve(elementDescription).first().click();
    }

    @Override
    public void type(String elementDescription, String text) {
        resolve(elementDescription).first().fill(text);
    }

    @Override
    public void scrollDown() {
        activePage().mouse().wheel(0, 1600);
    }

    @Override
    public byte[] takeScreenshot() {
        return activePage().screenshot();
    }

    @Override
    public PageSnapshot snapshot() {
        Page p = activePage();
        String screenshotBase64 = Base64.getEncoder().encodeToString(p.screenshot());
        return new PageSnapshot(p.url(), p.title(), p.content(), screenshotBase64);
    }

    @Override
    public boolean hasCookie(String url, String cookieName) {
        if (context == null) {
            return false;
        }
        try {
            return context.cookies(url).stream().anyMatch(c -> cookieName.equals(c.name));
        } catch (PlaywrightException e) {
            throw new BotExecutionException(
                    "The browser window was closed. Do not close it while the bot is running.", e);
        }
    }

    @Override
    public void close() {
        try {
            if (context != null) {
                context.close();
            }
        } catch (PlaywrightException ignored) {
            // already closed
        }
        context = null;
        try {
            if (playwright != null) {
                playwright.close();
            }
        } catch (PlaywrightException ignored) {
            // already closed
        }
        playwright = null;
        page = null;
    }

    private Locator resolve(String elementDescription) {
        Page p = activePage();
        try {
            Locator locator = p.locator(elementDescription);
            if (locator.count() > 0) {
                return locator;
            }
        } catch (RuntimeException ignored) {
            // not a valid/usable CSS selector - fall through to text matching
        }
        return p.getByText(elementDescription);
    }

    /**
     * Returns a usable page. If the current tab was closed, switches to the
     * most recently opened live tab, or opens a new one. Fails with a clear
     * message when the whole browser window was closed.
     */
    private Page activePage() {
        if (context == null) {
            throw new BotExecutionException("BrowserAgent.start() was not called before use.");
        }
        try {
            if (page == null || page.isClosed()) {
                List<Page> open = context.pages().stream()
                        .filter(p -> !p.isClosed())
                        .toList();
                page = open.isEmpty() ? context.newPage() : open.get(open.size() - 1);
            }
            return page;
        } catch (PlaywrightException e) {
            throw new BotExecutionException(
                    "The browser window was closed. Do not close it while the bot is running.", e);
        }
    }
}
