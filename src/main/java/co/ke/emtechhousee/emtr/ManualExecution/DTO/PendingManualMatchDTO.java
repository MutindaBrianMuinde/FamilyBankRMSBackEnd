package co.ke.emtechhousee.emtr.ManualExecution.DTO;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class PendingManualMatchDTO {

    private Transactions sourceTransaction;
    private Transactions correspondingTransaction;

}

