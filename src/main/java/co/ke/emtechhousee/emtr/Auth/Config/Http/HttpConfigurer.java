package co.ke.emtechhousee.emtr.Auth.Config.Http;

import co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers.ConfigurationHTTPFilters;
import co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers.GFRHttpFilters;
import co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers.GeneralHttpFilters;
import co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers.UserRolesHttpFilters;
import co.ke.emtechhousee.emtr.Auth.Config.cors.CorsProperties;
import co.ke.emtechhousee.emtr.AuthenticationModule.Security.AuthTokenFilter;
import co.ke.emtechhousee.emtr.contextbasedauthorization.matcher.PolicyMatchers;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.view.InternalResourceViewResolver;

import java.time.OffsetDateTime;
import java.util.List;


@Configuration
@EnableWebSecurity
//@EnableWebMvc
@RequiredArgsConstructor
public class HttpConfigurer {

    private final AuthenticationManager authenticationManager;
    private final PolicyMatchers p;


    private final CorsProperties corsProperties;

    @Bean
    @Primary
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthTokenFilter authenticationJwtTokenFilter() {
        return new AuthTokenFilter();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
//
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .exceptionHandling(ex -> ex
                        .accessDeniedHandler((request, response, denied) -> {
                            response.setStatus(HttpStatus.FORBIDDEN.value());
                            response.setContentType("application/json");
                            response.getWriter().write(
                                    "{\"timestamp\":\"" + OffsetDateTime.now() + "\"," +
                                            "\"status\":403," +
                                            "\"message\":\"" + denied.getMessage() + "\"," +
                                            "\"errorCode\":\"ACCESS_DENIED\"}"
                            );
                        })
                )
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp
                                .policyDirectives("default-src 'self'; " +
                                                  "script-src 'self'; " +
                                                  "style-src 'self' 'unsafe-inline'; " +
                                                  "img-src 'self' data:; " +
                                                  "font-src 'self'; " +
                                                  "object-src 'none'; " +
                                                  "frame-ancestors 'none';")
                        )
                )
//                .with(new UserRolesHttpFilters(p), Customizer.withDefaults())
//                .with(new GFRHttpFilters(p), Customizer.withDefaults())
//                .with(new ConfigurationHTTPFilters(p), Customizer.withDefaults())
                .with(new GeneralHttpFilters(p), Customizer.withDefaults())
                .authorizeHttpRequests((auth) -> auth
                        // PERMIT ALL OPTIONS REQUEST
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
//                        .requestMatchers(HttpMethod.GET, "/api/v1/outstanding-items/all-paginated").permitAll()
//                        .requestMatchers(HttpMethod.GET, "/api/v1/outstanding-items/all-unpaginated").permitAll()
                        .requestMatchers(HttpMethod.GET, "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/api/v1/authentication/**").permitAll()
//                        .requestMatchers("/api/v1/audit/get-by-date").permitAll()
//                                .anyRequest().authenticated()

                        //RECON FILES MANAGEMENT
//                        .requestMatchers("/api/v1/file-management/all-by-date", "/api/v1/file-management/all-by-date-and-recon-type").hasAuthority("VIEW_FILE_RECORDS")

                )
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .authenticationManager(authenticationManager)
                .addFilterBefore(authenticationJwtTokenFilter(), UsernamePasswordAuthenticationFilter.class);

//                .securityContext(securityCont->
//                        securityCont.securityContextRepository(securityContextRepository));
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of("*"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }


    @Bean
    public InternalResourceViewResolver defaultViewResolver() {
        return new InternalResourceViewResolver();
    }
}
