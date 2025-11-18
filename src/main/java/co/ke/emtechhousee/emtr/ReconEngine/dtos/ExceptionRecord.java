package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;

@Getter
@AllArgsConstructor
@NoArgsConstructor
@Builder
    public class ExceptionRecord {
    private Long transactionId;
    private String type;
    private String rrn;
    private String amount;
    private String phone;
    private String account;
    private String reason;
    private Map<String, Object> keyValues;

    public static ExceptionRecord from(Transactions txn, Map<String, Object> record, String side) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("RRN", txn.getRrn());
        values.put("AMOUNT", txn.getTranAmount() != null ? txn.getTranAmount().toPlainString() : "0");
        values.put("PHONE", txn.getPhoneNumber());
        values.put("ACCOUNT", txn.getSourceAccount());
        record.forEach((k, v) -> {
            if (k.startsWith("COLUMN")) values.put(k, v);
        });

        return ExceptionRecord.builder()
                .transactionId(txn.getId())
                .type(side)
                .rrn(txn.getRrn())
                .amount(txn.getTranAmount() != null ? txn.getTranAmount().toPlainString() : "0")
                .phone(txn.getPhoneNumber())
                .account(txn.getSourceAccount())
                .reason("No matching record found on " + (side.equals("CORE") ? "ThirdParty" : "Core") + " side")
                .keyValues(values)
                .build();
    }
}
