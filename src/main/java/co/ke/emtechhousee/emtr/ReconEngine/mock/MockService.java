package co.ke.emtechhousee.emtr.ReconEngine.mock;

import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class MockService {

    private final JdbcTemplate jdbcTemplate;

    public List<Map<String, Object>> getCoreTips(Long glMaintenanceId, Date reconDate) {

        if (glMaintenanceId != 1) {
            throw new ResourceNotFoundException("GL Maintenance inactive");
        }

        String sql = "SELECT * FROM tips_finacle WHERE DATE(recon_date) = ?";

        return jdbcTemplate.query(sql, new Object[]{reconDate}, (rs, rowNum) -> {
            Map<String, Object> map = new java.util.HashMap<>();

            map.put("id", rs.getLong("id"));
            map.put("accountName", rs.getString("account_name"));
            map.put("amount", rs.getDouble("amount"));
            map.put("bankId", rs.getString("bank_id"));
            map.put("branchDesc", rs.getString("branch_desc"));
            map.put("country", rs.getString("country"));
            map.put("creditAmount", rs.getDouble("credit_amount"));
            map.put("currency", rs.getString("currency"));
            map.put("customerAccount", rs.getString("customer_account"));
            map.put("debitAmount", rs.getDouble("debit_amount"));
            map.put("destinationAccount", rs.getString("destination_account"));
            map.put("fileStatus", rs.getString("file_status"));
            map.put("foracid", rs.getString("foracid"));
            map.put("glSubhead", rs.getString("gl_subhead"));
            map.put("origin", rs.getString("origin"));
            map.put("partTranSrlNum", rs.getString("part_tran_srl_num"));
            map.put("partTranType", rs.getString("part_tran_type"));
            map.put("phoneNumber", rs.getString("phone_number"));
            map.put("postedOn", rs.getTimestamp("posted_on"));
            map.put("reconDate", rs.getDate("recon_date"));
            map.put("refNum", rs.getString("ref_num"));
            map.put("reversalType", rs.getString("reversal_type"));
            map.put("rrn", rs.getString("rrn"));
            map.put("solId", rs.getString("sol_id"));
            map.put("telcom", rs.getString("telcom"));
            map.put("tranId", rs.getString("tran_id"));
            map.put("tranParticular", rs.getString("tran_particular"));
            map.put("tranParticular2", rs.getString("tran_particular_2"));
            map.put("tranRemarks", rs.getString("tran_remarks"));
            map.put("tranRemarks2", rs.getString("tran_remarks2"));
            map.put("tranSubType", rs.getString("tran_sub_type"));
            map.put("transDate", rs.getTimestamp("trans_date"));
            map.put("valueDate", rs.getTimestamp("value_date"));

            return map;
        });
    }


    public List<Map<String, Object>> getThirdPartyTips(Long glMaintenanceId, Date reconDate) {

        if (glMaintenanceId != 1) {
            throw new ResourceNotFoundException("GL Maintenance inactive");
        }

        String sql = "SELECT * FROM tips_third_party WHERE DATE(recon_date) = ?";

        return jdbcTemplate.query(sql, new Object[]{reconDate}, (rs, rowNum) -> {
            Map<String, Object> map = new java.util.HashMap<>();

            map.put("id", rs.getLong("id"));
            map.put("amount", rs.getString("amount"));
            map.put("balance", rs.getString("balance"));
            map.put("country", rs.getString("country"));
            map.put("currency", rs.getString("currency"));
            map.put("direction", rs.getString("direction"));
            map.put("myStatus", rs.getString("my_status"));
            map.put("originStatus", rs.getString("origin_status"));
            map.put("payeeFsp", rs.getString("payee_fsp"));
            map.put("payeeFullName", rs.getString("payee_full_name"));
            map.put("payeeIdentifier", rs.getString("payee_identifier"));
            map.put("payeeIdentifierType", rs.getString("payee_identifier_type"));
            map.put("payeeRef", rs.getString("payee_ref"));
            map.put("payerFsp", rs.getString("payer_fsp"));
            map.put("payerFullName", rs.getString("payer_full_name"));
            map.put("payerIdentifier", rs.getString("payer_identifier"));
            map.put("payerIdentifierType", rs.getString("payer_identifier_type"));
            map.put("payerRef", rs.getString("payer_ref"));
            map.put("pseudoKey", rs.getString("pseudo_key"));
            map.put("reconDate", rs.getDate("recon_date"));
            map.put("rrn", rs.getString("rrn"));
            map.put("scenario", rs.getString("scenario"));
            map.put("settlementWindowDate", rs.getTimestamp("settlement_window_date"));
            map.put("settlementWindowId", rs.getString("settlement_window_id"));
            map.put("stateUpdatedAt", rs.getTimestamp("state_updated_at"));
            map.put("switchRef", rs.getString("switch_ref"));
            map.put("telcom", rs.getString("telcom"));
            map.put("transDate", rs.getTimestamp("trans_date"));
            map.put("transactionCategory", rs.getString("transaction_category"));
            map.put("transactionCompletedDate", rs.getTimestamp("transaction_completed_date"));
            map.put("transactionState", rs.getString("transaction_state"));
            map.put("transactionStateReason", rs.getString("transaction_state_reason"));

            return map;
        });
    }

}
