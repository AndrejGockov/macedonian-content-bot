package mk.ukim.finki.aibotbackend.bot.browser;

import com.microsoft.playwright.Browser;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StubBrowserAgent implements BrowserAgent, CookieAwareBrowserAgent {
    private static final Path PROFILE_DIR = Path.of(".browser-profile");

    private final BotProperties botProperties;
    private final String cdpUrl;

    private Playwright playwright;
    private BrowserContext context;
    private Page page;
    private boolean attached; // true when connected to the user's own Chrome

    public StubBrowserAgent(BotProperties botProperties, @Value("${bot.cdp-url:}") String cdpUrl) {
        this.botProperties = botProperties;
        this.cdpUrl = cdpUrl;
    }

    @Override
    public void start() {
        if (context != null) {
            return;
        }
        playwright = Playwright.create();

        if (cdpUrl != null && !cdpUrl.isBlank()) {
            try {
                Browser browser = playwright.chromium().connectOverCDP(cdpUrl);
                context = browser.contexts().isEmpty() ? browser.newContext() : browser.contexts().get(0);
                page = context.newPage();
                attached = true;
                return;
            } catch (PlaywrightException e) {
                playwright.close();
                playwright = null;
                throw new BotExecutionException("Could not connect to Chrome at " + cdpUrl
                        + ". Start Chrome with --remote-debugging-port=9222 first.", e);
            }
        }

        try {
            context = launch("chrome");          // real installed Chrome
        } catch (PlaywrightException e) {
            context = launch(null);              // fall back to bundled Chromium
        }
        page = context.pages().isEmpty() ? context.newPage() : context.pages().get(0);
    }

    private BrowserContext launch(String channel) {
        BrowserType.LaunchPersistentContextOptions options = new BrowserType.LaunchPersistentContextOptions()
                .setHeadless(Boolean.TRUE.equals(botProperties.headless()))
                .setLocale("en-US")
                .setTimezoneId("Europe/Skopje")
                .setViewportSize(1366, 900)
                // no custom user agent / fake navigator props: mismatches are what get flagged
                .setIgnoreDefaultArgs(List.of("--enable-automation"))
                .setArgs(List.of("--disable-blink-features=AutomationControlled"));
        if (channel != null) {
            options.setChannel(channel);
        }
        return playwright.chromium().launchPersistentContext(PROFILE_DIR, options);
    }

    @Override
    public void navigateTo(String url) {
        Page p = activePage();
        p.navigate(url);
        p.waitForTimeout(1200);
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
            if (attached) {
                if (page != null && !page.isClosed()) {
                    page.close();            // only close our own tab, leave the user's Chrome open
                }
            } else if (context != null) {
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
        attached = false;
    }

    private Locator resolve(String elementDescription) {
        Page p = activePage();
        try {
            Locator locator = p.locator(elementDescription);
            if (locator.count() > 0) {
                return locator;
            }
        } catch (RuntimeException ignored) {
            // not a valid CSS selector - fall through to text matching
        }
        return p.getByText(elementDescription);
    }

    private Page activePage() {
        if (context == null) {
            throw new BotExecutionException("BrowserAgent.start() was not called before use.");
        }
        try {
            if (page == null || page.isClosed()) {
                page = context.newPage();
            }
            return page;
        } catch (PlaywrightException e) {
            throw new BotExecutionException(
                    "The browser window was closed. Do not close it while the bot is running.", e);
        }
    }
}