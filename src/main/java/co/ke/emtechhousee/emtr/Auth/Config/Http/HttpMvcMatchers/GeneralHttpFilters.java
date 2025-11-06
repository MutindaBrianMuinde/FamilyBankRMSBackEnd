package co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;

public class GeneralHttpFilters extends AbstractHttpConfigurer<GeneralHttpFilters, HttpSecurity> {
    @Override
    public void init(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/subsidiary-config/**").permitAll()
                        .requestMatchers("/api/v1/gl-maintenance/**").permitAll()
                        .requestMatchers("/api/v1/currencies/**").permitAll()
                        .requestMatchers("/api/v1/module-type/**").permitAll()

                );
    }
}
