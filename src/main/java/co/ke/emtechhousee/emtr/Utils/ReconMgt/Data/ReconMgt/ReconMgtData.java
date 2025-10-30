package co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.ReconMgt;


import lombok.*;

import java.io.Serializable;
import java.util.Date;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ReconMgtData implements Serializable {
    @Builder.Default
    private Long id = null;

    @Builder.Default
    private Date reconDate = null;

    @Builder.Default
    private Integer totalFetchedRecords = null;

    @Builder.Default
    private String atmFetchedIds = null;

    @Builder.Default
    private String atmsNotFetched = null;

    @Builder.Default
    private  String type = null;

    @Builder.Default
    private Boolean status = null;

    @Builder.Default
    private Integer airtimeExceptionsRecords = null;

    @Builder.Default
    private Integer airtimeMpesaRecords = null;

    @Builder.Default
    private Integer airtimeMatchedRecords = null;
    @Builder.Default
    private Date loadingDate = new Date();
    @Builder.Default
    private Integer spillOversRecords = null;
    @Builder.Default
    private Integer matchedRecords = null;
    @Builder.Default
    private Integer exceptionRecords = null;
    @Builder.Default
    private Integer failedRecords = null;
    @Builder.Default
    private Integer processedRecords = null;

    @Builder.Default
    private  String currency = null;
    @Builder.Default
    private  String subsidiary = null;
    @Builder.Default
    private Integer reversedRecords = null;
    @Builder.Default
    private Integer chargesRecords = null;
    @Builder.Default
    private Integer manualRecords = null;

    @Builder.Default
    private Integer manualReversals = null;

    @Builder.Default
    private Integer floatRecords = null;
    @Builder.Default
    private String glNumber = null;
    @Builder.Default
    private Date endDate = null;
    @Builder.Default
    private Date startDate = null;
    @Builder.Default
    private Integer allDebits = null;
    @Builder.Default
    private Integer allCredits = null;
    @Builder.Default
    private Integer allRecords = null;
    @Builder.Default
    private Integer autoLienRecords = null;
    @Builder.Default
    private Integer manualCompletions = null;
    @Builder.Default
    private Integer manualValidations = null;
    @Builder.Default
    private Integer manualVerifications = null;
    @Builder.Default
    private String initiatedBy = null;


}
