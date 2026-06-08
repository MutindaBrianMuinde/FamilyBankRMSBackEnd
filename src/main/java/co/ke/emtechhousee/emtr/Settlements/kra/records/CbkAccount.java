package co.ke.emtechhousee.emtr.Settlements.kra.records;


import lombok.*;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor

@Builder
public class CbkAccount {

String taxCode;

String obligationName;

String taxHead;

String system;

String centralBankAccountNane;

String cbkAccountNumber;


}
