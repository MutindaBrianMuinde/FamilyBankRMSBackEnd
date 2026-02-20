package co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;

public class GFRHttpFilters extends AbstractHttpConfigurer<GFRHttpFilters, HttpSecurity> {
    @Override
    public void init(HttpSecurity http) throws Exception {
//        http.authorizeHttpRequests(auth -> auth
//                .requestMatchers("/api/v1/gfr/**").permitAll()
//        );
    }
}
