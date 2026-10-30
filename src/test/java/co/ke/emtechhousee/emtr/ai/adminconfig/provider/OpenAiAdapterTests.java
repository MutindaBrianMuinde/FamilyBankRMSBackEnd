package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies base-URL normalization so Spring AI's appended "/v1/chat/completions"
 * path does not double up (the cause of the HTTP 404 on test-connection).
 */
class OpenAiAdapterTests {

    @Test
    void stripsTrailingV1ForOpenAi() {
        assertEquals("https://api.openai.com",
                OpenAiAdapter.normalizeBaseUrl("https://api.openai.com/v1"));
    }

    @Test
    void stripsTrailingV1WithSlash() {
        assertEquals("https://api.openai.com",
                OpenAiAdapter.normalizeBaseUrl("https://api.openai.com/v1/"));
    }

    @Test
    void leavesHostRootUntouched() {
        assertEquals("https://api.openai.com",
                OpenAiAdapter.normalizeBaseUrl("https://api.openai.com"));
    }

    @Test
    void stripsV1ForCompatibleServer() {
        assertEquals("http://localhost:8000",
                OpenAiAdapter.normalizeBaseUrl("http://localhost:8000/v1"));
    }

    @Test
    void trimsWhitespaceAndTrailingSlashes() {
        assertEquals("http://localhost:1234",
                OpenAiAdapter.normalizeBaseUrl("  http://localhost:1234/v1///  "));
    }

    @Test
    void caseInsensitiveV1() {
        assertEquals("https://api.openai.com",
                OpenAiAdapter.normalizeBaseUrl("https://api.openai.com/V1"));
    }
}
