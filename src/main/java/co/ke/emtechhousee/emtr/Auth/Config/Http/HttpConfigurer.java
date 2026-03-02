package co.ke.emtechhousee.emtr.Auth.Config.Http;

import co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers.ConfigurationHTTPFilters;
import co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers.GFRHttpFilters;
import co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers.GeneralHttpFilters;
import co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers.UserRolesHttpFilters;
import co.ke.emtechhousee.emtr.Auth.Config.cors.CorsProperties;
import co.ke.emtechhousee.emtr.AuthenticationModule.Security.AuthTokenFilter;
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

import java.util.List;


@Configuration
@EnableWebSecurity
@EnableWebMvc
@RequiredArgsConstructor
public class HttpConfigurer {

    private final AuthenticationManager authenticationManager;

//    private final SecurityContextRepository securityContextRepository;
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
//                .exceptionHandling((exception) -> exception
//                        .authenticationEntryPoint(((request, response, authException) -> {
//                            response.setHeader("Access-Control-Allow-Origin", "*");
//                            response.sendError(HttpStatus.BAD_REQUEST.value(), "Authorization failure. Kindly ensure that your session has not expired.");
//                        }
//                        ))
//                        .accessDeniedHandler(((request, response, accessDeniedException) -> {
//                            response.setHeader("Access-Control-Allow-Origin", "*");
//                            response.sendError(HttpStatus.BAD_REQUEST.value(), "Access denied for the requested resource. Contact your system admin.");
//                        })))
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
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
                .with(new UserRolesHttpFilters(), Customizer.withDefaults())
                .with(new GFRHttpFilters(), Customizer.withDefaults())
                .with(new ConfigurationHTTPFilters(), Customizer.withDefaults())
                .with(new GeneralHttpFilters(), Customizer.withDefaults())
                .authorizeHttpRequests((auth) -> auth
                        // PERMIT ALL OPTIONS REQUEST
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
//                        .requestMatchers(HttpMethod.GET, "/api/v1/outstanding-items/all-paginated").permitAll()
//                        .requestMatchers(HttpMethod.GET, "/api/v1/outstanding-items/all-unpaginated").permitAll()
                        .requestMatchers(HttpMethod.GET, "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/api/v1/authentication/**").permitAll()
//                        .requestMatchers("/api/v1/audit/get-by-date").permitAll()
                                .anyRequest().authenticated()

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
