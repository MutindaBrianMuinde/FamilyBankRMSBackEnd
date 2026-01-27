package co.ke.emtechhousee.emtr.Utils.Httum;


import lombok.*;

import java.io.Serializable;

@Getter @Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class TransactionResponse implements Serializable {
    @Builder.Default
    private String tranId = null;

    @Builder.Default
    private String  tranDate = null;

    @Builder.Default
    private String status = null;

    @Builder.Default
    private String finacleStatus = null;

    @Builder.Default
    private String errorCode = null;

    @Builder.Default
    private String description = null;
}
