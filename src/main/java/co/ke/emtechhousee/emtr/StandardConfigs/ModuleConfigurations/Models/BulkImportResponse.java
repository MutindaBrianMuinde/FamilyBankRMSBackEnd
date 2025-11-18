package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BulkImportResponse {
    private int totalRecords;
    private int successfulRecords;
    private int failedRecords;
    private List<String> errors = new ArrayList<>();
    private String message;
}