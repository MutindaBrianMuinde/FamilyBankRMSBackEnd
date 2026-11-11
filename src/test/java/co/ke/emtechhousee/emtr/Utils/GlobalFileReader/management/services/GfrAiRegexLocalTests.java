package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.AiRegexRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response.AiRegexResponse;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GfrAiRegexLocalTests {

    private final GfrAiRegexService service = new GfrAiRegexService(null);

    private static AiRegexRequest request(String... valueExpectedPairs) {
        AiRegexRequest request = new AiRegexRequest();
        List<AiRegexRequest.Sample> samples = new java.util.ArrayList<>();
        for (int i = 0; i < valueExpectedPairs.length; i += 2) {
            AiRegexRequest.Sample sample = new AiRegexRequest.Sample();
            sample.setValue(valueExpectedPairs[i]);
            sample.setExpected(valueExpectedPairs[i + 1]);
            samples.add(sample);
        }
        request.setSamples(samples);
        return request;
    }

    private static void assertVerified(AiRegexResponse response) {
        assertEquals("LOCAL", response.getSource());
        assertTrue(response.isOk());
        assertTrue(response.getMatches().stream().allMatch(AiRegexResponse.Match::isOk),
                "every sample must match");
        response.getMatches().forEach(m ->
                assertEquals(m.getExpected(), m.getActual(), "extracted value must equal expected"));

        List<AiRegexRequest.Sample> samples = new java.util.ArrayList<>();
        for (AiRegexResponse.Match m : response.getMatches()) {
            AiRegexRequest.Sample sample = new AiRegexRequest.Sample();
            sample.setValue(m.getValue());
            sample.setExpected(m.getExpected());
            samples.add(sample);
        }
        assertFalse(GfrAiRegexService.isSampleSpecific(response.getRegex(), samples),
                "the built pattern must not copy a sample value");
    }

    @Test
    void extractsRrnEmbeddedInZeroPaddedToken() {
        AiRegexResponse response = service.generateLocal(
                request("000190034901 RUIRU 1 Ruiru Ruiru KE", "190034901"));
        assertVerified(response);
    }

    @Test
    void doesNotReturnFirstTwelveDigitRun() {
        AiRegexResponse response = service.generateLocal(
                request("Settlement Transaction -4592530170452827 - 620422146738", "620422146738"));
        assertVerified(response);
    }

    @Test
    void onePatternForSeveralSettlementRows() {
        AiRegexResponse response = service.generateLocal(request(
                "Settlement Transaction -4592530170452827 - 620422146738", "620422146738",
                "Settlement Transaction -1111222233334444 - 620422146739", "620422146739"));
        assertVerified(response);
    }

    @Test
    void refusesWhenNoSinglePatternCanPassEverySample() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () ->
                service.generateLocal(request(
                        "abc A-123 x", "A-123",
                        "abc B-4567 x", "B-4567")));
        assertTrue(error.getMessage().contains("No pattern could be built"));
    }

    @Test
    void refusesWhenExpectedValueIsNotInTheSample() {
        assertThrows(IllegalArgumentException.class, () ->
                service.generateLocal(request("abc 12345 x", "99999")));
    }

    @Test
    void builtPatternGeneralisesToAnotherRowWithAnEarlierDigitRun() {
        AiRegexResponse response = service.generateLocal(
                request("69000008301 620422146738 10/11", "620422146738"));
        assertVerified(response);

        Matcher matcher = Pattern.compile(response.getRegex())
                .matcher("123456789012 620422146739 10/11");
        assertTrue(matcher.find());
        assertEquals("620422146739", matcher.group(1));
    }

    // ------------------------------------------------- real Visa settlement file rows

    private static final String VISA_LOCAL =
            "Visa Local  069000008301 620418010729  PARIS XIX              PARIS          FR";
    private static final String VISA_INTERNATIONAL =
            "Visa International  4576691003802115 000190034721 NAKURU LOBBY 5"
                    + "                                          Nakuru Finance 5       Nakuru         KE";
    private static final String SETTLEMENT =
            "Settlement Charges -4592530170139689 - 620407961631";
    private static final String SETTLEMENT_WITH_TRAILER =
            "Settlement Transaction -4592530170381851 - 620503284684 #20260725-801653";
    private static final String CAW =
            "CAW Fbl ATM 14JUL 03:45:20 4039840005849092    RRN 000195063482 AMNT 2000"
                    + " TID 15010185 Visa REF 619503006458";
    private static final String CASH_DISBURSEMENT =
            "Cash Disbursement 14/07/2026 4641600112034842 619501434485 AMNT 10048"
                    + " ARN: 74173636195000014344859 MID: I&M BANK NANYUKI KE Auth 306692";

    @Test
    void oneRuleCoversVisaAndCashDisbursementRows() {
        AiRegexResponse response = service.generateLocal(request(
                VISA_LOCAL, "620418010729",
                CASH_DISBURSEMENT, "619501434485"));
        assertEquals(1, response.getPatterns().size());
        assertAllPatternsVerified(response);
    }

    @Test
    void visaRuleAnchorsOnTheCardTokenAndStripsZeroPadding() {
        AiRegexResponse response = service.generateLocal(request(
                VISA_LOCAL, "620418010729",
                VISA_INTERNATIONAL, "190034721"));
        assertEquals(1, response.getPatterns().size());
        assertAllPatternsVerified(response);

        Matcher next = Pattern.compile(response.getRegex()).matcher(
                "Visa Local  012000034567 620999888777  NAIROBI                NAIROBI        KE");
        assertTrue(next.find(), "the pattern must still match a different card and RRN");
        assertEquals("620999888777", next.group(1));

        Matcher padded = Pattern.compile(response.getRegex()).matcher(
                "Visa International  4576691003809999 000190099999 THIKA 2 THIKA KE");
        assertTrue(padded.find(), "a zero-padded RRN with no leading zeros in the expected value");
        assertEquals("190099999", padded.group(1));
    }

    @Test
    void cawRuleUsesTheRrnKeywordNotTheLastDigitRun() {
        AiRegexResponse response = service.generateLocal(request(
                CAW, "195063482",
                "Comm CAW CAW Fbl ATM 14JUL 04:30:05 4299349908088761    RRN 000195064333 AMNT 12000"
                        + " TID 15010106 Visa REF 619504002830", "195064333"));
        assertEquals(1, response.getPatterns().size());
        assertAllPatternsVerified(response);

        Matcher next = Pattern.compile(response.getRegex()).matcher(
                "CAW Intl Fbl ATM 15JUL 09:57:23 4867591049975941    RRN 000195080405 AMNT 15400"
                        + " TID 15010093 Visa REF 619509000237");
        assertTrue(next.find());
        assertEquals("195080405", next.group(1),
                "must read the RRN field, not the Visa REF that follows it");
    }

    @Test
    void settlementRuleSurvivesATrailerAfterTheRrn() {
        AiRegexResponse response = service.generateLocal(request(
                SETTLEMENT, "620407961631",
                SETTLEMENT_WITH_TRAILER, "620503284684"));
        assertEquals(1, response.getPatterns().size());
        assertAllPatternsVerified(response);
    }

    @Test
    void mixedLayoutsProduceOneVerifiedRulePerLayout() {
        AiRegexResponse response = service.generateLocal(request(
                SETTLEMENT, "620407961631",
                VISA_LOCAL, "620418010729",
                CAW, "195063482"));
        assertEquals(3, response.getLayoutCount());
        assertEquals(3, response.getPatterns().size());
        assertAllPatternsVerified(response);

        List<Integer> covered = new java.util.ArrayList<>();
        for (AiRegexResponse.PatternSuggestion pattern : response.getPatterns()) {
            covered.addAll(pattern.getSampleIndexes());
        }
        covered.sort(Integer::compareTo);
        assertEquals(List.of(1, 2, 3), covered);

        for (AiRegexResponse.PatternSuggestion pattern : response.getPatterns()) {
            List<AiRegexResponse.Match> all = evaluateAll(pattern.getRegex(), List.of(
                    SETTLEMENT, VISA_LOCAL, CAW),
                    List.of("620407961631", "620418010729", "195063482"));
            for (AiRegexResponse.Match match : all) {
                if (match.getActual() != null) {
                    assertEquals(match.getExpected(), match.getActual(),
                            "a rule must never extract a wrong RRN from another layout");
                }
            }
        }
    }

    private static List<AiRegexResponse.Match> evaluateAll(String regex, List<String> values,
                                                           List<String> expected) {
        Pattern pattern = Pattern.compile(regex);
        List<AiRegexResponse.Match> out = new java.util.ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            Matcher matcher = pattern.matcher(values.get(i));
            String actual = matcher.find() && matcher.groupCount() >= 1 ? matcher.group(1) : null;
            out.add(new AiRegexResponse.Match(values.get(i), expected.get(i), actual,
                    actual != null && actual.equals(expected.get(i))));
        }
        return out;
    }

    private static void assertAllPatternsVerified(AiRegexResponse response) {
        assertEquals("LOCAL", response.getSource());
        assertTrue(response.isOk());
        assertFalse(response.getPatterns().isEmpty());
        java.util.Set<Integer> covered = new java.util.TreeSet<>();
        for (AiRegexResponse.PatternSuggestion pattern : response.getPatterns()) {
            assertTrue(pattern.getMatches().stream().allMatch(AiRegexResponse.Match::isOk),
                    "every sample of the layout must match: " + pattern.getRegex());
            pattern.getMatches().forEach(m ->
                    assertEquals(m.getExpected(), m.getActual(), "extracted value must equal expected"));
            covered.addAll(pattern.getSampleIndexes());
        }
        assertTrue(response.getMatches().stream().allMatch(AiRegexResponse.Match::isOk));
        assertEquals(response.getMatches().size(), covered.size(), "every sample must be covered once");
    }

    @Test
    void rejectsPatternsThatCopyAValueFromTheSample() {
        List<AiRegexRequest.Sample> samples =
                request("69000008301 620422146738 10/11", "620422146738").getSamples();

        assertTrue(GfrAiRegexService.isSampleSpecific("(?<=69000008301 )(\\d{12})\\b", samples));
        assertTrue(GfrAiRegexService.isSampleSpecific("(620422146738)", samples));
        assertTrue(GfrAiRegexService.isSampleSpecific("(?<=\\Q69000008301 \\E)(\\d{12})", samples));
    }

    @Test
    void namesTheCopiedTokensSoTheRetryPromptCanDemandARewrite() {
        List<AiRegexRequest.Sample> samples = request(
                "Visa Local  069000008301 620418010729  PARIS XIX              PARIS          FR",
                "620418010729").getSamples();

        assertEquals(List.of("69000008301"),
                GfrAiRegexService.copiedTokens("(?<=69000008301 )(\\d{12})\\b", samples));
        assertEquals(List.of("Visa", "Local"),
                GfrAiRegexService.copiedTokens("(?<=Visa Local )(\\d{12})", samples));
        assertTrue(GfrAiRegexService.copiedTokens(
                "(?<![A-Za-z0-9])\\d+\\Q \\E0*(\\d{12})(?![A-Za-z0-9])", samples).isEmpty());
        assertTrue(GfrAiRegexService.copiedTokens(
                "(?i)\\bRRN\\b[^A-Za-z0-9]{0,6}0*(\\d{9})(?![A-Za-z0-9])", samples).isEmpty(),
                "generic reference labels are allowed anchors");
    }

    @Test
    void acceptsPatternsBuiltFromShapeSeparatorOrKeyword() {
        List<AiRegexRequest.Sample> samples =
                request("69000008301 620422146738 10/11", "620422146738").getSamples();

        assertEquals(false, GfrAiRegexService.isSampleSpecific("(?<![A-Za-z0-9])(\\d{12})(?![A-Za-z0-9])", samples));
        assertEquals(false, GfrAiRegexService.isSampleSpecific("(?<=\\Q - \\E)(\\d{12})(?![A-Za-z0-9])", samples));
        assertEquals(false, GfrAiRegexService.isSampleSpecific("(?i)\\brrn\\b[^A-Za-z0-9]{0,6}(\\d{12})", samples));
    }
}
