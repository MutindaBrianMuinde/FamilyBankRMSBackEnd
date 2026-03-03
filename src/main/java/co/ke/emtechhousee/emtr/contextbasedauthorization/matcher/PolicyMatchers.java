//package co.ke.emtechhousee.emtr.contextbasedauthorization.matcher;
//
//import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
//import lombok.RequiredArgsConstructor;
//import org.springframework.stereotype.Component;
//
//@Component
//@RequiredArgsConstructor
//public class PolicyMatchers {
//
//    private final PolicyEnforcer policyEnforcer;
//
//    // CONFIG — no module needed
//    public PolicyAuthorizationManager policy(String permission) {
//        return new PolicyAuthorizationManager(
//                permission, PERMISSION_CATEGORY.CONFIG, null, policyEnforcer
//        );
//    }
//
//    // MODULE — default field name "moduleId"
//    public PolicyAuthorizationManager modulePolicy(String permission) {
//        return new PolicyAuthorizationManager(
//                permission, PERMISSION_CATEGORY.MODULE, "moduleId", policyEnforcer
//        );
//    }
//
//    // MODULE — custom field name
//    public PolicyAuthorizationManager modulePolicy(String permission, String moduleField) {
//        return new PolicyAuthorizationManager(
//                permission, PERMISSION_CATEGORY.MODULE, moduleField, policyEnforcer
//        );
//    }
//}