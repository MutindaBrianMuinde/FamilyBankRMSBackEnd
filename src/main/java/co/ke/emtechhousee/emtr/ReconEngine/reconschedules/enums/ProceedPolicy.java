package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums;

public enum ProceedPolicy {
    FAIL,
    PROCEED_ON_NON_BUSINESS_DAYS,
    ALWAYS_PROCEED;

    public boolean proceeds (boolean nonBusinessDay) {
        return this == ALWAYS_PROCEED || (this == PROCEED_ON_NON_BUSINESS_DAYS && nonBusinessDay);
    }
}
