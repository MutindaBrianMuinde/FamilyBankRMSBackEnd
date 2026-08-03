package co.ke.emtechhousee.emtr.Auth.Utilities;

import co.ke.emtechhousee.emtr.Auth.Data.User.UserData;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Component
public class JWTUtil {

    @Value("${jwt.jwtSecret}")
    private String secret;

//    @Value("${jwt.jwtExpirationMinutes}")
//    private String expirationTime;

    private Key key;

    @PostConstruct
    public void init() {
        this.key = Keys.hmacShaKeyFor(secret.getBytes());
    }

    public Claims getAllClaimsFromToken(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token).getBody();
    }

    public String getEmailFromToken(String token) {
        return getAllClaimsFromToken(token).getSubject();
    }
    public Date getExpirationDateFromToken(String token) {
        return getAllClaimsFromToken(token).getExpiration();
    }

    private Boolean isTokenExpired(String token) {
        final Date expiration = getExpirationDateFromToken(token);
        return expiration.before(new Date());
    }

//    public String generateToken(UserData user) {
//        Map<String, Object> claims = new HashMap<>();
//        claims.put("role", user.getRoles());
//        return doGenerateToken(user.getEmail());
//    }
//
//    private String doGenerateToken(String username) {
//        Long expirationTimeLong = Long.parseLong(expirationTime); //in second
//        final Date createdDate = new Date();
//        final Date expirationDate = new Date(createdDate.getTime() + expirationTimeLong *60*60*60);
//
//        return Jwts.builder()
//                .setSubject(username)
//                .setIssuedAt(createdDate)
//                .setExpiration(expirationDate)
//                .signWith(Keys.hmacShaKeyFor(secret.getBytes()))
//                .compact();
//    }

    public Boolean validateToken(String token) {
        return !isTokenExpired(token);
    }

}
