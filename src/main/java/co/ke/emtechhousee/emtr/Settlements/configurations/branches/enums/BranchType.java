package co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum BranchType {
    PARTICIPANT("Participant"),
    BRANCH("Branch"),
    AGENT("Agent");
    private final String name;

    public String toString() {
        return this.name;
    }

    public static BranchType fromValue(String value) {
        for (BranchType type : BranchType.values()) {
            if (type.name().equalsIgnoreCase(value) ||
                    type.getName().equalsIgnoreCase(value)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Invalid BranchType: " + value);
    }
}
