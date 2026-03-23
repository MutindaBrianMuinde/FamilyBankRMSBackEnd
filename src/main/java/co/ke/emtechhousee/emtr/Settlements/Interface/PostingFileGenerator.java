package co.ke.emtechhousee.emtr.Settlements.Interface;

import co.ke.emtechhousee.emtr.Settlements.dto.*;

public interface PostingFileGenerator {
    byte[] generate(SettlementProcessRequest request);
}