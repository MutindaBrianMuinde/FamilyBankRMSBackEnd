package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig;

import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.Http.Request.CreateFileConfigRequest;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.Http.Response.FileConfigEntityResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.ReconFileConfig.ReconFileType;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.ReconFileConfig.SubsidiaryType;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/recon-file-config")
@RequiredArgsConstructor
public class ReconFileHandler {
    private final ReconFileService reconFileService;

    @GetMapping("/recon-types")
    public List<ReconFileType> reconTypes(){
        return reconFileService.reconTypes();
    }

    @GetMapping("/recon-subsidiary")
    public List<ReconFileType> reconAndSubsidiary(){
        return reconFileService.reconTypesAndSubsidiaries();
    }

    @GetMapping("/subsidiaries")
    public List<SubsidiaryType> subsidiaries(){
        return reconFileService.subsidiaryTypes();
    }

    @PostMapping("/add")
    public ResponseEntity<FileConfigEntityResponse> createReconFileConfig(@RequestBody CreateFileConfigRequest body){
        return ResponseEntity.ok().body(this.reconFileService.createFileConfiguration(body.getFileName(), body.getFileType(), body.getFileExtension(), body.getReconType(), body.getFileDateFormat(), body.getRemoteFilePath(), body.getLocalFilePath()));
    }

    @PutMapping("/update/{id}")
    public ResponseEntity<FileConfigEntityResponse> updateReconFileConfig(@PathVariable Long id, @RequestBody CreateFileConfigRequest body){
        return ResponseEntity.ok().body(this.reconFileService.updateFileConfiguration(id, body.getFileName(), body.getFileType(), body.getFileExtension(), body.getReconType(), body.getFileDateFormat(), body.getRemoteFilePath(), body.getLocalFilePath()));
    }

    @GetMapping("/all")
    public ResponseEntity<List<ReconFileConfig>> findAllFileConfigs(@RequestParam(required = false) String reconType){
        AtomicReference<List<ReconFileConfig>> response = new AtomicReference<>();
        if(Objects.equals(reconType, "ALL")){
            response.set(this.reconFileService.getAllFileConfigurations());
        }else{
            response.set(this.reconFileService.getFileConfigurationsByReconType(reconType));
        }
        return ResponseEntity.ok().body(response.get());
    }

    @GetMapping("/recon-type")
    public ResponseEntity<List<ReconFileConfig>> findFileConfigsByType(@RequestParam("recon-type") String reconType){
        return ResponseEntity.ok().body(this.reconFileService.getFileConfigurationsByReconType(reconType));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReconFileConfig> findFileConfigById(@PathVariable Long id){
        return ResponseEntity.ok().body(this.reconFileService.getConfigFileById(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<FileConfigEntityResponse>  deleteFileConfig(@PathVariable Long id){
        return ResponseEntity.ok().body(this.reconFileService.deleteConfig(id));
    }

}
