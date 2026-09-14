package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums;

import java.util.Set;

public enum ReconType {
    MOBILE,
    NOSTROS,
    CARDS,
    IMTS,
    ATM,
    PESALINK,
    CONTROLLED,
    MPESA_FLOAT,
    FLOAT,
    VISASETTLEMENTS,
    UTILITIES,
    CLEARING,
    BRANCH,
    FINANCE,
    HR,
    CREDIT,
    DEAL_MATCHING;

    private static final Set<ReconType> RANGE_SUPPORTED = Set.of(HR, FINANCE, UTILITIES, FLOAT);

    public boolean supportsDateRange() {
        return RANGE_SUPPORTED.contains(this);
    }

    public static Set<ReconType> dateRangeSupportedTypes() {
        return RANGE_SUPPORTED;
    }
}
