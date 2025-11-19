package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.service;

import jakarta.validation.Payload;
import jakarta.validation.Constraint;
import java.lang.annotation.*;

@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
@Constraint(validatedBy = HandlerKeyValidator.class)
public @interface ValidHandlerKey {
    String message() default "Handler Key must be SFTP, API or DATABASE";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
