package co.ke.emtechhousee.emtr.ReconEngine.mock;

import co.ke.emtechhousee.emtr.ReconEngine.enums.SourceType;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MockService {

    private final JdbcTemplate jdbcTemplate;

    public List<Transactions> getCoreTips(Long glMaintenanceId, Date reconDate, GlMaintenance glMaintenance) {

        if (glMaintenanceId != 1) {
            throw new ResourceNotFoundException("GL Maintenance inactive");
        }

        String sql = "SELECT * FROM tips_finacle";

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            Transactions transaction = new Transactions();

            transaction.setRrn(rs.getString("rrn"));
            transaction.setTranAmount(getBigDecimal(rs, "amount"));
            transaction.setDebitAmount(getBigDecimal(rs, "debit_amount"));
            transaction.setCreditAmount(getBigDecimal(rs, "credit_amount"));
            transaction.setTranType(rs.getString("part_tran_type"));
            transaction.setTranId(rs.getString("tran_id"));
            transaction.setTranDate(getDate(rs.getTimestamp("trans_date")));
            transaction.setTranParticular(rs.getString("tran_particular"));
            transaction.setValueDate(getDate(rs.getTimestamp("value_date")));
            transaction.setReconDate(getDate(rs.getDate("recon_date")));
            transaction.setTranRemarks(rs.getString("tran_remarks"));
            transaction.setCustomerAccount(rs.getString("customer_account"));
            transaction.setStatementAccount(rs.getString("destination_account"));
            transaction.setPhoneNumber(rs.getString("phone_number"));
            transaction.setColumnA(getBigDecimal(rs, "amount"));
            transaction.setColumnF(rs.getString("account_name"));
            transaction.setColumnG(rs.getString("branch_desc"));
            transaction.setColumnH(rs.getString("currency"));
            transaction.setColumnJ(rs.getString("ref_num"));
            transaction.setColumnK(rs.getString("sol_id"));
            transaction.setColumnL(rs.getString("foracid"));
            transaction.setGlMaintenance(glMaintenance);
            transaction.setReconDate(reconDate);
            transaction.setSource(SourceType.SOURCE);

            return transaction;
        });
    }



    public List<Transactions> getThirdPartyTips(Long glMaintenanceId, Date reconDate, GlMaintenance glMaintenance) {

        if (!Long.valueOf(1L).equals(glMaintenanceId)) {
            throw new ResourceNotFoundException("GL Maintenance inactive");
        }

        String sql = "SELECT * FROM tips_third_party";

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            Transactions transaction = new Transactions();

            transaction.setRrn(rs.getString("rrn"));

            String amountStr = rs.getString("amount");
            if (amountStr != null && !amountStr.trim().isEmpty()) {
                try {
                    transaction.setTranAmount(new BigDecimal(amountStr));
                } catch (NumberFormatException e) {
                    transaction.setTranAmount(BigDecimal.ZERO);
                }
            }

            transaction.setTranType(rs.getString("direction"));
            transaction.setTranDate(getDate(rs.getTimestamp("trans_date")));
            transaction.setValueDate(getDate(rs.getTimestamp("transaction_completed_date")));
            transaction.setReconDate(getDate(rs.getDate("recon_date")));
            transaction.setTranRemarks(rs.getString("transaction_state_reason"));
            transaction.setCustomerAccount(rs.getString("payer_identifier"));
            transaction.setStatementAccount(rs.getString("payee_identifier"));
            transaction.setPhoneNumber(rs.getString("payer_identifier"));

            transaction.setColumnA(transaction.getTranAmount());
            transaction.setColumnF(rs.getString("payer_full_name"));
            transaction.setColumnG(rs.getString("payee_full_name"));
            transaction.setColumnH(rs.getString("currency"));
            transaction.setColumnI(rs.getString("transaction_state"));
            transaction.setColumnJ(rs.getString("switch_ref"));
            transaction.setColumnK(rs.getString("payer_fsp"));
            transaction.setColumnL(rs.getString("payee_fsp"));
            transaction.setColumnM(rs.getString("transaction_category"));
            transaction.setColumnN(rs.getString("scenario"));
            transaction.setGlMaintenance(glMaintenance);
            transaction.setReconDate(reconDate);
            transaction.setSource(SourceType.DESTINATION);

            return transaction;
        });
    }



    private BigDecimal getBigDecimal(java.sql.ResultSet rs, String columnName) {
        try {
            java.math.BigDecimal value = rs.getBigDecimal(columnName);
            return value != null ? new BigDecimal(value.toPlainString()) : BigDecimal.ZERO;
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private Date getDate(java.sql.Date sqlDate) {
        return sqlDate != null ? new Date(sqlDate.getTime()) : null;
    }


    private Date getDate(Timestamp timestamp) {
        return timestamp != null ? new Date(timestamp.getTime()) : null;
    }

}
