package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.AiRegexRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response.AiRegexResponse;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.resolver.ModelResolver;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.GfrAiSupport.buildPrompt;
import static co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.GfrAiSupport.call;
import static co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.GfrAiSupport.describeFailure;

/**
 * Writes an RRN extraction regex from sample column values and their expected output.
 *
 * <p>The model proposes up to three patterns per call and is given a code-computed description of
 * where the expected value sits in each sample (token, offset, surrounding characters). Every
 * proposal is compiled and run against all samples; only a pattern that matches every sample is
 * returned. When nothing passes, the call reports failure and offers the local builder instead of
 * changing the answer — the local builder is a separate, user-triggered step that derives a
 * candidate family from the samples themselves (keyword anchor, delimiter anchor, token position,
 * embedded token, numeric tail, last run, standalone token) and applies the same verification.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GfrAiRegexService {

    private static final int MAX_SAMPLES = 5;
    private static final int MAX_VALUE_CHARS = 300;
    private static final int MAX_EXPECTED_CHARS = 120;
    private static final int NUM_PREDICT = 500;
    private static final int MAX_ATTEMPTS = 2;
    private static final int MAX_MODEL_REGEXES = 3;
    private static final long TIMEOUT_SECONDS = 120;
    private static final int DELIMITER_CHARS = 8;
    private static final int MAX_TOKENS_FROM_END = 3;

    private static final Set<String> KEYWORD_ANCHORS = Set.of(
            "rrn", "ref", "reference", "refno", "txref", "trxref", "retrieval",
            "stan", "auth", "cheque", "check", "slip", "receipt", "invoice",
            "order", "payment", "transaction", "mpesa", "paybill", "till", "account", "acct");

    private static final String SYSTEM_PROMPT = """
            You write Java regular expressions that extract a reference number (RRN) from the value of one file column.

            Reply format:
            - At most 3 candidates, one per line, most general first. No quotes, no code fences, no explanation.
            - Candidates must use different anchors. Do not return the same pattern with small edits such as a trailing \\b.

            Hard rules — a candidate that breaks one is rejected before it is tested:
            - No text copied from a sample value may appear in the pattern. Every digit run must be written as a shape: \\d, \\d{n}, \\d{n,m}, or 0*.
            - This applies inside lookbehinds too. Never put an account number, card number, or any sample digits in (?<=...). Match a number that precedes the RRN as \\d+ followed by its separator.
            - This applies after the RRN as well. Never append words, spaces, or punctuation that follow the RRN in the sample; the pattern ends at the capturing group.
            - A shortened copy still counts: writing 123456789 when the sample shows 000123456789 is a copy and is rejected. The expected RRN itself must never appear in the pattern.
            - A pattern may contain only these pieces: digit shapes (\\d, \\d{n}, \\d{n,m}), 0*, a generic reference label (RRN, REF, STAN, AUTH) with (?i) and \\b, the start anchor ^, the class [^A-Za-z0-9], one exact separator inside \\Q...\\E, the boundaries (?<![A-Za-z0-9]) and (?![A-Za-z0-9]), and exactly one capturing group. Anything else is copied sample text and is rejected.

            Templates — pick the one the facts describe, then change only the separator and the width:
            A. A number precedes the RRN: (?<![A-Za-z0-9])\\d+\\Q<separator>\\E0*(\\d{<width>})(?![A-Za-z0-9])
            B. A generic label precedes the RRN: (?i)\\b<LABEL>\\b[^A-Za-z0-9]{0,6}0*(\\d{<width>})(?![A-Za-z0-9])
            C. Nothing precedes the RRN: ^0*(\\d{<width>})(?![A-Za-z0-9])
            Replace <separator> with the exact characters between the preceding number and the RRN (for example \\Q \\E for one space, \\Q - \\E for space-hyphen-space), and <width> with the expected value's digit count.
            (?![A-Za-z0-9]) is the only thing that may follow the capturing group. Do not add the text after the RRN, and do not return template A with a literal number in place of \\d+.

            Extraction rules:
            - Put exactly one capturing group around the RRN. A rule returns only group 1.
            - Patterns run with Matcher.find(), so the match must land on the expected RRN even when a number of the same width appears earlier in the value.
            - If the RRN is zero-padded (000190034901 for 190034901), put 0* immediately before the capturing group.
            - Whitespace and punctuation in the samples are exact; keep the separators you see.
            - Use the facts: they say what sits immediately before and after the expected value and whether it follows a number.

            Worked examples:
            1. value [Purchase  1111222233334444 555666777888  LONDON] expected [555666777888]
               WRONG (?<=1111222233334444 )(\\d{12}) — copies the card number
               RIGHT (?<![A-Za-z0-9])\\d+\\Q \\E(\\d{12})(?![A-Za-z0-9])
            2. value [Settlement Transaction -9998887776665554 - 555666777888] expected [555666777888]
               WRONG (?<=-9998887776665554 - )(\\d{12}) — copies the transaction number
               RIGHT \\d+\\Q - \\E(\\d{12})(?![A-Za-z0-9])
            3. value [ATM withdrawal 14JUL 6665554443332222    RRN 000123456789 AMNT 500 REF 999888777666] expected [123456789]
               WRONG (?<=RRN 000123456789)(\\d+) — copies the padded value
               RIGHT (?i)\\bRRN\\b[^A-Za-z0-9]{0,6}0*(\\d{9})(?![A-Za-z0-9])

            Self-check before replying: scan each pattern for any run of 4 or more letters or digits that also occurs in a sample value. If one exists, replace it with a shape or remove it. Reply with the regexes only.
            """;

    private final ModelResolver modelResolver;
    private final ExecutorService callExecutor =
            Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "fr-ai-regex-call");
                t.setDaemon(true);
                return t;
            });

    @PreDestroy
    void shutdown() {
        callExecutor.shutdownNow();
    }

    public AiRegexResponse generate(AiRegexRequest request) {
        List<AiRegexRequest.Sample> samples = cleanSamples(request);
        List<Analysis> analyses = analyzeAll(samples);

        List<List<Integer>> layouts = groupByLayout(analyses);
        if (layouts.size() > 1) {
            log.info("AI regex: {} sample(s) describe {} row layouts; a single rule cannot cover them",
                    samples.size(), layouts.size());
            return localOffer(null, describeLayouts(layouts, analyses), null, samples.size(), layouts.size());
        }

        AiModelConfig cfg = modelResolver.defaultChatConfig().orElse(null);
        if (cfg == null) {
            throw new IllegalStateException(
                    "No default LLM is configured. Set one under AI Assistant → Models.");
        }
        ChatModel model;
        try {
            model = modelResolver.chat();
        } catch (Exception e) {
            throw new IllegalStateException("The AI model could not be loaded: " + e.getMessage(), e);
        }
        String modelLabel = cfg.getProvider() + "/" + cfg.getName();

        String correction = "";
        List<AiRegexResponse.Match> lastFailures = null;

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String raw;
            try {
                raw = runModel(model, cfg, buildUserPrompt(samples, analyses, correction));
            } catch (IllegalStateException e) {
                log.warn("AI regex attempt {}: model call failed ({})", attempt + 1, e.getMessage());
                return localOffer(modelLabel,
                        "The AI model could not answer: " + e.getMessage(), lastFailures, samples.size(), 1);
            }
            List<String> proposed = extractRegexes(raw);
            if (proposed.isEmpty()) {
                log.warn("AI regex attempt {}: reply contained no compilable regex ({})",
                        attempt + 1, abbreviate(raw));
                correction = "\nYour previous reply did not contain a usable regular expression. Reply with regexes only, one per line.";
                continue;
            }

            List<AiRegexResponse.Match> firstFailure = null;
            List<String> copied = new ArrayList<>();
            for (String regex : proposed) {
                if (isSampleSpecific(regex, samples)) {
                    log.warn("AI regex attempt {}: rejected {} (copies a value from the samples)", attempt + 1, regex);
                    copied.add(regex);
                    continue;
                }
                List<AiRegexResponse.Match> matches;
                try {
                    matches = evaluate(regex, samples);
                } catch (RuntimeException e) {
                    log.warn("AI regex attempt {}: rejected {} ({})", attempt + 1, regex, e.getMessage());
                    continue;
                }
                if (matches.stream().allMatch(AiRegexResponse.Match::isOk)) {
                    log.info("AI regex: {} sample(s) matched with pattern {} on attempt {}",
                            samples.size(), regex, attempt + 1);
                    return new AiRegexResponse(regex, modelLabel, true, null, matches, "AI", false,
                            List.of(new AiRegexResponse.PatternSuggestion(regex, allIndexes(samples.size()), matches)), 1);
                }
                if (firstFailure == null) {
                    firstFailure = matches;
                }
            }
            StringBuilder next = new StringBuilder();
            if (firstFailure != null) {
                lastFailures = firstFailure;
                long failed = firstFailure.stream().filter(m -> !m.isOk()).count();
                next.append("\nYour previous candidates failed on these samples:\n").append(describeFailures(firstFailure))
                        .append("\nDo not repeat the same anchor. Use the facts above: where the expected value sits inside its token,")
                        .append(" and the characters immediately before and after it.");
                log.warn("AI regex attempt {}: all candidates failed ({} of {} sample(s) unmatched)",
                        attempt + 1, failed, samples.size());
            }
            if (!copied.isEmpty()) {
                LinkedHashSet<String> tokens = new LinkedHashSet<>();
                for (String regex : copied) tokens.addAll(copiedTokens(regex, samples));
                next.append("\nThese previous candidates were rejected before testing because they copy sample text:\n")
                        .append(String.join("\n", copied.stream().map(r -> "  " + r).toList()))
                        .append(tokens.isEmpty() ? "" : "\nCopied tokens: " + String.join(", ", tokens) + ".")
                        .append("\nRewrite them now. Every copied token becomes a shape: \\d+ (any length), \\d{n} (same width),")
                        .append(" or 0* before the capturing group. Keep only a separator or a generic label (RRN, REF, STAN) as an anchor.")
                        .append("\nExample rewrite: (?<=12345678901 )(\\d{12}) becomes (?<![A-Za-z0-9])\\d+\\Q \\E(\\d{12})(?![A-Za-z0-9]).")
                        .append("\nReply with the rewritten candidates only.");
                log.warn("AI regex attempt {}: {} candidate(s) copied sample text; requesting a shape-only rewrite",
                        attempt + 1, copied.size());
            }
            if (next.length() > 0) correction = next.toString();
        }

        if (lastFailures != null) {
            long okCount = lastFailures.stream().filter(AiRegexResponse.Match::isOk).count();
            return localOffer(modelLabel,
                    "The AI model did not produce a regex that extracts the expected RRN from every sample ("
                            + okCount + " of " + samples.size() + " matched).",
                    lastFailures, samples.size(), 1);
        }
        return localOffer(modelLabel,
                "The AI model only proposed patterns tied to a value from your samples (an account number, "
                        + "a surrounding word, or the expected RRN itself); those would work on one row and fail on the next.",
                null, samples.size(), 1);
    }

    /**
     * Builds patterns from the samples in code, with no model involved. Samples are grouped by row
     * layout and each group gets its own verified pattern, so a mixed set produces one rule per
     * layout. Every pattern is run against every sample (never only its own) and refused if it
     * extracts a wrong value anywhere.
     */
    public AiRegexResponse generateLocal(AiRegexRequest request) {
        List<AiRegexRequest.Sample> samples = cleanSamples(request);
        List<Analysis> analyses = analyzeAll(samples);
        List<List<Integer>> layouts = groupByLayout(analyses);

        LinkedHashMap<String, List<Integer>> byRegex = new LinkedHashMap<>();
        for (List<Integer> layout : layouts) {
            Set<Integer> own = new HashSet<>(layout);
            String regex = synthesize(layout.stream().map(analyses::get).toList(), samples, own);
            if (regex == null) {
                throw new IllegalArgumentException(
                        "No pattern could be built that extracts the expected value from sample(s) "
                                + humanIndexes(layout) + " and from no other row. Add another sample with the same "
                                + "row layout, or correct the expected output.");
            }
            byRegex.computeIfAbsent(regex, key -> new ArrayList<>()).addAll(layout);
        }

        List<AiRegexResponse.PatternSuggestion> patterns = new ArrayList<>();
        Map<Integer, AiRegexResponse.Match> bySample = new HashMap<>();
        for (Map.Entry<String, List<Integer>> entry : byRegex.entrySet()) {
            List<Integer> indexes = entry.getValue().stream().distinct().sorted().toList();
            List<AiRegexResponse.Match> matches =
                    evaluate(entry.getKey(), indexes.stream().map(samples::get).toList());
            if (!matches.stream().allMatch(AiRegexResponse.Match::isOk)) {
                throw new IllegalStateException("The locally built pattern failed verification and was discarded.");
            }
            patterns.add(new AiRegexResponse.PatternSuggestion(entry.getKey(), oneBased(indexes), matches));
            for (int i = 0; i < indexes.size(); i++) {
                bySample.put(indexes.get(i), matches.get(i));
            }
        }

        List<AiRegexResponse.Match> allMatches = new ArrayList<>();
        for (int i = 0; i < samples.size(); i++) {
            AiRegexResponse.Match match = bySample.get(i);
            if (match == null) {
                throw new IllegalStateException("A sample was left uncovered; the patterns were discarded.");
            }
            allMatches.add(match);
        }

        String first = patterns.get(0).getRegex();
        String notice = patterns.size() == 1
                ? "Built locally from your samples and verified against every one of them."
                : "Built " + patterns.size() + " rules locally, one per row layout. Each was verified against its own "
                        + "samples and checked not to extract a wrong value from the others.";
        log.info("Local regex: built {} verified pattern(s) for {} sample(s) across {} layout(s)",
                patterns.size(), samples.size(), layouts.size());
        return new AiRegexResponse(first, null, true, notice, allMatches, "LOCAL", false,
                patterns, layouts.size());
    }

    /** Explains the failed model run and offers the local builder without running it. */
    private AiRegexResponse localOffer(String modelLabel, String reason,
                                       List<AiRegexResponse.Match> failures, int sampleCount, int layoutCount) {
        String notice;
        if (layoutCount > 1) {
            notice = reason + " Nothing was generated. The local builder will make one verified rule per row "
                    + "layout from these " + sampleCount + " sample(s) — each rule is checked against its own "
                    + "samples, so it cannot be half right.";
        } else {
            notice = reason + " Nothing was generated. You can build a pattern locally from these "
                    + sampleCount + " sample(s) — it is checked against all of them and refused if any fails.";
        }
        return new AiRegexResponse(null, modelLabel, false, notice, failures, "AI", true, null, layoutCount);
    }

    // ------------------------------------------------------------- derivation

    /**
     * Where the expected value sits in one sample: character offsets, the surrounding alphanumeric
     * token, the non-alphanumeric delimiters, and how many whitespace tokens follow it.
     */
    private record Analysis(AiRegexRequest.Sample sample,
                            int start,
                            int end,
                            int tokenStart,
                            int tokenEnd,
                            String leftDelim,
                            String rightDelim,
                            int tokensAfter) {
    }

    private static Analysis analyze(AiRegexRequest.Sample sample) {
        String value = sample.getValue();
        String expected = sample.getExpected();
        int start = value.indexOf(expected);
        if (start < 0) {
            start = value.toLowerCase(Locale.ROOT).indexOf(expected.toLowerCase(Locale.ROOT));
        }
        if (start < 0) return null;
        int end = start + expected.length();
        int tokenStart = start;
        while (tokenStart > 0 && Character.isLetterOrDigit(value.charAt(tokenStart - 1))) tokenStart--;
        int tokenEnd = end;
        while (tokenEnd < value.length() && Character.isLetterOrDigit(value.charAt(tokenEnd))) tokenEnd++;
        return new Analysis(sample, start, end, tokenStart, tokenEnd,
                nonAlnumLeft(value, start), nonAlnumRight(value, end),
                countTokens(value.substring(tokenEnd)));
    }

    private List<Analysis> analyzeAll(List<AiRegexRequest.Sample> samples) {
        List<Analysis> analyses = new ArrayList<>(samples.size());
        for (AiRegexRequest.Sample sample : samples) {
            Analysis analysis = analyze(sample);
            if (analysis == null) {
                throw new IllegalArgumentException("The expected value [" + sample.getExpected()
                        + "] does not appear in the sample value [" + sample.getValue()
                        + "]. Correct the expected output.");
            }
            analyses.add(analysis);
        }
        return analyses;
    }

    /**
     * Builds candidate patterns straight from one layout's samples and keeps the first one that
     * extracts the expected value from all of them and never extracts a wrong value from any other
     * sample. Null when none qualifies.
     */
    private String synthesize(List<Analysis> analyses, List<AiRegexRequest.Sample> allSamples,
                              Set<Integer> ownIndexes) {
        List<AiRegexRequest.Sample> samples = analyses.stream().map(Analysis::sample).toList();
        String core = sharedCore(samples);
        if (core == null) return null;

        boolean padded = analyses.stream().anyMatch(GfrAiRegexService::isZeroPadded);
        List<String> candidates = new ArrayList<>();
        addIfPresent(candidates, keywordPattern(analyses, core, padded));
        addIfPresent(candidates, keywordPattern(analyses, core, false));
        addIfPresent(candidates, previousTokenPattern(analyses, core, padded));
        addIfPresent(candidates, previousTokenPattern(analyses, core, false));
        DelimiterPattern delimiter = delimiterPattern(analyses, core);
        if (delimiter != null && delimiter.structural()) candidates.add(delimiter.regex());
        addIfPresent(candidates, positionFromEndPattern(analyses, core));
        addIfPresent(candidates, embeddedTokenPattern(analyses, core));
        if (delimiter != null && !delimiter.structural()) candidates.add(delimiter.regex());
        if (padded) {
            candidates.add("(?<![A-Za-z0-9])0*(" + core + ")(?![A-Za-z0-9])");
        }
        if (core.startsWith("\\d{")) {
            candidates.add("(?<![A-Za-z0-9])\\d*(" + core + ")(?![A-Za-z0-9])");
        }
        candidates.add("(?<![A-Za-z0-9])(" + core + ")(?=[^A-Za-z0-9]*$)");
        candidates.add("(?<![A-Za-z0-9])(" + core + ")(?![\\s\\S]*?(?<![A-Za-z0-9])" + core + "(?![A-Za-z0-9]))");
        candidates.add("(?<![A-Za-z0-9])(" + core + ")(?![A-Za-z0-9])");

        for (String candidate : new LinkedHashSet<>(candidates)) {
            if (isSampleSpecific(candidate, allSamples)) continue;
            try {
                if (!evaluate(candidate, samples).stream().allMatch(AiRegexResponse.Match::isOk)) continue;
                if (stealsWrongValue(candidate, allSamples, ownIndexes)) continue;
                return candidate;
            } catch (RuntimeException ignored) {
                // not usable, try the next candidate
            }
        }
        return null;
    }

    /**
     * True when the pattern matches a sample outside its own layout and extracts something other
     * than that sample's expected value. Such a pattern would take rows that belong to another rule.
     */
    private static boolean stealsWrongValue(String regex, List<AiRegexRequest.Sample> samples,
                                            Set<Integer> ownIndexes) {
        Pattern pattern = Pattern.compile(regex);
        for (int i = 0; i < samples.size(); i++) {
            if (ownIndexes.contains(i)) continue;
            Matcher matcher = pattern.matcher(samples.get(i).getValue());
            if (!matcher.find()) continue;
            String got = matcher.groupCount() >= 1 ? trimToNull(matcher.group(1)) : null;
            if (got != null && !same(got, samples.get(i).getExpected())) return true;
        }
        return false;
    }

    /** The expected value is the non-zero tail of its token (000190034901 for 190034901). */
    private static boolean isZeroPadded(Analysis analysis) {
        if (analysis.start() <= analysis.tokenStart()) return false;
        String padding = analysis.sample().getValue().substring(analysis.tokenStart(), analysis.start());
        return padding.chars().allMatch(ch -> ch == '0');
    }

    /** Groups sample positions by the row layout around the expected value. */
    private static List<List<Integer>> groupByLayout(List<Analysis> analyses) {
        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < analyses.size(); i++) {
            groups.computeIfAbsent(layoutSignature(analyses.get(i)), key -> new ArrayList<>()).add(i);
        }
        return new ArrayList<>(groups.values());
    }

    /**
     * A coarse description of what surrounds the expected value: the kind of token before it and
     * the kind of separator before it. Samples that share it are handled by one rule.
     */
    private static String layoutSignature(Analysis analysis) {
        return previousTokenKind(analysis) + "|" + delimiterKind(delimiterBeforeToken(analysis));
    }

    private static String previousTokenKind(Analysis analysis) {
        String value = analysis.sample().getValue();
        int end = analysis.tokenStart() - delimiterBeforeToken(analysis).length();
        if (end <= 0) return "START";
        int start = end;
        while (start > 0 && Character.isLetterOrDigit(value.charAt(start - 1))) start--;
        if (start == end) return "NONE";
        String token = value.substring(start, end);
        if (token.chars().allMatch(Character::isDigit)) return "NUM";
        String lower = token.toLowerCase(Locale.ROOT);
        if (KEYWORD_ANCHORS.contains(lower)) return "KW:" + lower;
        return "WORD";
    }

    private static String delimiterKind(String delimiter) {
        if (delimiter == null || delimiter.isEmpty()) return "NONE";
        if (delimiter.isBlank()) return "SPACE";
        return "PUNCT";
    }

    private static String describeLayouts(List<List<Integer>> layouts, List<Analysis> analyses) {
        List<String> parts = new ArrayList<>();
        for (List<Integer> layout : layouts) {
            Analysis analysis = analyses.get(layout.get(0));
            String where;
            String prev = previousTokenKind(analysis);
            String left = delimiterKind(delimiterBeforeToken(analysis));
            if (prev.startsWith("KW:")) {
                where = "rows where the RRN follows \"" + prev.substring(3).toUpperCase(Locale.ROOT) + "\"";
            } else if ("NUM".equals(prev) && "PUNCT".equals(left)) {
                where = "rows where the RRN follows a hyphenated number";
            } else if ("NUM".equals(prev) && "SPACE".equals(left)) {
                where = "rows where the RRN follows the card number";
            } else if ("START".equals(prev)) {
                where = "rows that start with the RRN";
            } else {
                where = "rows with a different surrounding format";
            }
            parts.add(where + " (" + layout.size() + (layout.size() == 1 ? " sample" : " samples") + ")");
        }
        return "Your samples describe " + layouts.size() + " different row layouts: "
                + String.join("; ", parts) + ". A rule carries one capture, so one expression cannot read "
                + "them all, and the AI writes one rule at a time.";
    }

    private static List<Integer> allIndexes(int size) {
        List<Integer> indexes = new ArrayList<>(size);
        for (int i = 0; i < size; i++) indexes.add(i + 1);
        return indexes;
    }

    private static List<Integer> oneBased(List<Integer> zeroBased) {
        return zeroBased.stream().map(i -> i + 1).toList();
    }

    private static String humanIndexes(List<Integer> zeroBased) {
        return zeroBased.stream().map(i -> String.valueOf(i + 1)).collect(java.util.stream.Collectors.joining(", "));
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * True when the pattern embeds text copied from a sample — an account or card number, a
     * surrounding word, or the expected RRN itself. Such a pattern extracts the sample but is
     * tied to that row, so it is never accepted. Quantifiers, group names and character classes
     * are ignored; well-known reference keywords ("ref", "rrn", "mpesa"...) are allowed.
     */
    static boolean isSampleSpecific(String regex, List<AiRegexRequest.Sample> samples) {
        return !copiedTokens(regex, samples).isEmpty();
    }

    /** The literal sample tokens a pattern embeds, ignoring quantifiers, group names and character classes. */
    static List<String> copiedTokens(String regex, List<AiRegexRequest.Sample> samples) {
        String stripped = regex
                .replace("\\Q", " ")
                .replace("\\E", " ")
                .replaceAll("\\{[^}]*}", " ")
                .replaceAll("\\(\\?<[A-Za-z][A-Za-z0-9]*>", " ")
                .replaceAll("\\[[^\\]]*\\]", " ");
        LinkedHashSet<String> out = new LinkedHashSet<>();
        Matcher matcher = Pattern.compile("[A-Za-z0-9]{4,}").matcher(stripped);
        while (matcher.find()) {
            String run = matcher.group();
            String lower = run.toLowerCase(Locale.ROOT);
            if (KEYWORD_ANCHORS.contains(lower)) continue;
            for (AiRegexRequest.Sample sample : samples) {
                if (sample.getValue().toLowerCase(Locale.ROOT).contains(lower)) {
                    out.add(run);
                    break;
                }
            }
        }
        return new ArrayList<>(out);
    }

    private static void addIfPresent(List<String> candidates, String candidate) {
        if (candidate != null && !candidate.isEmpty()) candidates.add(candidate);
    }

    /** A digit/alnum character class for the expected values, or null when they are not uniform. */
    private static String sharedCore(List<AiRegexRequest.Sample> samples) {
        boolean digits = samples.stream().allMatch(s ->
                !s.getExpected().isEmpty() && s.getExpected().chars().allMatch(Character::isDigit));
        boolean alnum = !digits && samples.stream().allMatch(s ->
                !s.getExpected().isEmpty() && s.getExpected().chars().allMatch(Character::isLetterOrDigit));
        if (!digits && !alnum) return null;
        int min = samples.stream().mapToInt(s -> s.getExpected().length()).min().orElse(0);
        int max = samples.stream().mapToInt(s -> s.getExpected().length()).max().orElse(0);
        String quantifier = min == max ? "{" + min + "}" : "{" + min + "," + max + "}";
        return digits ? "\\d" + quantifier : "[A-Za-z0-9]" + quantifier;
    }

    /** Anchors on a known reference keyword that precedes the RRN in every sample. */
    private static String keywordPattern(List<Analysis> analyses, String core, boolean stripZeros) {
        String keyword = null;
        for (Analysis analysis : analyses) {
            String word = wordBefore(analysis);
            if (word == null) return null;
            String lower = word.toLowerCase(Locale.ROOT);
            if (!KEYWORD_ANCHORS.contains(lower)) return null;
            if (keyword == null) keyword = lower;
            else if (!keyword.equals(lower)) return null;
        }
        if (keyword == null) return null;
        return "(?i)\\b" + Pattern.quote(keyword) + "\\b[^A-Za-z0-9]{0,6}"
                + (stripZeros ? "0*" : "") + "(" + core + ")(?![A-Za-z0-9])";
    }

    /**
     * Anchors on the digit token immediately before the RRN and the separator between them. This is
     * what separates the RRN from an earlier card or account number of the same shape. The token
     * width is left open: the same layout may carry cards of different lengths. The right side only
     * has to stop at a non-alphanumeric character; the exact trailing text differs per row.
     */
    private static String previousTokenPattern(List<Analysis> analyses, String core, boolean stripZeros) {
        String left = null;
        for (Analysis analysis : analyses) {
            String value = analysis.sample().getValue();
            String before = delimiterBeforeToken(analysis);
            int end = analysis.tokenStart() - before.length();
            if (end <= 0) return null;
            int start = end;
            while (start > 0 && Character.isLetterOrDigit(value.charAt(start - 1))) start--;
            if (start == end) return null;
            if (!value.substring(start, end).chars().allMatch(Character::isDigit)) return null;
            left = left == null ? before : commonSuffix(left, before);
        }
        if (left == null || left.isEmpty()) return null;
        return "(?<![A-Za-z0-9])\\d+" + Pattern.quote(left)
                + (stripZeros ? "0*" : "") + "(" + core + ")(?![A-Za-z0-9])";
    }

    /** The alphanumeric word directly before the expected value's token, if any. */
    private static String wordBefore(Analysis analysis) {
        String value = analysis.sample().getValue();
        int end = analysis.tokenStart() - delimiterBeforeToken(analysis).length();
        int start = end;
        while (start > 0 && Character.isLetterOrDigit(value.charAt(start - 1))) start--;
        if (start == end) return null;
        return value.substring(start, end);
    }

    /** The non-alphanumeric run immediately before the whole token that holds the expected value. */
    private static String delimiterBeforeToken(Analysis analysis) {
        return nonAlnumLeft(analysis.sample().getValue(), analysis.tokenStart());
    }

    /** A delimiter-anchored pattern; whitespace-only delimiters are weak and ordered later. */
    private record DelimiterPattern(String regex, boolean structural) {
    }

    /**
     * Uses the non-alphanumeric characters surrounding the expected value (e.g. " - ") as anchors,
     * which keeps future rows from matching an earlier number of the same shape.
     */
    private static DelimiterPattern delimiterPattern(List<Analysis> analyses, String core) {
        String left = null;
        String right = null;
        boolean padded = analyses.stream().anyMatch(GfrAiRegexService::isZeroPadded);
        for (Analysis analysis : analyses) {
            String before = delimiterBeforeToken(analysis);
            left = left == null ? before : commonSuffix(left, before);
            right = right == null ? analysis.rightDelim() : commonPrefix(right, analysis.rightDelim());
        }
        if (left == null || right == null || (left.isEmpty() && right.isEmpty())) return null;
        if (left.length() > DELIMITER_CHARS) left = left.substring(left.length() - DELIMITER_CHARS);
        if (right.length() > DELIMITER_CHARS) right = right.substring(0, DELIMITER_CHARS);
        String leftAssert = left.isEmpty() ? "(?<![A-Za-z0-9])" : "(?<=" + Pattern.quote(left) + ")";
        String rightAssert = right.isEmpty() || right.isBlank()
                ? "(?![A-Za-z0-9])" : "(?=" + Pattern.quote(right) + ")";
        return new DelimiterPattern(leftAssert + (padded ? "0*" : "") + "(" + core + ")" + rightAssert,
                !left.isBlank() || !right.isBlank());
    }

    /** Anchors on the whitespace-token position when the RRN sits near the end of the value. */
    private static String positionFromEndPattern(List<Analysis> analyses, String core) {
        int tokensAfter = analyses.get(0).tokensAfter();
        if (tokensAfter > MAX_TOKENS_FROM_END) return null;
        for (Analysis analysis : analyses) {
            if (analysis.tokensAfter() != tokensAfter) return null;
        }
        return "(?<!\\S)\\S*?(" + core + ")\\S*(?=(?:\\s+\\S+){"
                + tokensAfter + "}\\s*$)";
    }

    /**
     * Handles expected values that sit inside a longer alphanumeric token (e.g. 190034901 inside
     * 000190034901): the token shape before and after the RRN is reproduced around the capture.
     */
    private static String embeddedTokenPattern(List<Analysis> analyses, String core) {
        String left = null;
        String right = null;
        for (Analysis analysis : analyses) {
            String value = analysis.sample().getValue();
            String l = value.substring(analysis.tokenStart(), analysis.start());
            String r = value.substring(analysis.end(), analysis.tokenEnd());
            left = left == null ? l : commonSuffix(left, l);
            right = right == null ? r : commonPrefix(right, r);
        }
        if (left == null || right == null || (left.isEmpty() && right.isEmpty())) return null;
        String lpat = alnumRunPattern(left);
        String rpat = alnumRunPattern(right);
        if (lpat == null || rpat == null) return null;
        return "(?<![A-Za-z0-9])" + lpat + "(" + core + ")" + rpat + "(?![A-Za-z0-9])";
    }

    private static String alnumRunPattern(String run) {
        if (run.isEmpty()) return "";
        if (run.chars().allMatch(Character::isDigit)) return "\\d{" + run.length() + "}";
        if (run.chars().allMatch(Character::isLetter)) return "[A-Za-z]{" + run.length() + "}";
        return null;
    }

    private static String nonAlnumLeft(String value, int endExclusive) {
        int start = endExclusive;
        while (start > 0 && !Character.isLetterOrDigit(value.charAt(start - 1))) start--;
        return value.substring(start, endExclusive);
    }

    private static String nonAlnumRight(String value, int start) {
        int end = start;
        while (end < value.length() && !Character.isLetterOrDigit(value.charAt(end))) end++;
        return value.substring(start, end);
    }

    private static int countTokens(String rest) {
        String trimmed = rest.trim();
        if (trimmed.isEmpty()) return 0;
        return trimmed.split("\\s+").length;
    }

    private static String commonPrefix(String a, String b) {
        int n = Math.min(a.length(), b.length());
        int i = 0;
        while (i < n && a.charAt(i) == b.charAt(i)) i++;
        return a.substring(0, i);
    }

    private static String commonSuffix(String a, String b) {
        int n = Math.min(a.length(), b.length());
        int i = 0;
        while (i < n && a.charAt(a.length() - 1 - i) == b.charAt(b.length() - 1 - i)) i++;
        return a.substring(a.length() - i);
    }

    // ------------------------------------------------------------------- input

    private List<AiRegexRequest.Sample> cleanSamples(AiRegexRequest request) {
        List<AiRegexRequest.Sample> out = new ArrayList<>();
        if (request == null || request.getSamples() == null) {
            throw new IllegalArgumentException("Provide at least one sample value and its expected output.");
        }
        for (AiRegexRequest.Sample sample : request.getSamples()) {
            if (sample == null) continue;
            String value = limit(sample.getValue(), MAX_VALUE_CHARS);
            String expected = limit(sample.getExpected(), MAX_EXPECTED_CHARS);
            if (value == null || expected == null) continue;
            AiRegexRequest.Sample cleaned = new AiRegexRequest.Sample();
            cleaned.setValue(value);
            cleaned.setExpected(expected);
            out.add(cleaned);
            if (out.size() == MAX_SAMPLES) break;
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("Provide at least one sample value and its expected output.");
        }
        return out;
    }

    private static String limit(String value, int max) {
        if (value == null) return null;
        String v = value.replace("\u0000", "").trim();
        if (v.isEmpty()) return null;
        return v.length() > max ? v.substring(0, max) : v;
    }

    // ------------------------------------------------------------------ prompts

    private String buildUserPrompt(List<AiRegexRequest.Sample> samples, List<Analysis> analyses, String correction) {
        StringBuilder sb = new StringBuilder();
        sb.append("Write Java regex candidates that extract the expected RRN from each sample column value.\n");
        sb.append("Every character between the square brackets is exact, spaces included. ")
                .append("The expected RRN appears verbatim inside its value.\n\n");
        for (int i = 0; i < samples.size(); i++) {
            AiRegexRequest.Sample s = samples.get(i);
            sb.append("Sample ").append(i + 1).append('\n')
                    .append("  value: [").append(s.getValue()).append("]\n")
                    .append("  expected: [").append(s.getExpected()).append("]\n")
                    .append("  facts: ").append(facts(analyses.get(i))).append('\n');
        }
        List<String> forbidden = forbiddenTokens(samples);
        if (!forbidden.isEmpty()) {
            int shown = Math.min(forbidden.size(), 20);
            sb.append("\nForbidden in a pattern — a copy of any of these is rejected before testing: ")
                    .append(String.join(", ", forbidden.subList(0, shown)))
                    .append(forbidden.size() > shown ? ", ..." : "")
                    .append("\nTreat them as data: numbers become \\d+ or \\d{n}, and a word may appear only if it is"
                            + " a generic label such as RRN or REF. Shortened copies and leading-zero variants count too.\n");
        }
        sb.append("\nReturn up to 3 regexes, one per line, most general first.").append(correction);
        return sb.toString();
    }

    /** Alphanumeric tokens (4+ chars) that occur in the sample values and may not appear in a pattern. */
    private static List<String> forbiddenTokens(List<AiRegexRequest.Sample> samples) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (AiRegexRequest.Sample sample : samples) {
            Matcher matcher = Pattern.compile("[A-Za-z0-9]{4,}").matcher(sample.getValue());
            while (matcher.find()) {
                String token = matcher.group();
                if (KEYWORD_ANCHORS.contains(token.toLowerCase(Locale.ROOT))) continue;
                out.add(token);
            }
        }
        return new ArrayList<>(out);
    }

    private static String facts(Analysis a) {
        String value = a.sample().getValue();
        String expected = a.sample().getExpected();
        StringBuilder sb = new StringBuilder();
        sb.append("The expected value is ").append(expected.length())
                .append(expected.chars().allMatch(Character::isDigit) ? " digit(s)" : " character(s)").append(". ");
        if (a.tokenStart() == a.start() && a.tokenEnd() == a.end()) {
            sb.append("The expected value is a standalone alphanumeric token");
        } else {
            sb.append("The expected value is inside the alphanumeric token [")
                    .append(value, a.tokenStart(), a.tokenEnd())
                    .append("] at offset ").append(a.start() - a.tokenStart())
                    .append(" of that token");
        }
        sb.append(". ");
        if (a.start() == 0) {
            sb.append("Nothing precedes it.");
        } else {
            sb.append("Immediately before it: [")
                    .append(escape(maskContent(value.substring(Math.max(0, a.start() - 12), a.start()))))
                    .append("].");
        }
        String previous = wordBefore(a);
        if (previous != null) {
            if (previous.chars().allMatch(Character::isDigit)) {
                sb.append(" The token directly before it is a number of length ").append(previous.length())
                        .append(", not the expected value; match that number as \\d+, never with its digits.");
            } else if (KEYWORD_ANCHORS.contains(previous.toLowerCase(Locale.ROOT))) {
                sb.append(" The token directly before it is the generic label [").append(previous)
                        .append("], which is allowed as an anchor.");
            } else {
                sb.append(" The token directly before it is a sample word — content, not a generic label — so it must not appear in the pattern.");
            }
        }
        sb.append(' ');
        if (a.end() == value.length()) {
            sb.append("Nothing follows it.");
        } else {
            sb.append("Immediately after it: [")
                    .append(escape(maskContent(value.substring(a.end(), Math.min(value.length(), a.end() + 12)))))
                    .append("].");
        }
        sb.append(' ').append(a.tokensAfter() == 0
                ? "No whitespace-separated tokens follow its token."
                : a.tokensAfter() + " whitespace-separated token(s) follow its token.");
        return sb.toString();
    }

    private static String escape(String text) {
        return text.replace("\r", " ").replace("\n", " ");
    }

    /** Replaces literal numbers and words in the surrounding-facts window so they cannot be copied. */
    private static String maskContent(String text) {
        return text.replaceAll("[A-Za-z]{2,}", "<word>").replaceAll("\\d+", "<number>");
    }

    private String runModel(ChatModel model, AiModelConfig cfg, String userText) {
        List<Message> messages = List.of(new SystemMessage(SYSTEM_PROMPT), new UserMessage(userText));
        Prompt prompt = buildPrompt(messages, cfg, NUM_PREDICT, false);
        Future<GfrAiSupport.ModelOutput> future = callExecutor.submit(() -> call(model, prompt));
        try {
            GfrAiSupport.ModelOutput output = future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            String text = output != null ? output.text() : null;
            log.debug("AI regex raw response: {}", abbreviate(text));
            return text;
        } catch (java.util.concurrent.TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException("The model did not answer within " + TIMEOUT_SECONDS
                    + "s. It may still be loading or busy with another run. Try again.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            throw new IllegalStateException("Regex generation was interrupted.", e);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new IllegalStateException("The model call failed: " + describeFailure(cause), cause);
        }
    }

    // --------------------------------------------------------------- evaluation

    /** Pulls every compilable regex-looking line out of a model reply, at most three. */
    private static List<String> extractRegexes(String raw) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (raw == null || raw.isBlank()) return new ArrayList<>();
        String text = raw.trim();

        List<String> lines = new ArrayList<>();
        Matcher fenced = Pattern.compile("```[a-zA-Z]*\\s*\\R([\\s\\S]*?)```").matcher(text);
        boolean hadFence = false;
        while (fenced.find()) {
            hadFence = true;
            lines.addAll(Arrays.asList(fenced.group(1).split("\\R")));
        }
        if (!hadFence) {
            lines.addAll(Arrays.asList(text.split("\\R")));
        }

        for (String line : lines) {
            String candidate = cleanRegexLine(line);
            if (candidate == null) continue;
            out.add(candidate);
            if (out.size() == MAX_MODEL_REGEXES) break;
        }
        return new ArrayList<>(out);
    }

    private static String cleanRegexLine(String line) {
        if (line == null) return null;
        String candidate = line.trim();
        if (candidate.isEmpty()) return null;
        candidate = candidate.replaceAll(
                "(?i)^(java\\s+)?(regex|regular expression|pattern|expression|candidate\\s*\\d*)\\s*[:=]\\s*", "").trim();
        if (candidate.startsWith("- ")) candidate = candidate.substring(2).trim();
        if (candidate.length() >= 2) {
            char first = candidate.charAt(0);
            char last = candidate.charAt(candidate.length() - 1);
            if ((first == '"' || first == '\'' || first == '`') && first == last) {
                candidate = candidate.substring(1, candidate.length() - 1).trim();
            }
        }
        if (candidate.isEmpty()) return null;
        boolean looksLikeRegex = candidate.chars()
                .anyMatch(ch -> "\\[](){}^$*+?|".indexOf(ch) >= 0);
        if (!looksLikeRegex) return null;
        try {
            Pattern.compile(candidate);
            return candidate;
        } catch (PatternSyntaxException ignored) {
            return null;
        }
    }

    private List<AiRegexResponse.Match> evaluate(String regex, List<AiRegexRequest.Sample> samples) {
        Pattern pattern;
        try {
            pattern = Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("The generated regex is not valid Java regex: " + e.getDescription(), e);
        }
        List<AiRegexResponse.Match> out = new ArrayList<>(samples.size());
        for (AiRegexRequest.Sample sample : samples) {
            // Mirrors RRNBuilderService: the rule reads capture group 1 (never group 0).
            Matcher m = pattern.matcher(sample.getValue());
            String actual = null;
            if (m.find() && m.groupCount() >= 1) {
                actual = trimToNull(m.group(1));
            }
            out.add(new AiRegexResponse.Match(sample.getValue(), sample.getExpected(), actual,
                    actual != null && same(actual, sample.getExpected())));
        }
        return out;
    }

    private static boolean same(String a, String b) {
        if (a == null || b == null) return false;
        if (a.equals(b)) return true;
        if (a.equalsIgnoreCase(b)) return true;
        return a.replaceAll("\\s+", "").equalsIgnoreCase(b.replaceAll("\\s+", ""));
    }

    private static String describeFailures(List<AiRegexResponse.Match> matches) {
        StringBuilder sb = new StringBuilder();
        for (AiRegexResponse.Match m : matches) {
            if (m.isOk()) continue;
            sb.append("- value: ").append(m.getValue())
                    .append("  expected: ").append(m.getExpected())
                    .append("  extracted: ").append(m.getActual() == null ? "nothing" : m.getActual())
                    .append('\n');
        }
        return sb.toString();
    }

    private static String abbreviate(String text) {
        if (text == null) return "null";
        String s = text.replaceAll("\\s+", " ").trim();
        return s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }
}
