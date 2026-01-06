    package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

    import lombok.AllArgsConstructor;
    import lombok.Getter;

    @Getter
    @AllArgsConstructor
    public enum IdentifierMatchType {
        EQUALS("EQUALS"),
        CONTAINS("CONTAINS"),
        STARTS_WITH("STARTS_WITH"),
        ENDS_WITH("ENDS_WITH"),
        REGEX("REGEX");

        private final String value;
    }
