package co.ke.emtechhousee.emtr.contextbasedauthorization.annotation;

import co.ke.emtechhousee.emtr.Auth.User.User;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Map;


public class CustomAuthenticationToken extends UsernamePasswordAuthenticationToken {
//private final List<Long> policyIds;
//private final Map<String,List<String>> modulePermissionIdsMap;
//
//    public CustomAuthenticationToken(Object principal, Object credentials, Collection<? extends GrantedAuthority> authorities, List<Long> policyIds, Map<String , List<String>> modulePermissionIdsMap) {
//        super(principal, credentials, authorities);
//        this.policyIds = policyIds;
//        this.modulePermissionIdsMap = modulePermissionIdsMap;
//    }
//
//    public List<Long> getPolicyIds() {
//        return policyIds;
//    }
//    public Map<String , List<String >> getModulePermissionIdsMap() {
//        return modulePermissionIdsMap;
//    }
//private final String  email;

        private final List<Long> policyIds;
        private final Map<String, List<String>> modulePermissionsMap;

        public CustomAuthenticationToken(
                Object principal,
                Object credentials,
                List<SimpleGrantedAuthority> authorities,
                List<Long> policyIds,
                Map<String, List<String>> modulePermissionsMap
        ) {
            super(principal, credentials, authorities);
            this.policyIds = policyIds;
            this.modulePermissionsMap = modulePermissionsMap;
        }

        public List<Long> getPolicyIds() { return policyIds; }
        public Map<String, List<String>> getModulePermissionsMap() {
            return modulePermissionsMap; }

//    @Override
//    public Object getCredentials() {
//        return c;
//    }


    // ✅ ADD IT HERE
    @Override
    public String getName() {
            if(getPrincipal() instanceof User user){
                return user.getEmail();
            }else {
                return getPrincipal().toString();
            }

    }




}
