package co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers;

import co.ke.emtechhousee.emtr.contextbasedauthorization.matcher.PolicyMatchers;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
@Slf4j
public class GFRHttpFilters extends AbstractHttpConfigurer<GFRHttpFilters, HttpSecurity> {

//    private final PolicyMatchers p;

//    public GFRHttpFilters(PolicyMatchers p) {
//        this.p = p;
//    }
//
//    @Override
//    public void init(HttpSecurity http) throws Exception {
//        http.authorizeHttpRequests(auth -> auth
//
//                .requestMatchers(HttpMethod.GET,    "/api/v1/gfr/all")
//                .access(p.policy("VIEW_GFR"))
//                .requestMatchers(HttpMethod.POST,   "/api/v1/gfr/add")
//                .access(p.policy("ADD_GFR"))
//                .requestMatchers(HttpMethod.PUT,    "/api/v1/gfr/update/{id}")
//                .access(p.policy("UPDATE_GFR"))
//                .requestMatchers(HttpMethod.DELETE, "/api/v1/gfr/{id}")
//                .access(p.policy("DELETE_GFR"))
//        );
//    }
}

