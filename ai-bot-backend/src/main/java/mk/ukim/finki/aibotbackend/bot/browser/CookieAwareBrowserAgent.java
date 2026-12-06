package mk.ukim.finki.aibotbackend.bot.browser;

/**
 * Optional extension of {@link BrowserAgent} for implementations that can
 * inspect cookies. Added as a separate interface so the shared BrowserAgent
 * abstraction stays untouched.
 */
public interface CookieAwareBrowserAgent {
    /**
     * @return true if the browser holds a cookie with this name that applies to {@code url}
     */
    boolean hasCookie(String url, String cookieName);
}
