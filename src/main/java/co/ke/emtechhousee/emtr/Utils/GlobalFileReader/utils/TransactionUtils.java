package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.lang.reflect.Field;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class TransactionUtils {

    public List<List<Object>> filterTransactions(List<TransactionRecord> transactions) {
        if (transactions == null || transactions.isEmpty()) {
            return Collections.emptyList();
        }

        Field[] fields = TransactionRecord.class.getDeclaredFields();
        List<Field> validFields = new ArrayList<>();

        for (Field field : fields) {
            field.setAccessible(true);
            if (field.isAnnotationPresent(JsonIgnore.class)) {
                continue;
            }
            boolean hasNonNull = transactions.stream().anyMatch(tr -> {
                try {
                    return field.get(tr) != null;
                } catch (IllegalAccessException e) {
                    return false;
                }
            });
            if (hasNonNull) {
                validFields.add(field);
            }
        }

        List<List<Object>> output = new ArrayList<>();
        List<Object> headers = validFields.stream().map(Field::getName).collect(Collectors.toList());
        output.add(headers);

        for (TransactionRecord tr : transactions) {
            List<Object> row = new ArrayList<>();
            boolean allNull = true;

            for (Field field : validFields) {
                try {
                    Object value = field.get(tr);
                    row.add(value);
                    if (value != null) {
                        allNull = false;
                    }
                } catch (IllegalAccessException e) {
                    row.add(null);
                }
            }

            if (!allNull) {
                output.add(row);
            }
        }
        return output;
    }
}

