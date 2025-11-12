package co.ke.emtechhousee.emtr.ReconEngine.mock;

import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MockService {

    private final JdbcTemplate jdbcTemplate;

    public List<CoreDTO> getCoreTips(Long glMaintenanceId, Date reconDate) {

        if (glMaintenanceId != 1) {
            throw new ResourceNotFoundException("GL Maintenance inactive");
        }
        String sql = "SELECT * FROM tips_finacle WHERE DATE(recon_date) = ?";
        return jdbcTemplate.query(sql, new Object[]{reconDate}, (rs, rowNum) -> {
            CoreDTO tip = new CoreDTO();
            tip.setId(rs.getLong("id"));
            tip.setAccountName(rs.getString("account_name"));
            tip.setAmount(rs.getDouble("amount"));
            tip.setBankId(rs.getString("bank_id"));
            tip.setBranchDesc(rs.getString("branch_desc"));
            tip.setCountry(rs.getString("country"));
            tip.setCreditAmount(rs.getDouble("credit_amount"));
            tip.setCurrency(rs.getString("currency"));
            tip.setCustomerAccount(rs.getString("customer_account"));
            tip.setDebitAmount(rs.getDouble("debit_amount"));
            tip.setDestinationAccount(rs.getString("destination_account"));
            tip.setFileStatus(rs.getString("file_status"));
            tip.setForacid(rs.getString("foracid"));
            tip.setGlSubhead(rs.getString("gl_subhead"));
            tip.setOrigin(rs.getString("origin"));
            tip.setPartTranSrlNum(rs.getString("part_tran_srl_num"));
            tip.setPartTranType(rs.getString("part_tran_type"));
            tip.setPhoneNumber(rs.getString("phone_number"));
            tip.setPostedOn(rs.getTimestamp("posted_on"));
            tip.setReconDate(rs.getDate("recon_date"));
            tip.setRefNum(rs.getString("ref_num"));
            tip.setReversalType(rs.getString("reversal_type"));
            tip.setRrn(rs.getString("rrn"));
            tip.setSolId(rs.getString("sol_id"));
            tip.setTelcom(rs.getString("telcom"));
            tip.setTranId(rs.getString("tran_id"));
            tip.setTranParticular(rs.getString("tran_particular"));
            tip.setTranParticular2(rs.getString("tran_particular_2"));
            tip.setTranRemarks(rs.getString("tran_remarks"));
            tip.setTranRemarks2(rs.getString("tran_remarks2"));
            tip.setTranSubType(rs.getString("tran_sub_type"));
            tip.setTransDate(rs.getTimestamp("trans_date"));
            tip.setValueDate(rs.getTimestamp("value_date"));
            return tip;
        });
    }

    public List<ThirdPartyDTO> getThirdPartyTips(Long glMaintenanceId, Date reconDate) {
        if (glMaintenanceId != 1) {
            throw new ResourceNotFoundException("GL Maintenance inactive");
        }
        String sql = "SELECT * FROM tips_third_party WHERE DATE(recon_date) = ?";
        return jdbcTemplate.query(sql, new Object[]{reconDate}, (rs, rowNum) -> {
            ThirdPartyDTO tip = new ThirdPartyDTO();
            tip.setId(rs.getLong("id"));
            tip.setAmount(rs.getString("amount"));
            tip.setBalance(rs.getString("balance"));
            tip.setCountry(rs.getString("country"));
            tip.setCurrency(rs.getString("currency"));
            tip.setDirection(rs.getString("direction"));
            tip.setMyStatus(rs.getString("my_status"));
            tip.setOriginStatus(rs.getString("origin_status"));
            tip.setPayeeFsp(rs.getString("payee_fsp"));
            tip.setPayeeFullName(rs.getString("payee_full_name"));
            tip.setPayeeIdentifier(rs.getString("payee_identifier"));
            tip.setPayeeIdentifierType(rs.getString("payee_identifier_type"));
            tip.setPayeeRef(rs.getString("payee_ref"));
            tip.setPayerFsp(rs.getString("payer_fsp"));
            tip.setPayerFullName(rs.getString("payer_full_name"));
            tip.setPayerIdentifier(rs.getString("payer_identifier"));
            tip.setPayerIdentifierType(rs.getString("payer_identifier_type"));
            tip.setPayerRef(rs.getString("payer_ref"));
            tip.setPseudoKey(rs.getString("pseudo_key"));
            tip.setReconDate(rs.getDate("recon_date"));
            tip.setRrn(rs.getString("rrn"));
            tip.setScenario(rs.getString("scenario"));
            tip.setSettlementWindowDate(rs.getTimestamp("settlement_window_date"));
            tip.setSettlementWindowId(rs.getString("settlement_window_id"));
            tip.setStateUpdatedAt(rs.getTimestamp("state_updated_at"));
            tip.setSwitchRef(rs.getString("switch_ref"));
            tip.setTelcom(rs.getString("telcom"));
            tip.setTransDate(rs.getTimestamp("trans_date"));
            tip.setTransactionCategory(rs.getString("transaction_category"));
            tip.setTransactionCompletedDate(rs.getTimestamp("transaction_completed_date"));
            tip.setTransactionState(rs.getString("transaction_state"));
            tip.setTransactionStateReason(rs.getString("transaction_state_reason"));
            return tip;
        });
    }
}
