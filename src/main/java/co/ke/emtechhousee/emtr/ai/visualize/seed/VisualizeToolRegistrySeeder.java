package co.ke.emtechhousee.emtr.ai.visualize.seed;

import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CanvasGraph;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.CompositeToolRequest;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphEdge;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.GraphNode;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.InlineHttpConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.NodeSampleResponse;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.CompositeToolDtos.Position;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.HttpStatusMapping;
import co.ke.emtechhousee.emtr.ai.adminconfig.dto.ToolDefinitionDtos.RequestParameter;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ToolDefinition;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.CompositeToolService;
import co.ke.emtechhousee.emtr.ai.adminconfig.service.ToolDefinitionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Seeds the tool registry with <b>read-only GET</b> tools used by the VISUALIZE dashboard builder.
 *
 * <p><b>These are seeded as single-node composite tools</b>, not atomic tools. In this product there is
 * no separate "atomic vs composite" storage — every tool the user authors lives on the canvas and is
 * saved to the one composite-tool table, whether it has one node or many ("atomic" is merely the label
 * for a one-node graph). Seeding here as a {@code start → GET http → end} graph means these tools show up
 * in the same Tools list the user manages, can be opened/edited on the canvas, and are indexed +
 * executed by the exact same machinery as any hand-built tool.
 *
 * <p>Runs once per environment and is idempotent: a tool is upserted by its {@code compositeToolId} so
 * refinements to descriptions/samples land on restart while admin edits to other tools are untouched.
 * It also removes any legacy <i>atomic</i> rows this seeder created in a previous version (identified by
 * {@code createdBy == "visualize-seed"}) so the same ids don't appear twice in retrieval.
 *
 * <p>Every description is written for embedding-based retrieval: it states what the tool returns, the
 * available filters, the response-path hints, and an example request. Where we know the real response
 * body (users, roles, analytics) a captured <b>success sample</b> is attached to the HTTP node — the
 * Brain reads it to infer exact {@code dataMapping} dot-paths. Only GET endpoints are seeded (a dashboard
 * re-runs its bindings on every render, so it must never touch a write endpoint).
 */
@Component
@Slf4j
@RequiredArgsConstructor
@Order(Ordered.LOWEST_PRECEDENCE)
public class VisualizeToolRegistrySeeder implements ApplicationRunner {

    private final CompositeToolService compositeToolService;
    private final ToolDefinitionService toolDefinitionService;

    @Override
    public void run(ApplicationArguments args) {
        List<CompositeToolRequest> tools = tools();
        cleanupLegacyAtomicSeeds(tools);

        int created = 0, updated = 0;
        for (CompositeToolRequest tool : tools) {
            try {
                var existing = compositeToolService.getByCompositeToolId(tool.getCompositeToolId());
                if (existing.isPresent()) {
                    // Upsert: keep these seed-managed tools' descriptions/contracts/samples current as we
                    // refine them (so retrieval + dataMapping improve on restart). Re-indexes via the service.
                    compositeToolService.update(existing.get().getId(), tool);
                    updated++;
                } else {
                    compositeToolService.create(tool, "visualize-seed");
                    created++;
                    log.info("[visualize-seed] created GET tool '{}'", tool.getCompositeToolId());
                }
            } catch (Exception e) {
                log.warn("[visualize-seed] could not seed tool '{}': {}", tool.getCompositeToolId(), e.getMessage());
            }
        }
        if (created > 0 || updated > 0) {
            log.info("[visualize-seed] seeded read-only GET tools as composite (canvas) tools "
                    + "(created={}, updated={}). They are vector-indexed and visible in the Tools list; "
                    + "if VISUALIZE retrieval returns nothing, trigger a reindex "
                    + "(POST /api/v1/ai/composite-tools/reindex).", created, updated);
        }
    }

