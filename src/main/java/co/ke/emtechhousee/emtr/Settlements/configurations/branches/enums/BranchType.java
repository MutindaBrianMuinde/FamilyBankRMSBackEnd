package co.ke.emtechhousee.emtr.settlements.configurations.branches.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum BranchType {
    BRANCH("Branch"),
    AGENT("Agent");
    private final String name;

    public String toString() {
        return this.name;
    }
}
