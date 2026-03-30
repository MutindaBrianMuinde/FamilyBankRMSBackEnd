package co.ke.emtechhousee.emtr.Settlements.shared.Interface;


import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;

public interface PostingFileGenerator {
    byte[] generate(SettlementProcessRequest request);
}