package co.ke.emtechhousee.emtr.ai.visualize.controller;

import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.ai.visualize.catalogue.ComponentCatalogue;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Exposes the static widget component catalogue used by the {@code VISUALIZE} flow.
 *
 * <p>Base path {@code /api/v1/ai/component-catalogue}. The catalogue primarily feeds the Brain LLM
 * (injected into its prompt by {@code VisualizeService}); this read-only endpoint makes it inspectable
 * by the admin UI. Any authenticated user may read it (no explicit policy — falls through to
 * {@code anyRequest().authenticated()} in {@code GeneralHttpFilters}).
 */
@RestController
@RequestMapping("/api/v1/ai/component-catalogue")
@Slf4j
public class ComponentCatalogueController {

    @GetMapping
    public ResponseEntity<ApiResponse<List<ComponentCatalogue.Entry>>> list() {
        return ResponseEntity.ok(
                ResponseBuilder.success(ComponentCatalogue.all(), "Component catalogue loaded"));
    }
}
