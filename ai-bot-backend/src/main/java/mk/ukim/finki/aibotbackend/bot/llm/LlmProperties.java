package mk.ukim.finki.aibotbackend.bot.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param baseUrl the API base URL, e.g. {@code https://api.openai.com/v1}
 * @param apiKey  the provider API key
 * @param model   the model name to request, e.g. {@code gpt-4o-mini}
 */
@ConfigurationProperties(prefix = "llm")
public record LlmProperties(
        String baseUrl,
        String apiKey,
        String model
) {
}