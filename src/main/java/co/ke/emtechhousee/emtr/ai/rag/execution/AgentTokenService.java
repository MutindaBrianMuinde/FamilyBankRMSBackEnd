package co.ke.emtechhousee.emtr.ai.rag.execution;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.Security.JwtUtils;
import co.ke.emtechhousee.emtr.Auth.Data.User.UserData;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.Optional;

/**
 * Keeps the agent's forwarded access token fresh across a long-lived STOMP session (Phase 6, auth
 * Option 3).
 *
 * <h3>Why this exists</h3>
 * The browser silently refreshes its access token every few minutes and the server rotates the
 * HttpOnly {@code accessToken} cookie, so the UI never goes stale. The agent, however, captures the
 * access token <b>once</b> at STOMP connect. On a long batch (or a session resumed after the token's
 * lifetime) that captured token expires, and every replayed tool call then 401s — even though the
 * user is still logged in. This service closes that gap.
 *
 * <h3>How it plugs into the existing auth (no structural changes)</h3>
 * It composes the <em>existing</em> auth primitives and mirrors what {@code UserService.refreshToken}
 * and {@code AuthTokenFilter} already do — it does not add new token semantics:
 * <ul>
 *   <li>If the captured access token still validates ({@link JwtUtils#validateJwtAccessToken}
 *       with type {@code "Access"}), it is returned unchanged.</li>
 *   <li>Otherwise, if the captured <b>refresh</b> token validates (type {@code "Refresh"}), a fresh
 *       access token is minted the exact same way the refresh endpoint does:
 *       {@code jwtUtils.generateJwtAccessToken(userService.getUserDetails(email).getUser(), true)}.</li>
 *   <li>Before minting, the same revoke/logout gate {@code AuthTokenFilter} applies is enforced:
 *       a token issued before {@code user.tokenRevokedAt}, or a user who is no longer logged in, is
 *       refused — so a logout immediately stops the agent too.</li>
 *   <li>If neither token is usable, {@code null} is returned and the caller fails closed (a genuine
 *       "please log in again").</li>
 * </ul>
 *
 * <p>No service account is ever used; the minted token is the user's own, derived from their own
 * refresh token, preserving the "always act as the requesting user" contract.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AgentTokenService {

    private final JwtUtils jwtUtils;
    private final UserService userService;
    private final UserRepository userRepository;

    /**
     * Resolve a currently-valid access token for the agent to forward, refreshing from the captured
     * refresh token if the captured access token has expired.
     *
     * @param auth the auth context captured at connect
     * @return a valid access token, or {@code null} if none can be obtained (caller must fail closed)
     */
    public String resolveValidAccessToken(AgentAuthContext auth) {
        if (auth == null) return null;

        // 1) Fast path: the captured access token is still valid.
        if (auth.hasToken() && isValid(auth.accessToken(), "Access")) {
            return auth.accessToken();
        }

        // 2) Mint a fresh one from the refresh token, if we have a valid one.
        if (!auth.hasRefreshToken() || !isValid(auth.refreshToken(), "Refresh")) {
            log.warn("[AGENT-TOKEN] Access token invalid/expired and no usable refresh token — failing closed");
            return null;
        }

        try {
            String email = jwtUtils.getUserNameFromJwtToken(auth.refreshToken());
            if (email == null || email.isBlank()) {
                log.warn("[AGENT-TOKEN] Could not read subject from refresh token — failing closed");
                return null;
            }

            // Enforce the same revoke/logout gate as AuthTokenFilter, keyed off the refresh token's iat.
            Optional<User> userOpt = userRepository.findByEmail(email);
            if (userOpt.isEmpty()) {
                log.warn("[AGENT-TOKEN] No user for refresh-token subject — failing closed");
                return null;
            }
            User user = userOpt.get();

            if (user.getIsLoggedIn() != null && user.getIsLoggedIn() == 0) {
                log.warn("[AGENT-TOKEN] User '{}' is logged out — refusing to mint agent token", email);
                return null;
            }
            if (user.getTokenRevokedAt() != null) {
                long revokedAtSeconds = user.getTokenRevokedAt().atZone(ZoneId.systemDefault()).toEpochSecond();
                long refreshIssuedAt = jwtUtils.getIssuedAtFromToken(auth.refreshToken());
                if (refreshIssuedAt < revokedAtSeconds) {
                    log.warn("[AGENT-TOKEN] Session revoked after this token was issued — refusing to mint");
                    return null;
                }
            }

            // Mint exactly as the refresh endpoint does (otpAuthenticated=true so AuthTokenFilter accepts it).
            UserData userData = userService.getUserDetails(email).getUser();
            String fresh = jwtUtils.generateJwtAccessToken(userData, true).token();
            log.info("[AGENT-TOKEN] Minted a fresh access token for '{}' from the captured refresh token", email);
            return fresh;
        } catch (Exception e) {
            log.warn("[AGENT-TOKEN] Failed to mint fresh access token: {}", e.getMessage());
            return null;
        }
    }

    private boolean isValid(String token, String type) {
        try {
            return token != null && !token.isBlank() && jwtUtils.validateJwtAccessToken(token, type);
        } catch (Exception e) {
            // validateJwtAccessToken throws on expiry — treat as invalid (expected path).
            return false;
        }
    }
}
