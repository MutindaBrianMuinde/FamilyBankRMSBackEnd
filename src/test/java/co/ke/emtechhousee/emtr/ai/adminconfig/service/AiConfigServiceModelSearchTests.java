package co.ke.emtechhousee.emtr.ai.adminconfig.service;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.AiConfigDtos.ModelSearchResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the pure model-matching logic used by the live model-search endpoint.
 * No I/O — exercises {@link AiConfigService#matchModels(List, String)} directly.
 */
class AiConfigServiceModelSearchTests {

    private static final List<String> MODELS = List.of(
            "gpt-4o", "gpt-4o-mini", "gpt-4.1", "text-embedding-3-small", "o1-preview");

    @Test
    void exactMatchIsCaseInsensitiveAndReturnsCanonicalId() {
        ModelSearchResult r = AiConfigService.matchModels(MODELS, "GPT-4O");
        assertTrue(r.supported());
        assertTrue(r.exists());
        assertEquals("gpt-4o", r.matchedModel());
    }

    @Test
    void substringProducesSuggestionsWithoutExact() {
        ModelSearchResult r = AiConfigService.matchModels(MODELS, "gpt-4");
        assertTrue(r.supported());
        assertFalse(r.exists());
        assertTrue(r.suggestions().contains("gpt-4o"));
        assertTrue(r.suggestions().contains("gpt-4o-mini"));
        assertTrue(r.suggestions().contains("gpt-4.1"));
    }

    @Test
    void noMatchYieldsEmptySuggestions() {
        ModelSearchResult r = AiConfigService.matchModels(MODELS, "llama3");
        assertTrue(r.supported());
        assertFalse(r.exists());
        assertTrue(r.suggestions().isEmpty());
    }

    @Test
    void embeddingExactMatch() {
        ModelSearchResult r = AiConfigService.matchModels(MODELS, "text-embedding-3-small");
        assertTrue(r.exists());
        assertEquals("text-embedding-3-small", r.matchedModel());
    }

    @Test
    void suggestionsCappedAtEight() {
        List<String> many = List.of(
                "m-1", "m-2", "m-3", "m-4", "m-5", "m-6", "m-7", "m-8", "m-9", "m-10");
        ModelSearchResult r = AiConfigService.matchModels(many, "m-");
        assertTrue(r.suggestions().size() <= 8);
    }
}
