package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class BranchImportRow {
    private final int rowNumber;
    private final String name;
    private final String branchCode;
    private final String firstName;
    private final String lastName;
    private final String branchEmail;
}