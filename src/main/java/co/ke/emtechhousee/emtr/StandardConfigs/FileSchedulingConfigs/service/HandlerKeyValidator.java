package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.service;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class HandlerKeyValidator implements ConstraintValidator<ValidHandlerKey, String> {

    @Override
    public boolean isValid(String s, ConstraintValidatorContext constraintValidatorContext) {
        if (s == null || s.isBlank()) {
            return false;
        }
        if (!s.matches("^[a-zA-Z0-9\\-_.]+$")) {
            return false;
        }

        String capital = s.toUpperCase();
        return capital.contains("SFTP") || capital.contains("API") || capital.contains("DATABASE");
    }
}
