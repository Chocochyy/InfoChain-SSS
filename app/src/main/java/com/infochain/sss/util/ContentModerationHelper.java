package com.infochain.sss.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, unit-testable content safety analyzer for detecting violent, threatening,
 * self-harm, or abusive post content in English and Indonesian while avoiding false
 * positives on legitimate local safety alerts (e.g. traffic accidents, floods, road closures).
 */
public final class ContentModerationHelper {

    public enum RiskLevel {
        NONE,
        MEDIUM,
        HIGH
    }

    public static final class AnalysisResult {
        public final RiskLevel riskLevel;
        public final String suggestedReason;
        public final List<String> matchedTerms;
        public final String summary;

        public AnalysisResult(RiskLevel riskLevel, String suggestedReason, List<String> matchedTerms, String summary) {
            this.riskLevel = riskLevel;
            this.suggestedReason = suggestedReason;
            this.matchedTerms = Collections.unmodifiableList(matchedTerms);
            this.summary = summary;
        }

        public boolean isFlagged() {
            return riskLevel != RiskLevel.NONE;
        }

        public boolean isHighRisk() {
            return riskLevel == RiskLevel.HIGH;
        }
    }

    private static final List<Pattern> HIGH_VIOLENCE_PATTERNS = Arrays.asList(
            wordPattern("kill"),
            wordPattern("murder"),
            wordPattern("stab"),
            wordPattern("stabbing"),
            wordPattern("shoot"),
            wordPattern("shooting"),
            wordPattern("massacre"),
            wordPattern("slaughter"),
            wordPattern("bomb"),
            wordPattern("bombing"),
            wordPattern("terrorist"),
            wordPattern("behead"),
            wordPattern("rape"),
            wordPattern("suicide"),
            wordPattern("self[- ]?harm"),
            wordPattern("kill yourself"),
            wordPattern("bunuh"),
            wordPattern("membunuh"),
            wordPattern("dibunuh"),
            wordPattern("bunuh diri"),
            wordPattern("bacok"),
            wordPattern("membacok"),
            wordPattern("tusuk"),
            wordPattern("menusuk"),
            wordPattern("tembak"),
            wordPattern("menembak"),
            wordPattern("bom"),
            wordPattern("ledakkan"),
            wordPattern("perkosa"),
            wordPattern("memperkosa"),
            wordPattern("aniaya"),
            wordPattern("menganiaya"),
            wordPattern("bantai"),
            wordPattern("membantai"),
            wordPattern("gorok"),
            wordPattern("mutilasi")
    );

    private static final List<Pattern> MEDIUM_ABUSE_PATTERNS = Arrays.asList(
            wordPattern("assault"),
            wordPattern("beat up"),
            wordPattern("punch"),
            wordPattern("weapon"),
            wordPattern("gun"),
            wordPattern("knife"),
            wordPattern("bloody"),
            wordPattern("gore"),
            wordPattern("threat"),
            wordPattern("threaten"),
            wordPattern("hate speech"),
            wordPattern("harass"),
            wordPattern("harassment"),
            wordPattern("brawl"),
            wordPattern("riot"),
            wordPattern("tawuran"),
            wordPattern("keroyok"),
            wordPattern("mengeroyok"),
            wordPattern("hajar"),
            wordPattern("menghajar"),
            wordPattern("pukul"),
            wordPattern("memukul"),
            wordPattern("ancam"),
            wordPattern("mengancam"),
            wordPattern("ancaman"),
            wordPattern("senjata tajam"),
            wordPattern("sajam"),
            wordPattern("celurit"),
            wordPattern("parang"),
            wordPattern("kekerasan"),
            wordPattern("brutal")
    );

    private ContentModerationHelper() {}

    private static Pattern wordPattern(String raw) {
        return Pattern.compile("\\b" + raw + "\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    public static AnalysisResult analyze(String title, String description) {
        String combined = ((title != null ? title : "") + " " + (description != null ? description : ""))
                .trim()
                .toLowerCase(Locale.ROOT);
        if (combined.isEmpty()) {
            return new AnalysisResult(RiskLevel.NONE, "", Collections.emptyList(), "");
        }

        Set<String> highMatches = new LinkedHashSet<>();
        for (Pattern p : HIGH_VIOLENCE_PATTERNS) {
            Matcher m = p.matcher(combined);
            if (m.find()) {
                highMatches.add(m.group().trim());
            }
        }

        Set<String> mediumMatches = new LinkedHashSet<>();
        for (Pattern p : MEDIUM_ABUSE_PATTERNS) {
            Matcher m = p.matcher(combined);
            if (m.find()) {
                mediumMatches.add(m.group().trim());
            }
        }

        if (!highMatches.isEmpty()) {
            List<String> all = new ArrayList<>(highMatches);
            all.addAll(mediumMatches);
            return new AnalysisResult(
                    RiskLevel.HIGH,
                    Constants.REASON_VIOLENCE,
                    all,
                    "High-risk violent/harmful terms detected: " + joinTop(all, 4)
            );
        }

        if (!mediumMatches.isEmpty()) {
            List<String> all = new ArrayList<>(mediumMatches);
            return new AnalysisResult(
                    RiskLevel.MEDIUM,
                    Constants.REASON_VIOLENCE,
                    all,
                    "Potential violent or abusive terms detected: " + joinTop(all, 4)
            );
        }

        return new AnalysisResult(RiskLevel.NONE, "", Collections.emptyList(), "");
    }

    private static String joinTop(List<String> terms, int max) {
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(terms.size(), max);
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(", ");
            sb.append(terms.get(i));
        }
        return sb.toString();
    }
}
