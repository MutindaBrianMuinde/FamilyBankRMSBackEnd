package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Request.DeleteReconRecordRequest;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Request.UpdateAirtimeReconRecord;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response.KenyaAirtimeReconManagementResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response.ReconMgtEntityResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response.ReconMgtRecords;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/recon-management")
@Tag(name = "ReconManagement Endpoints")
public class ReconMgtController {
    private final ReconMgtService  reconMgtService;

    public ReconMgtController(ReconMgtService reconMgtService) {
        this.reconMgtService = reconMgtService;
    }

    @GetMapping("/allRecordsByType")
    public ResponseEntity<ReconMgtRecords> fetchAllRecords(String type){
        return ResponseEntity.ok().body(this.reconMgtService.getAllReconciliationsByName(type));
    }

    @GetMapping("/recon-management-records-by-recon-type")
    public ResponseEntity<ReconMgtRecords> fetchReconManagementRecordsByReconType(@RequestParam(required = false) String type){
        AtomicReference<ReconMgtRecords> response = new AtomicReference<>(new ReconMgtRecords());
        if (Objects.equals(type, "ALL")){
            response.set(reconMgtService.getAllRecords());
        }else{
            response.set(reconMgtService.getAllReconciliationsByName(type));
        }

        return ResponseEntity.ok().body(response.get());
    }

}
