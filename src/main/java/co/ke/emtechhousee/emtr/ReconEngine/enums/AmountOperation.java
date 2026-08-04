package co.ke.emtechhousee.emtr.ReconEngine.enums;

import java.math.BigDecimal;
import java.math.RoundingMode;

public enum AmountOperation {
    DIVIDE, MULTIPLY, ADD, SUBTRACT;

    public BigDecimal apply(BigDecimal amount, BigDecimal value) {
        if (amount == null || value == null) return amount;
        return switch (this) {
            case DIVIDE   -> value.compareTo(BigDecimal.ZERO) == 0 ? amount : amount.divide(value, 10, RoundingMode.HALF_UP);
            case MULTIPLY -> amount.multiply(value);
            case ADD      -> amount.add(value);
            case SUBTRACT -> amount.subtract(value);
        };
    }
}
