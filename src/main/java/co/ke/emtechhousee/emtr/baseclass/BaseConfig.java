package co.ke.emtechhousee.emtr.baseclass;


import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class BaseConfig {
    @Value("${production}")
    private boolean production;
    @Value("${samesite}")
    private String samesite;
    protected void setCookies(HttpServletResponse response,String name,String value,Integer ageInSeconds) {
        ResponseCookie cookie = ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(production)
                .sameSite(samesite)
                .path("/")
                .maxAge(ageInSeconds)
                .build();
        response.addHeader("Set-Cookie", cookie.toString());


    }
    protected void clearAllCookies(HttpServletRequest request, HttpServletResponse response) {
        if (request.getCookies() == null) return;

        for (Cookie cookie : request.getCookies()) {
            Cookie newCookie = new Cookie(cookie.getName(), null);
            newCookie.setPath("/");
            newCookie.setMaxAge(0);
            newCookie.setHttpOnly(true);
            response.addCookie(newCookie);
        }
    }
    protected String setDeviceId() {

//        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
//       var atr=  attributes != null ? attributes.getRequest().getHeader("User-Agent"): "";
//       atr.substring(0,atr.indexOf(";"));

         return UUID.randomUUID().toString();
    }

//    protected String getCookieValue(HttpServletRequest request, String name) {
//        if (request.getCookies() != null) {
//            for (Cookie cookie : request.getCookies()) {
//                if (name.equals(cookie.getName())) {
//                    return cookie.getValue();
//                }
//            }
//        }
//        return null;
//    }


    protected String getCurrentEmail() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
