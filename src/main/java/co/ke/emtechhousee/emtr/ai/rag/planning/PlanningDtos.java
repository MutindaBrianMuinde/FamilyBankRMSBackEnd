package co.ke.emtechhousee.emtr.ai.rag.planning;

import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * DTOs for the Planning stage (Phase 5).
 *
 * <p>Once the router classifies a message as {@code action}, the Brain LLM produces a
 * <b>plan only</b> — it never executes a tool. The plan is surfaced to the user for explicit
 * confirmation before Phase 6 execution. If the model reports {@code missingInfo}, a clarifying
 * question is asked instead of rendering a confirmable plan.
 */
public final class PlanningDtos {

    private PlanningDtos() {}

    /**
     * A single planned step. Mirrors the plan schema in the spec:
     * {@code {"tool": "...", "parameters": {...}, "why": "..."}}.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanStep {
        /** The tool/composite-tool id the planner intends to invoke. */
        private String tool;
        /** Proposed parameters for the tool (plan-time; not executed). */
        private Map<String, Object> parameters;
        /** Short natural-language rationale for this step. */
        private String why;
    }

    /**
     * The strict JSON the Brain LLM must return:
     * <pre>
     * {
     *   "summary": "...",
     *   "steps": [ {"tool":"...", "parameters":{...}, "why":"..."} ],
     *   "missing_info": ["..."]
     * }
     * </pre>
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToolPlan {
        /** Plain-language explanation of what will be done, for the user to approve. */
        private String summary;
        /** Ordered steps. */
        private List<PlanStep> steps;
        /** Anything the planner needs from the user before it can plan. Non-empty ⇒ clarify. */
        @JsonProperty("missing_info")
        private List<String> missingInfo;
    }

    /** A retrieved tool candidate handed to the planner (from the retrieval index). */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanToolCandidate {
        private String toolId;
        private String toolType;   // atomic | composite
        private String name;
        private String description;
        private double score;
    }

    /** Outcome of a planning attempt. Exactly one of {@code plan}/{@code clarifyingQuestion} is meaningful. */
    public enum PlanOutcome { PLAN, CLARIFY, NO_TOOLS, ERROR }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanResult {
        private PlanOutcome outcome;
        /** Present when outcome == PLAN. */
        private ToolPlan plan;
        /** The candidates that were considered (for transparency/logging/UI). */
        private List<PlanToolCandidate> candidates;
        /** Present when outcome == CLARIFY (from missing_info or low/medium confidence). */
        private String clarifyingQuestion;
        /** Present when outcome == ERROR. */
        private String error;

        public static PlanResult clarify(String question, List<PlanToolCandidate> candidates) {
            return PlanResult.builder().outcome(PlanOutcome.CLARIFY)
                    .clarifyingQuestion(question).candidates(candidates).build();
        }

        public static PlanResult noTools(String question) {
            return PlanResult.builder().outcome(PlanOutcome.NO_TOOLS)
                    .clarifyingQuestion(question).build();
        }

        public static PlanResult error(String error) {
            return PlanResult.builder().outcome(PlanOutcome.ERROR).error(error).build();
        }
    }
}
