package co.ke.emtechhousee.emtr.FloatRecon.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

/**
 * An embeddable entry representing a single EXT (extension) store code/name
 * for a branch.  Used for both the float-side EXT list and the super-agency-side
 * EXT list stored in {@link BranchConfig}.
 */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BranchExtEntry {

    /** M-Pesa store code for this EXT account. */
    @Column(name = "ext_code", length = 50)
    private String extCode;

    /** M-Pesa store name for this EXT account. */
    @Column(name = "ext_mpesa_name", length = 200)
    private String extMpesaName;
}

