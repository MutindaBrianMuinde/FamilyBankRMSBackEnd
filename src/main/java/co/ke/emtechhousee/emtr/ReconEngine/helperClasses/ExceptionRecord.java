package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import co.ke.emtechhousee.emtr.ReconEngine.enums.SourceType;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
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
    private SourceType type;
    private String rrn;
    private String amount;
    private String phone;
    private String statementAccount;
    private String glAccount;
    private String customerAccount;
    private String reason;
    private SourceType source;
    private Long glMaintenanceId;
    private String glName;
    @Builder.Default
    private String status = "EXCEPTION";
    private Map<String, Object> keyValues;

    public static ExceptionRecord from(Transactions transaction, SourceType source, GlMaintenance gl) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("RRN", transaction.getRrn());
        values.put("AMOUNT", transaction.getTranAmount() != null ? transaction.getTranAmount().toPlainString() : "0");
        values.put("PHONE", transaction.getPhoneNumber());
        values.put("STATEMENT_ACCOUNT", transaction.getStatementAccount());
        values.put("GL_ACCOUNT", transaction.getGlAccount());
        values.put("CUSTOMER_ACCOUNT", transaction.getCustomerAccount());
        values.put("TRAN_TYPE", transaction.getTranType());
        values.put("TRAN_DATE", transaction.getTranDate());
        values.put("VALUE_DATE", transaction.getValueDate());

        return ExceptionRecord.builder()
                .transactionId(transaction.getId())
                .type(source)
                .rrn(transaction.getRrn())
                .amount(transaction.getTranAmount() != null ? transaction.getTranAmount().toPlainString() : "0")
                .phone(transaction.getPhoneNumber())
                .statementAccount(transaction.getStatementAccount())
                .glAccount(transaction.getGlAccount())
                .customerAccount(transaction.getCustomerAccount())
                .reason("No matching record found on " + (source.equals("CORE") ? "ThirdParty" : "Core") + " side")
                .source(source)
                .glMaintenanceId(gl.getId())
                .glName(gl.getGlName())
                .status("EXCEPTION")
                .keyValues(values)
                .build();
    }
}
