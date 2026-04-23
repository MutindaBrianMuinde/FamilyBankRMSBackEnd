package co.ke.emtechhousee.emtr.Auth.Role.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RoleCategories {

    ACCESS_CONTROL("Access Control"),
    AUDIT("Audit"),
    CARDS_RECON("Cards Recon"),
    AIRTIME("Airtime"),
    MOBILE_RECON("Mobile Recon"),
    RECON_MANAGEMENT("Recon Management"),
    ANALYTICS("Analytics"),
    CONTROL_GLS("Control GLs"),
    BILLERS("Billers"),
    CONFIGURATIONS("Configurations"),
    CARDS_SETTLEMENTS("Cards Settlements"),
    NOSTRO("Nostro"),
    REPORTS("Reports"),
    IMT("IMTs");


    private final String category;
}
