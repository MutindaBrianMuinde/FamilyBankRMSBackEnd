package co.ke.emtechhousee.emtr.Auth.AuthenticationModule.Security;

import co.ke.emtechhousee.emtr.Auth.Data.User.UserData;
import co.ke.emtechhousee.emtr.Auth.Otp.OtpService;
import co.ke.emtechhousee.emtr.Auth.User.Request.JwtResponse;
import co.ke.emtechhousee.emtr.Auth.exceptions.TokenValidationException;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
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

    @Value("${jwt.jwtSecret}")
    private String jwtSecret;
    @Value("${jwt.refreshTokenDays}")
    private long refreshTokenValidity;
    @Value("${jwt.jwtExpirationMinutes}")
    private int jwtExpirationMs;
    @Value("${jwt.jwtExpirationMinutes}")
    private int otpExpiryInMinutes;
    private final OtpService otpService;

    public JwtResponse generateJwtAccessToken(UserData userData, boolean otpAuthenticated) {
        Map<String, Object> headers = new HashMap<>();
        headers.put("otpAuthenticated", otpAuthenticated);

        long now = (new Date()).getTime();
        long exp = now + (long) jwtExpirationMs * 60 * 1000;
        Date iat = new Date();
        Date expAt = new Date(exp);
        var token = Jwts.builder()
                .setSubject((userData.getEmail()))
                .setHeader(headers)
                .setIssuedAt(iat)
                .setExpiration(expAt)
                .claim("type", "access_token")
                .claim("ROLE", userData.getRoles().getName())
                .signWith(SignatureAlgorithm.HS512, jwtSecret)
                .compact();
        return new JwtResponse(token, iat.toString(), expAt.toString());
    }

    public JwtResponse generateJwtOTPAccessToken(UserData userData, boolean otpAuthenticated) {
        Map<String, Object> headers = new HashMap<>();
        headers.put("otpAuthenticated", otpAuthenticated);

        long now = (new Date()).getTime();
        long exp = now + (long) jwtExpirationMs * 60 * 1000;
        Date iat = new Date();
        Date expAt = new Date(exp);
        var token= Jwts.builder()
                .setSubject((userData.getEmail()))
                .setHeader(headers)
                .setIssuedAt(iat)
                .setExpiration(expAt)
                .claim("type", "OTP_access_token")
                .claim("ROLE", userData.getRoles().getName())
                .signWith(SignatureAlgorithm.HS512, jwtSecret)
                .compact();
        return new JwtResponse(token, iat.toString(), expAt.toString());

    }


    public String generateJwtRefreshToken(UserData userData) {
        Map<String, Object> headers = Map.of("otpAuthenticated", true);

        long now = (new Date()).getTime();
        long exp = now + refreshTokenValidity * 24 * 60 * 60 * 1000;

        return Jwts.builder()
                .setSubject((userData.getEmail()))
                .setHeader(headers)
                .setIssuedAt(new Date())
                .setExpiration(new Date(exp))
                .signWith(SignatureAlgorithm.HS512, jwtSecret)
                .claim("type", "refresh_token")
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

    public Map<String, Object> getHeadersFromJwtToken(String token) {
        return Jwts.parser().setSigningKey(jwtSecret).parseClaimsJws(token).getHeader();
    }

    public boolean validateJwtAccessToken(String authToken, String type) {
        try {

            if ("Access".equals(type)) {
                Jwts.parser().setSigningKey(jwtSecret).parseClaimsJws(authToken);
                return otpService.validateJwtToken(authToken, "Access");
            } else if ("Refresh".equals(type)) {
                Jwts.parser().setSigningKey(jwtSecret).parseClaimsJws(authToken);
                return otpService.validateJwtToken(authToken, "Refresh");
            } else if ("OTP_access".equals(type)) {
                Jwts.parser().setSigningKey(jwtSecret).parseClaimsJws(authToken);
                return otpService.validateJwtToken(authToken, "OTP_access");
            }

        } catch (Exception e) {
            if (e instanceof ExpiredJwtException) {
                throw new TokenValidationException("Expired " + type + " token!!");
            }
            log.info("Token Validation Error {}", e.getMessage());
        }
        return false;
    }

    public String getValueFromCookie(HttpServletRequest request, String cookieName) {
        if (request.getCookies() == null)
            return null;

        for (Cookie cookie : request.getCookies()) {
            if (cookieName.equals(cookie.getName())) {
                String value = cookie.getValue();

                return value;
            }
        }
        return null;
    }

    public long getIssuedAtFromToken(String token) {
        try {
            Date issuedAt = Jwts.parser()
                    .setSigningKey(jwtSecret)
                    .parseClaimsJws(token)
                    .getBody()
                    .getIssuedAt();
            return issuedAt.getTime() / 1000L;   // convert to seconds
        } catch (ExpiredJwtException e) {
            Date issuedAt = e.getClaims().getIssuedAt();
            return issuedAt != null ? issuedAt.getTime() / 1000L : 0;
        } catch (Exception e) {
            log.error("Failed to extract issuedAt from token: {}", e.getMessage());
            throw new TokenValidationException("Unable to read token issued time");
        }
    }


}