    /**
     * Remove rows created by an earlier version of this seeder that wrote to the <i>atomic</i> tool table.
     * Only deletes rows whose {@code createdBy} is this seeder — never a user-authored tool that happens
     * to share an id.
     */
    private void cleanupLegacyAtomicSeeds(List<CompositeToolRequest> tools) {
        for (CompositeToolRequest tool : tools) {
            try {
                toolDefinitionService.getByToolId(tool.getCompositeToolId())
                        .filter(dto -> "visualize-seed".equals(dto.getCreatedBy()))
                        .ifPresent(dto -> {
                            toolDefinitionService.delete(dto.getId());
                            log.info("[visualize-seed] removed legacy atomic seed '{}' (now seeded as a "
                                    + "composite tool)", tool.getCompositeToolId());
                        });
            } catch (Exception e) {
                log.warn("[visualize-seed] could not clean up legacy atomic seed '{}': {}",
                        tool.getCompositeToolId(), e.getMessage());
            }
        }
    }

    // ── Tool definitions ────────────────────────────────────────────────────────

    private List<CompositeToolRequest> tools() {
        return List.of(
                // ── Users ──────────────────────────────────────────────────────
                get("get_users", "List user accounts", "Users", "users,accounts,people,staff,logins,active,locked,deleted",
                        "/api/v1/users/all-accounts",
                        """
                        Returns a paginated list of system user accounts for user tables. Filters: \
                        'status' (Active | Inactive | Locked | Deleted), 'approvalStatus' (PENDING | \
                        APPROVED | REJECTED), 'searchTerm' (matches name/email). \
                        RESPONSE SHAPE (raw, not the ApiResponse envelope): \
                        { status, message, users: { content: [ { id, email, firstName, lastName, status, \
                        approvalStatus, username, creationDate, roles: { id, name } } ], totalElements, \
                        totalPages, number, size } }. \
                        For a data-table set dataMapping.rows = "users.content" with columns like username, \
                        email, status, approvalStatus. For a total count use "users.totalElements". \
                        Example: active users → status=Active; search → searchTerm=john.
                        """,
                        rawMapping(),
                        List.of(
                                param("status", "string", "Account status filter: Active | Locked | Deleted"),
                                param("approvalStatus", "string", "Approval workflow status: PENDING | APPROVED | REJECTED"),
                                param("searchTerm", "string", "Free-text search over user name/email"),
                                paramDefault("pageSize", "integer", "50", "Records per page"),
                                paramDefault("pageNumber", "integer", "0", "Zero-based page index")),
                        successSample("Two users", """
                                {
                                  "status": "success",
                                  "message": "Accounts retrieved",
                                  "users": {
                                    "content": [
                                      { "id": 1, "email": "jane@acme.co", "firstName": "Jane", "lastName": "Doe",
                                        "username": "jane", "status": "Active", "approvalStatus": "APPROVED",
                                        "creationDate": "2026-01-10", "roles": { "id": 2, "name": "Admin" } },
                                      { "id": 2, "email": "john@acme.co", "firstName": "John", "lastName": "Roe",
                                        "username": "john", "status": "Inactive", "approvalStatus": "APPROVED",
                                        "creationDate": "2026-02-01", "roles": { "id": 3, "name": "Analyst" } }
                                    ],
                                    "totalElements": 2, "totalPages": 1, "number": 0, "size": 50
                                  }
                                }""")),

                get("get_user_analytics", "User account analytics / status counts", "Users",
                        "users,analytics,counts,active,inactive,locked,deleted,status,breakdown,summary",
                        "/api/v1/users/analytics",
                        """
                        Returns aggregate user counts grouped by account status — ideal for 'active vs \
                        inactive users' KPI cards, a donut, or a status breakdown (use this rather than \
                        listing every user). Takes no parameters. \
                        RESPONSE SHAPE (raw JSON ARRAY, one element per status): \
                        [ { "status": "Active", "count": 2 }, { "status": "Inactive", "count": 2 } ]. \
                        The payload IS the array (root). To map it: for a DATA-TABLE set \
                        dataMapping.rows = "$" with columns status and count; for a DONUT set \
                        series = ["0.count","1.count"] and labels = ["0.status","1.status"]; for a \
                        KPI-CARD-ROW set each card valuePath = "0.count", "1.count", … and label = the \
                        matching status. Use one card/slice per array element.
                        """,
                        rawMapping(),
                        List.of(),
                        successSample("Status counts", """
                                [
                                  { "status": "Active", "count": 2 },
                                  { "status": "Inactive", "count": 2 },
                                  { "status": "Locked", "count": 1 }
                                ]""")),

                // ── Roles ──────────────────────────────────────────────────────
                get("get_roles", "List roles", "Roles", "roles,role,access,permissions groups,active roles,inactive roles",
                        "/api/v1/roles/all-roles",
                        """
                        Returns a paginated list of security roles for role tables and counts. Filters: \
                        'status' (1 = active, 0 = inactive), 'approvalStatus' (PENDING | APPROVED | \
                        REJECTED), 'searchTerm' (role name). \
                        RESPONSE SHAPE (raw, not the ApiResponse envelope): \
                        { status, message, roles: { content: [ { id, name, status, description, \
                        approvalStatus } ], totalElements, totalPages, number, size } }. \
                        For a data-table set dataMapping.rows = "roles.content" with columns like name, \
                        status, approvalStatus. For a total count use "roles.totalElements". \
                        Example: active roles → status=1.
                        """,
                        rawMapping(),
                        List.of(
                                param("status", "integer", "Role state: 1 = active, 0 = inactive"),
                                param("approvalStatus", "string", "Approval status: PENDING | APPROVED | REJECTED"),
                                param("searchTerm", "string", "Free-text search over role name"),
                                paramDefault("pageNumber", "integer", "0", "Zero-based page index"),
                                paramDefault("pageSize", "integer", "10", "Records per page")),
                        successSample("Two roles", """
                                {
                                  "status": "success",
                                  "message": "Roles retrieved",
                                  "roles": {
                                    "content": [
                                      { "id": 2, "name": "Admin", "status": 1, "description": "Full access",
                                        "approvalStatus": "APPROVED" },
                                      { "id": 3, "name": "Analyst", "status": 1, "description": "Read/report",
                                        "approvalStatus": "APPROVED" }
                                    ],
                                    "totalElements": 2, "totalPages": 1, "number": 0, "size": 10
                                  }
                                }""")),

                // ── Policies ───────────────────────────────────────────────────
                get("get_policies", "List / search access-control policies", "Policies",
                        "policies,policy,permissions,access control,roles,authorization",
                        "/api/v1/policies/search-policies",
                        """
                        Returns a paginated list of access-control policies (which permissions are granted). \
                        Use for policy tables and filtered breakdowns. Filters: 'policyName', 'moduleId', \
                        'permissionId', 'permissionCategory' (CONFIG | MODULE | ...), 'roleId', \
                        'policiesStatus', 'approvalStatus' (PENDING | APPROVED | REJECTED), \
                        'permissionSubCategory'. Response is the ApiResponse envelope — records live under \
                        'result'. Example: policies for a role → roleId=5.
                        """,
                        resultMapping(),
                        List.of(
                                param("policyName", "string", "Filter by policy name"),
                                param("moduleId", "integer", "Filter by module id"),
                                param("permissionId", "integer", "Filter by permission id"),
                                param("permissionCategory", "string", "Permission category: CONFIG | MODULE | ..."),
                                param("roleId", "integer", "Filter by role id"),
                                param("policiesStatus", "string", "Policy status filter"),
                                param("approvalStatus", "string", "Approval status: PENDING | APPROVED | REJECTED"),
                                param("permissionSubCategory", "string", "Permission sub-category filter"),
                                paramDefault("pageSize", "integer", "50", "Records per page"),
                                paramDefault("pageNumber", "integer", "0", "Zero-based page index")),
                        null),

                get("get_policy_status_counts", "Policy status counts / analytics", "Policies",
                        "policies,analytics,counts,status,breakdown,summary,approval",
                        "/api/v1/policies/get-polies-status-count",
                        """
                        Returns aggregate counts of policies grouped by status (policy status analytics). \
                        Ideal for KPI cards and a donut of policy status distribution. Takes no parameters. \
                        ApiResponse envelope — the counts live under 'result'.
                        """,
                        resultMapping(),
                        List.of(),
                        null),

                // ── Subsidiary ─────────────────────────────────────────────────
                get("get_subsidiaries", "List subsidiaries / entities", "Subsidiary",
                        "subsidiary,subsidiaries,entity,entities,company,branch of business",
                        "/api/v1/subsidiary-config/getAll",
                        """
                        Returns a paginated list of configured subsidiaries (business entities). Use for \
                        subsidiary tables and counts. Supports paging/sorting via 'page', 'size', 'sortBy', \
                        'direction'. ApiResponse paged envelope — the records array is at 'result.data' and \
                        the total is at 'result.totalItems'. Example: first page → page=0, size=10.
                        """,
                        resultMapping(),
                        pagingParams(),
                        null),

                // ── Module Types ───────────────────────────────────────────────
                get("get_module_types", "List reconciliation module types", "Module Types",
                        "module types,modules,reconciliation modules,recon type,module configuration",
                        "/api/v1/module-type/getAll",
                        """
                        Returns a paginated list of reconciliation module types (the configured recon \
                        modules). Use for module tables, counts, and breakdowns by recon type. Filters: \
                        'reconType' (the reconciliation type), 'policyIds' (restrict to modules under given \
                        policies). Paging/sorting via 'page', 'size', 'sortBy', 'direction'. ApiResponse \
                        paged envelope — records at 'result.data', total at 'result.totalItems'.
                        """,
                        resultMapping(),
                        concat(pagingParams(), List.of(
                                param("reconType", "string", "Filter by reconciliation type"),
                                param("policyIds", "string", "Comma-separated policy ids to restrict modules"))),
                        null),

                // ── GL Maintenance ─────────────────────────────────────────────
                get("get_gl_maintenance", "List GL maintenance accounts", "GL Maintenance",
                        "gl,general ledger,gl maintenance,accounts,ledger accounts,chart of accounts",
                        "/api/v1/gl-maintenance/paginated",
                        """
                        Returns a paginated list of GL (general ledger) maintenance accounts. Use for GL \
                        account tables and counts. Paging/sorting via 'page', 'size', 'sortBy', 'direction'. \
                        ApiResponse paged envelope — records at 'result.data', total at 'result.totalItems'. \
                        Example: first 20 → page=0, size=20.
                        """,
                        resultMapping(),
                        pagingParams(),
                        null),

                // ── File Configs ───────────────────────────────────────────────
                get("get_file_configs", "List file configurations", "File Configs",
                        "file config,file configuration,file format,parsing config,file layout",
                        "/api/v1/file-configs",
                        """
                        Returns a paginated list of file configurations (how source files are parsed/mapped). \
                        Use for file-config tables and counts. Paging/sorting via 'page', 'size', 'sortBy', \
                        'direction'. ApiResponse paged envelope — records at 'result.data', total at \
                        'result.totalItems'.
                        """,
                        resultMapping(),
                        pagingParams(),
                        null),

                // ── File Sources ───────────────────────────────────────────────
                get("get_file_sources", "List file source locations", "File Sources",
                        "file source,source location,sftp,file origin,ingestion source,where files come from",
                        "/api/v1/source-locations",
                        """
                        Returns a paginated list of file source locations (where recon files are fetched \
                        from — SFTP/API/paths). Use for source-location tables and counts. Paging/sorting \
                        via 'page', 'size', 'sortBy', 'direction'. ApiResponse paged envelope — records at \
                        'result.data', total at 'result.totalItems'.
                        """,
                        resultMapping(),
                        pagingParams(),
                        null));
    }

