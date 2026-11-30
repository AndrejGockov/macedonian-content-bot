package mk.ukim.finki.aibotbackend.bot.browser;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.util.Base64;
import mk.ukim.finki.aibotbackend.config.BotProperties;
import mk.ukim.finki.aibotbackend.model.exception.BotExecutionException;
import org.springframework.stereotype.Component;

@Component
public class StubBrowserAgent implements BrowserAgent {
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private final BotProperties botProperties;

    private Playwright playwright;
    private Browser browser;
    private BrowserContext context;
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
        context = browser.newContext(new Browser.NewContextOptions()
                .setUserAgent(USER_AGENT)
                .setLocale("en-US")
                .setViewportSize(1366, 900));
        page = context.newPage();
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
        if (context != null) {
            context.close();
            context = null;
        }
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