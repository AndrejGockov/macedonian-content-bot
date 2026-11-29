package mk.ukim.finki.aibotbackend.bot.extraction;

import org.springframework.stereotype.Component;

/**
 * Placeholder so the application boots before the assignment is implemented.
 * TODO(student): Replace this bean with a real language detector.
 */

//Heuristic Macedonian detector based on Cyrillic ratio plus letters that distinguish Macedonian from neighbouring languages:
// - ѓ, ќ, ѕ, џ, љ, њ are Macedonian-specific
// - ъ, ы, э, ё signal Bulgarian/Russian
// - ђ, ћ signal Serbian
@Component
public class StubLanguageDetector implements LanguageDetector {
    private static final String MK_ONLY = "ѓќѕџљњ";
    private static final String NOT_MK = "ъыэёђћ";

    @Override
    public double macedonianConfidence(String text) {
        if (text == null || text.isBlank()) {
            return 0.0;
        }

        String normalized = text.toLowerCase();
        int cyrillic = 0;
        int letters = 0;
        int mkSignals = 0;
        int negativeSignals = 0;

        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (Character.isLetter(c)) {
                letters++;
                if (Character.UnicodeScript.of(c) == Character.UnicodeScript.CYRILLIC) {
                    cyrillic++;
                }
                if (MK_ONLY.indexOf(c) >= 0) {
                    mkSignals++;
                }
                if (NOT_MK.indexOf(c) >= 0) {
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
}