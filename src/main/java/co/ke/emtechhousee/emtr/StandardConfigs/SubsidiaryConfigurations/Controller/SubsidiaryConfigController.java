package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Controller;

import co.ke.emtechhousee.emtr.CustomerExceptions.GenericException;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.DTOs.SubsidiaryRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.SubsidiaryConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

@RestController
@RequestMapping("/api/v1/subsidiary-config")
@RequiredArgsConstructor
@CrossOrigin
public class SubsidiaryConfigController {
    private final SubsidiaryConfigService subsidiaryConfigService;

    @PostMapping("/create")
    public ResponseEntity<?> create(@Valid @RequestBody SubsidiaryRequestDTO subsidiaryRequestDTO) throws GenericException {
        subsidiaryConfigService.create(subsidiaryRequestDTO);
        return ResponseEntity
                .status(200)
                .body(new resp("Subsidiary created successfully", 200));
    }

    public record resp(String message, Integer statusCode) {
    }


}
