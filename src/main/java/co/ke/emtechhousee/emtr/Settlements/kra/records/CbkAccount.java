package co.ke.emtechhousee.emtr.Settlements.kra.cbk;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.*;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Builder
public class CbkAccount {
@Id
@GeneratedValue(strategy = GenerationType.IDENTITY)
Long id;

String taxCode;

String obligationName;

String taxHead;

String system;

String centralBankAccountNane;

String cbkAccountNumber;


}
