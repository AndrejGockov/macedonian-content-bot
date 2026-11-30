package mk.ukim.finki.aibotbackend.bot.extraction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import mk.ukim.finki.aibotbackend.bot.llm.LlmClient;
import mk.ukim.finki.aibotbackend.bot.llm.LlmProperties;
import org.springframework.stereotype.Component;

/**
 * LLM-backed Macedonian detector. It uses the same configured LlmClient and
 * provider/model as the Reddit agent. If the LLM is not configured or returns
 * an unusable response, the existing Cyrillic/Macedonian-letter heuristic is
 * used as a safe fallback.
 */
@Component
@Slf4j
public class StubLanguageDetector implements LanguageDetector {
    private static final int BATCH_SIZE = 10;
    private static final int MAX_CHARS_PER_POST = 2000;

    private static final String SYSTEM_PROMPT = """
        You are a careful language-identification system. For each supplied post,
        estimate the probability that its actual text is written in Macedonian
        (language code mk). Distinguish Macedonian from Serbian, Bulgarian,
        Russian and other languages. Do not infer the language from the subreddit,
        author, or location; classify only the text itself. Mixed-language and
        very short texts should receive an appropriately lower confidence.
        Return ONLY valid JSON in this exact shape:
        {"scores":[0.0,0.0]}
        Include exactly one numeric score in the range 0.0 to 1.0 per input post,
        in the same order. Do not include any explanation or markdown.
        """;

    private static final String MK_ONLY = "ѓќѕџљњ";
    private static final String NOT_MK = "ъыэёђћ";

    private final LlmClient llmClient;
    private final LlmProperties llmProperties;
    private final ObjectMapper objectMapper;

    public StubLanguageDetector(
            LlmClient llmClient,
            LlmProperties llmProperties,
            ObjectMapper objectMapper
    ) {
        this.llmClient = llmClient;
        this.llmProperties = llmProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    public double macedonianConfidence(String text) {
        return macedonianConfidence(List.of(text == null ? "" : text)).get(0);
    }

    @Override
    public List<Double> macedonianConfidence(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }

        List<Double> scores = new ArrayList<>(texts.size());
        boolean llmConfigured = llmProperties.apiKey() != null && !llmProperties.apiKey().isBlank();

        for (int start = 0; start < texts.size(); start += BATCH_SIZE) {
            int end = Math.min(start + BATCH_SIZE, texts.size());
            List<String> batch = texts.subList(start, end);
            List<Double> batchScores;

            if (!llmConfigured) {
                batchScores = heuristicScores(batch);
            } else {
                try {
                    batchScores = classifyWithLlm(batch);
                } catch (Exception exception) {
                    log.warn("Macedonian LLM classification failed; using the local heuristic for this batch: {}",
                            exception.getMessage());
                    batchScores = heuristicScores(batch);
                }
            }
            scores.addAll(batchScores);
        }
        return List.copyOf(scores);
    }

    private List<Double> classifyWithLlm(List<String> texts) throws Exception {
        List<String> safeTexts = texts.stream()
                .map(text -> text == null ? "" : text.substring(0, Math.min(MAX_CHARS_PER_POST, text.length())))
                .toList();
        String userPrompt = objectMapper.writeValueAsString(java.util.Map.of("posts", safeTexts));
        String raw = llmClient.complete(SYSTEM_PROMPT, userPrompt);
        JsonNode response = objectMapper.readTree(stripFences(raw));
        JsonNode values = response.isArray() ? response : response.path("scores");

        if (!values.isArray() || values.size() != texts.size()) {
            throw new IllegalArgumentException("LLM returned an invalid Macedonian confidence list.");
        }

        List<Double> result = new ArrayList<>(values.size());
        for (JsonNode value : values) {
            if (!value.isNumber()) {
                throw new IllegalArgumentException("LLM returned a non-numeric Macedonian confidence score.");
            }
            result.add(Math.max(0.0, Math.min(1.0, value.asDouble())));
        }
        return result;
    }

    private static List<Double> heuristicScores(List<String> texts) {
        return texts.stream().map(StubLanguageDetector::heuristicConfidence).toList();
    }

    private static double heuristicConfidence(String text) {
        if (text == null || text.isBlank()) {
            return 0.0;
        }

        String normalized = text.toLowerCase();
        int cyrillic = 0;
        int letters = 0;
        int mkSignals = 0;
        int negativeSignals = 0;

        for (int i = 0; i < normalized.length(); i++) {
            char character = normalized.charAt(i);
            if (Character.isLetter(character)) {
                letters++;
                if (Character.UnicodeScript.of(character) == Character.UnicodeScript.CYRILLIC) {
                    cyrillic++;
                }
                if (MK_ONLY.indexOf(character) >= 0) {
                    mkSignals++;
                }
                if (NOT_MK.indexOf(character) >= 0) {
                    negativeSignals++;
                }
            }
        }

        if (letters == 0) {
            return 0.0;
        }

        double cyrillicRatio = (double) cyrillic / letters;
        if (cyrillicRatio < 0.5) {
            return 0.0;
        }

        double confidence = cyrillicRatio * 0.6;
        confidence += Math.min(0.35, mkSignals * 0.07);
        confidence -= Math.min(0.5, negativeSignals * 0.15);
        return Math.max(0.0, Math.min(1.0, confidence));
    }

    private static String stripFences(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```[a-zA-Z]*\\s*", "");
            trimmed = trimmed.replaceFirst("```$", "");
        }
        return trimmed.trim();
    }
}
