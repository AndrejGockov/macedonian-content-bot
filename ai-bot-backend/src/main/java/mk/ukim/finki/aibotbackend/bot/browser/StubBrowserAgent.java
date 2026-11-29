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
 * Placeholder so the application boots before the assignment is implemented.
 * TODO(student): Replace this bean with your Playwright/Selenium-backed implementation.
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
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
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

    private Locator resolve(String elementDescription) {
        boolean looksLikeSelector = elementDescription.startsWith(".")
                || elementDescription.startsWith("#")
                || elementDescription.startsWith("[")
                || elementDescription.matches("^[a-zA-Z]+(\\.[\\w-]+|#[\\w-]+)*$");
        try {
            if (looksLikeSelector) {
                Locator locator = page.locator(elementDescription);
                if (locator.count() > 0) {
                    return locator;
                }
            }
        } catch (RuntimeException ignored) {
            // fall through to text matching
        }
        return page.getByText(elementDescription);
    }

    private void requireStarted() {
        if (page == null) {
            throw new BotExecutionException("BrowserAgent.start() was not called before use.");
        }
    }
}