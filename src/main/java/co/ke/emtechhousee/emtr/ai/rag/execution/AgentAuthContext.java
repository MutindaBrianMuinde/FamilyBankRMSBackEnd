package co.ke.emtechhousee.emtr.ai.rag.execution;

/**
 * The forwardable auth context captured at WebSocket/STOMP connect time (Phase 6).
 *
 * <p>The agent chat travels over STOMP, where there is no {@link jakarta.servlet.http.HttpServletRequest}
 * at message-handling time. To keep the system's "always act as the requesting user, never a service
 * account" contract, we capture the caller's credentials during the SockJS handshake / STOMP CONNECT
 * and stash this immutable value in the STOMP session attributes. When the execution engine calls a
 * tool endpoint it rebuilds the exact same headers the {@code AuthTokenFilter} expects:
 *
 * <ul>
 *   <li>the {@code accessToken} cookie (JWT) — captured from the handshake HTTP request cookie</li>
 *   <li>the {@code x-user-id} header — the authenticated user's id (validated against the JWT)</li>
 *   <li>the {@code entityId} header — the tenant/entity scope</li>
 * </ul>
 *
 * <p>None of these are secrets we generate; they are the user's own session token replayed on a
 * server-to-self call, exactly as {@code CompositeToolTestRunner} does from an HTTP request.
 *
 * @param accessToken the raw JWT value from the {@code accessToken} cookie (no "Bearer " prefix), or null
 * @param refreshToken the raw JWT value from the {@code refreshToken} cookie, used to mint a fresh
 *                     access token when the captured one has expired mid-session (no "Bearer " prefix), or null
 * @param xUserId     the authenticated user id, or null
 * @param entityId    the entity/tenant id, or null
 */
public record AgentAuthContext(String accessToken, String refreshToken, String xUserId, String entityId) {

    /** STOMP session-attribute key under which this context is stored at CONNECT time. */
    public static final String SESSION_KEY = "agentAuthContext";

    /** True when we have at least an access token to forward — otherwise execution can't act as the user. */
    public boolean hasToken() {
        return accessToken != null && !accessToken.isBlank();
    }

    /** True when a refresh token is available to mint a fresh access token if the current one expired. */
    public boolean hasRefreshToken() {
        return refreshToken != null && !refreshToken.isBlank();
    }

    /** Return a copy with a replaced access token (e.g. after a mid-session refresh). */
    public AgentAuthContext withAccessToken(String newAccessToken) {
        return new AgentAuthContext(newAccessToken, refreshToken, xUserId, entityId);
    }
}
