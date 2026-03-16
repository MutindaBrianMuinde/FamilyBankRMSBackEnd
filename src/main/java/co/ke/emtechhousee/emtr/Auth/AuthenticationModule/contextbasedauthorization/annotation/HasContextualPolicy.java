package co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.annotation;

import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface HasContextualPolicy {

        String permission();
        PERMISSION_CATEGORY category();
        String moduleField() default "moduleId"; // field name to scan from request body
    }


