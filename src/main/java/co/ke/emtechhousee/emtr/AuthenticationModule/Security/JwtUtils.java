package co.ke.emtechhousee.emtr.AuthenticationModule.Security;

import co.ke.emtechhousee.emtr.Auth.Data.User.UserData;
import co.ke.emtechhousee.emtr.Auth.Otp.OtpService;
import co.ke.emtechhousee.emtr.Auth.exceptions.TokenValidationException;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Component
@Slf4j
@RequiredArgsConstructor
public class JwtUtils {
    private static final Logger logger = LoggerFactory.getLogger(JwtUtils.class);

    @Value("${users.app.jwtSecret}")
    private String jwtSecret;

    // token validity constants
//    private static final long ACCESS_TOKEN_VALIDITY_MS  = 30 * 1_000L;           //  30 Seconds - for testing
    public static final long REFRESH_TOKEN_VALIDITY_MS = 7 * 24 * 60 * 60 * 1_000L; //  7 days - infosec recommendation
    private static final long ACCESS_TOKEN_VALIDITY_MS  = 24 * 60 * 60 * 1_000L;           //  5 minutes - infosec recommendation

    @Value("${users.app.jwtExpirationMs}")
    private int jwtExpirationMs;
    private final OtpService otpService;

    public String generateJwtAccessToken(UserData userData, boolean otpAuthenticated) {
        Map<String, Object> headers = new HashMap<>();
        headers.put("otpAuthenticated", otpAuthenticated);

        long now = (new Date()).getTime();
        long exp = now + ACCESS_TOKEN_VALIDITY_MS;

        return Jwts.builder()
                .setSubject((userData.getEmail()))
                .setHeader(headers)
                .setIssuedAt(new Date())
                .setExpiration(new Date(exp))
                .signWith(SignatureAlgorithm.HS512, jwtSecret)
                .compact();
    }

    public String generateJwtRefreshToken(UserData userData) {
        Map<String, Object> headers = Map.of("otpAuthenticated", true);

        long now = (new Date()).getTime();
        long exp = now + REFRESH_TOKEN_VALIDITY_MS;

        return Jwts.builder()
                .setSubject((userData.getEmail()))
                .setHeader(headers)
                .setIssuedAt(new Date())
                .setExpiration(new Date(exp))
                .signWith(SignatureAlgorithm.HS512, jwtSecret)
                .compact();
    }

    public String getUserNameFromJwtToken(String token) {
        try {
            return Jwts.parser()
                    .setSigningKey(jwtSecret)
                    .parseClaimsJws(token)
                    .getBody()
                    .getSubject();
        } catch (ExpiredJwtException e) {
            return e.getClaims().getSubject();
        }
    }

    public Map<String, Object> getHeadersFromJwtToken(String token){
        return Jwts.parser().setSigningKey(jwtSecret).parseClaimsJws(token).getHeader();
    }

    public boolean validateJwtAccessToken(String authToken, String type) {
        try {
            if ("Access".equals(type)) {
                Jwts.parser().setSigningKey(jwtSecret).parseClaimsJws(authToken);
                return otpService.validateJwtToken(authToken, "Access");
            }
            else if ("Refresh".equals(type)) {
                Jwts.parser().setSigningKey(jwtSecret).parseClaimsJws(authToken);
                return otpService.validateJwtToken(authToken, "Refresh");
            }
        }catch (Exception e){
            if (e instanceof ExpiredJwtException){
                throw new TokenValidationException("Expired "+type+" token!!");
            }
            log.info("Token Validation Error {}",e.getMessage());
        }
        return false;
    }
}
