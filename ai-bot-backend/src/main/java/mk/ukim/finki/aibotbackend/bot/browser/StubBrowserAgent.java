package mk.ukim.finki.aibotbackend.bot.browser;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.util.Base64;
import mk.ukim.finki.aibotbackend.config.BotProperties;
import mk.ukim.finki.aibotbackend.model.exception.BotExecutionException;
import org.springframework.stereotype.Component;

/**
 * Drives the system's installed Microsoft Edge via Playwright for Java
 * (Chromium-based, pre-installed on Windows, so no separate browser
 * download is required). Element "descriptions" are resolved as CSS
 * selectors first; if that doesn't match anything, falls back to a
 * best-effort visible-text match.
 */
@Component
public class StubBrowserAgent implements BrowserAgent {
    private final BotProperties botProperties;

    private Playwright playwright;
    private Browser browser;
    private Page page;

    public StubBrowserAgent(BotProperties botProperties) {
        this.botProperties = botProperties;
    }

    @Override
    public void start() {
        if (page != null) {
            return;
        }
        playwright = Playwright.create();
        // "msedge" drives the real, system-installed Microsoft Edge —
        // no Playwright browser download needed, and it's already present
        // on virtually every Windows machine.
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                .setChannel("msedge")
                .setHeadless(Boolean.TRUE.equals(botProperties.headless())));
        page = browser.newPage();
    }

    @Override
    public void navigateTo(String url) {
        requireStarted();
        page.navigate(url);
    }

    @Override
    public void click(String elementDescription) {
        requireStarted();
        resolve(elementDescription).first().click();
    }

    @Override
    public void type(String elementDescription, String text) {
        requireStarted();
        resolve(elementDescription).first().fill(text);
    }

    @Override
    public void scrollDown() {
        requireStarted();
        page.mouse().wheel(0, 1600);
    }

    @Override
    public byte[] takeScreenshot() {
        requireStarted();
        return page.screenshot();
    }

    @Override
    public PageSnapshot snapshot() {
        requireStarted();
        String screenshotBase64 = Base64.getEncoder().encodeToString(page.screenshot());
        return new PageSnapshot(page.url(), page.title(), page.content(), screenshotBase64);
    }

    @Override
    public void close() {
        if (browser != null) {
            browser.close();
            browser = null;
        }
        if (playwright != null) {
            playwright.close();
            playwright = null;
        }
        page = null;
    }

    /**
     * Tries the description as a CSS selector first (covers tag, class, id,
     * and attribute selectors like {@code input[name="user"]}); if it isn't
     * valid CSS or matches nothing, falls back to a visible-text match.
     */
    private Locator resolve(String elementDescription) {
        try {
            Locator locator = page.locator(elementDescription);
            if (locator.count() > 0) {
                return locator;
            }
        } catch (RuntimeException ignored) {
            // not a valid/usable CSS selector — fall through to text matching
        }
        return page.getByText(elementDescription);
    }

    private void requireStarted() {
        if (page == null) {
            throw new BotExecutionException("BrowserAgent.start() was not called before use.");
        }
    }
}