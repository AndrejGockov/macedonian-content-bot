package mk.ukim.finki.aibotbackend.bot.core;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Optional Reddit account credentials, bound from the {@code reddit.*}
 * properties. When left blank, {@code RedditBot.login()} proceeds
 * anonymously, which is sufficient for most public subreddits; some
 * listings (quarantined subreddits, rate-limited anonymous sessions, age
 * gates) require a logged-in session instead.
 */
@ConfigurationProperties(prefix = "reddit")
public record RedditCredentialsProperties(
        String username,
        String password
) {
}