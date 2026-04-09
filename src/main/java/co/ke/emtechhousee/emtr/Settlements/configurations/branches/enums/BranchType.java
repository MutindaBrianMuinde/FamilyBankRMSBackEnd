package co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum BranchType {
    PARTICIPANT("Participant"),
    BRANCH("Branch"),
    AGENT("Agent"),
    PARTICIPANT("Participant");
    private final String name;

    public String toString() {
        return this.name;
    }
}