    // ── Builders ─────────────────────────────────────────────────────────────

    /**
     * Build a one-node composite tool: {@code start → GET http → end}. The single HTTP node carries the
     * endpoint, parameters, status mapping and (optionally) a captured success sample — the same shape the
     * canvas would produce for a trivial single-step tool.
     */
    private CompositeToolRequest get(String toolId, String name, String category, String tags,
                                     String endpoint, String description,
                                     HttpStatusMapping mapping, List<RequestParameter> params,
                                     NodeSampleResponse sample) {
        InlineHttpConfig http = InlineHttpConfig.builder()
                .httpMethod(ToolDefinition.HttpMethod.GET)
                .endpoint(endpoint)
                .requestParameters(params)
                .httpStatusMapping(mapping)
                .sampleResponses(sample == null ? List.of() : List.of(sample))
                .build();

        GraphNode start = GraphNode.builder()
                .id("start").type("start").label("Start")
                .position(Position.builder().x(80).y(200).build())
                .build();
        GraphNode httpNode = GraphNode.builder()
                .id("http1").type("http").label(name)
                .httpMode("inline").http(http)
                .position(Position.builder().x(340).y(200).build())
                .build();
        GraphNode end = GraphNode.builder()
                .id("end").type("end").label("End")
                .position(Position.builder().x(600).y(200).build())
                .build();

        GraphEdge e1 = GraphEdge.builder()
                .id("e1").sourceNodeId("start").targetNodeId("http1").type("success").build();
        GraphEdge e2 = GraphEdge.builder()
                .id("e2").sourceNodeId("http1").targetNodeId("end").type("success").build();

        CanvasGraph graph = CanvasGraph.builder()
                .nodes(List.of(start, httpNode, end))
                .edges(List.of(e1, e2))
                .build();

        return CompositeToolRequest.builder()
                .compositeToolId(toolId)
                .name(name)
                .description(description.strip())
                .category(category)
                .tags(tags)
                .graph(graph)
                .enabled(true)
                .build();
    }

