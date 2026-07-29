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
    FLOAT,
    VISASETTLEMENTS,
    UTILITIES,
    CLEARING,
    BRANCH,
    FINANCE,
    HR,
    CREDIT;

    // Single source of truth for which recon types support date-range operations (range
    // reconciliation via RangeHandler, and range analytics via DynamicAnalyticsService) — keep
    // both callers reading this instead of maintaining their own copies of the set, so they
    // can't silently drift apart.
    private static final Set<ReconType> RANGE_SUPPORTED = Set.of(HR, FINANCE);

    public boolean supportsDateRange() {
        return RANGE_SUPPORTED.contains(this);
    }

    public static Set<ReconType> dateRangeSupportedTypes() {
        return RANGE_SUPPORTED;
    }
}
