package co.ke.emtechhousee.emtr.Settlements.shared.Interface;

//import co.ke.emtechhousee.emtr.Settlements.dto.*;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;

public interface SettlementProcessor {
    SettlementProcessResponse process(SettlementProcessRequest request);
}