    private NodeSampleResponse successSample(String label, String body) {
        return NodeSampleResponse.builder()
                .category("success")
                .httpStatus(200)
                .label(label)
                .body(body)
                .capturedBy("manual")
                .build();
    }

    /** Standard app ApiResponse envelope: payload lives under "result". */
    private HttpStatusMapping resultMapping() {
        return HttpStatusMapping.builder()
                .successCodes(List.of(200))
                .messageField("message")
                .dataField("result")
                .build();
    }

    /** Raw/unwrapped response: no envelope — paths are relative to the root. */
    private HttpStatusMapping rawMapping() {
        return HttpStatusMapping.builder()
                .successCodes(List.of(200))
                .build();
    }

    private List<RequestParameter> pagingParams() {
        return List.of(
                paramDefault("page", "integer", "0", "Zero-based page index"),
                paramDefault("size", "integer", "10", "Records per page"),
                paramDefault("sortBy", "string", "id", "Field to sort by"),
                paramDefault("direction", "string", "asc", "Sort direction: asc | desc"));
    }

    private RequestParameter param(String name, String type, String description) {
        return RequestParameter.builder().name(name).type(type).required(false).description(description).build();
    }

    private RequestParameter paramDefault(String name, String type, String defaultValue, String description) {
        return RequestParameter.builder()
                .name(name).type(type).required(false).defaultValue(defaultValue).description(description).build();
    }

    private <T> List<T> concat(List<T> a, List<T> b) {
        return java.util.stream.Stream.concat(a.stream(), b.stream()).toList();
    }
}
