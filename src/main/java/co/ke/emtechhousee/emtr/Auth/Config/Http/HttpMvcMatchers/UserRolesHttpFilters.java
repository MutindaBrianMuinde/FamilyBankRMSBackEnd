package co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.matcher.PolicyMatchers;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;

public class UserRolesHttpFilters extends AbstractHttpConfigurer<UserRolesHttpFilters, HttpSecurity> {

    private final PolicyMatchers p;

    public UserRolesHttpFilters(PolicyMatchers p) {
        this.p = p;
    }

    @Override
    public void init(HttpSecurity http) throws Exception {
//        http.authorizeHttpRequests(auth -> auth
//                // -------------------------------------------------------------------------------------------------------------
//                //                                              USERS
//                // -------------------------------------------------------------------------------------------------------------
//                .requestMatchers("/users/locked-accounts", "/users/deleted-accounts", "/users/active-accounts", "/users/all-accounts", "/users/{email}", "/users/analytics").hasAuthority("VIEW_USERS")
//                .requestMatchers("/users/create-user").hasAuthority("CREATE_USERS")
//                .requestMatchers("/users/delete-user/{email}").hasAuthority("DELETE_USER")
//                .requestMatchers("/users/update-user/{id}", "/users/update-user-role", "/users/lock-user/{email}", "/users/restore-user/{email}", "/users/unlock-user-account/{email}", "/users/reset-password").hasAuthority("UPDATE_USER")
//                .requestMatchers("/users/update-user-password").authenticated()
//
//                // -------------------------------------------------------------------------------------------------------------
//                //                                              ROLES
//                // -------------------------------------------------------------------------------------------------------------
//                .requestMatchers("/api/v1/auth/roles", "/api/v1/roles/{id}", "/api/v1/roles/access-rights", "/api/v1/roles/active-roles", "/api/v1/roles/all-roles", "/api/v1/roles/inactive-roles").permitAll()
//                .requestMatchers("/api/v1/roles/update-role", "/api/v1/roles/deactivate-role").hasAuthority( "UPDATE_ROLE")
//                .requestMatchers("/api/v1/roles/create-role").hasAuthority("CREATE_ROLE")
//        );
    }
}
