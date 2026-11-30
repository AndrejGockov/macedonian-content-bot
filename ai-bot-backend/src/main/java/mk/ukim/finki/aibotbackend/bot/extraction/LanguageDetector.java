package mk.ukim.finki.aibotbackend.bot.extraction;

import java.util.List;

/**
 * Detects whether text is written in Macedonian.
 * Implementations may override the batch method to classify several posts in
 * one LLM request; the default preserves compatibility with single-text detectors.
 */
public interface LanguageDetector {
    /**
     * @return confidence in the range [0.0, 1.0] that {@code text} is Macedonian
     */
    double macedonianConfidence(String text);

    /**
     * Classifies multiple texts in input order. Existing detectors need only
     * implement the single-text method.
     */
    default List<Double> macedonianConfidence(List<String> texts) {
        return texts.stream().map(this::macedonianConfidence).toList();
    }
}
