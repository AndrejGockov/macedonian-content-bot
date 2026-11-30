package mk.ukim.finki.aibotbackend.bot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import mk.ukim.finki.aibotbackend.bot.browser.BrowserAgent;
import mk.ukim.finki.aibotbackend.bot.browser.PageSnapshot;
import mk.ukim.finki.aibotbackend.bot.extraction.ContentExtractor;
import mk.ukim.finki.aibotbackend.bot.extraction.LanguageDetector;
import mk.ukim.finki.aibotbackend.bot.llm.BotAction;
import mk.ukim.finki.aibotbackend.bot.llm.BotDecision;
import mk.ukim.finki.aibotbackend.bot.llm.LlmClient;
import mk.ukim.finki.aibotbackend.config.BotProperties;
import mk.ukim.finki.aibotbackend.model.domain.ExtractionTarget;
import mk.ukim.finki.aibotbackend.model.dto.CreateExtractedPostDto;
import mk.ukim.finki.aibotbackend.model.enums.BotActionType;

/**
 * Shared perceive-decide-act loop for all social-network bots.
 * Network-specific behavior is provided through small protected hooks.
 */
public abstract class AbstractSocialNetworkBot implements SocialNetworkBot {
    protected final BrowserAgent browserAgent;
    protected final LlmClient llmClient;
    protected final ContentExtractor contentExtractor;
    protected final LanguageDetector languageDetector;
    protected final BotProperties botProperties;

    protected AbstractSocialNetworkBot(
            BrowserAgent browserAgent,
            LlmClient llmClient,
            ContentExtractor contentExtractor,
            LanguageDetector languageDetector,
            BotProperties botProperties
    ) {
        this.browserAgent = browserAgent;
        this.llmClient = llmClient;
        this.contentExtractor = contentExtractor;
        this.languageDetector = languageDetector;
        this.botProperties = botProperties;
    }

    /** Builds the natural-language goal sent to the configured LLM. */
    protected abstract String buildGoal(ExtractionTarget target);

    /**
     * Allows a network bot to navigate to the requested target before the
     * agentic loop starts. The default keeps the previous behavior.
     */
    protected void prepareTarget(ExtractionTarget target) {
        // Default: the LLM may navigate to its target.
    }

    /**
     * Whether a LOGIN action issued by the LLM is allowed for this network.
     * Public Reddit scraping overrides this and returns false.
     */
    protected boolean allowsLoginAction() {
        return true;
    }

    @Override
    public final List<CreateExtractedPostDto> execute(
            ExtractionTarget target,
            BotStepListener stepListener
    ) {
        String goal = buildGoal(target);
        prepareTarget(target);

        List<CreateExtractedPostDto> collected = new ArrayList<>();
        List<BotAction> history = new ArrayList<>();

        for (int step = 0; step < botProperties.maxStepsPerTarget(); step++) {
            PageSnapshot snapshot = browserAgent.snapshot();
            BotDecision decision = llmClient.decideNextAction(snapshot, goal, history);

            if (decision.goalReached()) {
                break;
            }

            BotAction action = decision.action();
            boolean successful = true;
            try {
                perform(action, snapshot, collected);
            } catch (RuntimeException exception) {
                successful = false;
            }

            history.add(action);
            stepListener.onStep(action, successful);

            if (action.type() == BotActionType.FINISH) {
                break;
            }
        }

        return collected;
    }

    private void perform(
            BotAction action,
            PageSnapshot snapshot,
            List<CreateExtractedPostDto> collected
    ) {
        switch (action.type()) {
            case NAVIGATE -> browserAgent.navigateTo(action.target());
            case CLICK -> browserAgent.click(action.target());
            case TYPE -> browserAgent.type(action.target(), action.value());
            case SCROLL -> browserAgent.scrollDown();
            case WAIT -> waitBriefly();
            case LOGIN -> {
                if (allowsLoginAction()) {
                    login();
                } else {
                    throw new IllegalStateException("Login actions are disabled for this social network.");
                }
            }
            case EXTRACT -> collected.addAll(extractFrom(snapshot));
            case FINISH -> {
                // Nothing to do.
            }
        }
    }

    private List<CreateExtractedPostDto> extractFrom(PageSnapshot snapshot) {
        List<CreateExtractedPostDto> posts = contentExtractor.extract(snapshot);
        List<String> contents = posts.stream()
                .map(post -> post.content() == null ? "" : post.content())
                .toList();
        List<Double> confidences = languageDetector.macedonianConfidence(contents);

        if (confidences.size() != posts.size()) {
            throw new IllegalStateException(
                    "LanguageDetector returned a different number of scores than input posts."
            );
        }

        return IntStream.range(0, posts.size())
                .mapToObj(index -> posts.get(index).withMacedonianConfidence(confidences.get(index)))
                .toList();
    }

    private void waitBriefly() {
        try {
            Thread.sleep(1000);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void shutdown() {
        browserAgent.close();
    }
}
