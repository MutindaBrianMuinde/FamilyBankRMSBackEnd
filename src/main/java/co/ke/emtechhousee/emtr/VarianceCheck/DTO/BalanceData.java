package co.ke.emtechhousee.emtr.VarianceCheck.DTO;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class BalanceData {
    private Balances sourceBalances;

    private Balances destBalances;
}
