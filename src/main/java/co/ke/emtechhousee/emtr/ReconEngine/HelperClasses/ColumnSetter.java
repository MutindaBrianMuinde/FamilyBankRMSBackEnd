package co.ke.emtechhousee.emtr.ReconEngine.HelperClasses;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

@Component
public class ColumnSetter {
    public Method findSetterForColumn(Transactions txn, char column) {
        try {
            String methodName = "setColumn" + column;
            return txn.getClass().getMethod(methodName, getColumnType(column));

        } catch (Exception e) {
            return null;
        }
    }

    private Class<?> getColumnType(char c) {
        switch (c) {
            case 'A':
            case 'B':
            case 'C':
            case 'D':
            case 'E':
                return BigDecimal.class;

            case 'F':
            case 'G':
            case 'H':
            case 'I':
            case 'J':
            case 'K':
            case 'L':
            case 'M':
            case 'N':
            case 'W':
            case 'X':
            case 'Y':
            case 'Z':
                return String.class;

            case 'O':
            case 'P':
                return Date.class;

            case 'Q':
            case 'R':
                return LocalDateTime.class;

            case 'S':
            case 'T':
                return Boolean.class;

            case 'U':
                return Long.class;

            case 'V':
                return Integer.class;

            default:
                return String.class;
        }
    }
}
