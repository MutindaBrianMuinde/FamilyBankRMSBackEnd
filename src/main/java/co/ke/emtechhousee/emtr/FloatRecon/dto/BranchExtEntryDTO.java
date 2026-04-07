package co.ke.emtechhousee.emtr.FloatRecon.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO for a single EXT entry on either the float or super-agency side of a branch config.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BranchExtEntryDTO {

    /** M-Pesa store code for this EXT account. */
    private String extCode;

    /** M-Pesa store name for this EXT account. */
    private String extMpesaName;
}

