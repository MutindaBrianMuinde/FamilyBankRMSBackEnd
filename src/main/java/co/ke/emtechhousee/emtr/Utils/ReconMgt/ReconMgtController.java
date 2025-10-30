package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Request.DeleteReconRecordRequest;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Request.UpdateAirtimeReconRecord;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response.KenyaAirtimeReconManagementResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response.ReconMgtEntityResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response.ReconMgtRecords;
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
@Slf4j
public class ReconMgtController {
    private final ReconMgtService  reconMgtService;

    public ReconMgtController(ReconMgtService reconMgtService) {
        this.reconMgtService = reconMgtService;
    }

    @GetMapping("/airtime-reconciliation-records")
    public ResponseEntity<ReconMgtRecords> fetchAirtimeRecords(){
         return ResponseEntity.ok().body(this.reconMgtService.getAllReconciliationsByName("AIRTIME_RECON"));
    }

    @GetMapping("/atm-reconciliation-records")
    public ResponseEntity<ReconMgtRecords> fetchATMRecords(){
        return ResponseEntity.ok().body(this.reconMgtService.getAllReconciliationsByName("ATM_RECON"));
    }

    @PutMapping("/update-airtime-recon-record")
    public ResponseEntity<ReconMgtEntityResponse> updateAirtimeReconRecord(@RequestBody UpdateAirtimeReconRecord body){
        return ResponseEntity.ok().body(this.reconMgtService.updateAirtimeReconRecord(body.getType(), body.getReconDate(), body.getStatus()));
    }

    @PutMapping("/delete-airtime-recon-record")
    public ResponseEntity<ReconMgtEntityResponse> deleteAirtimeReconRecord(@RequestBody DeleteReconRecordRequest body){
        return ResponseEntity.ok().body(this.reconMgtService.deleteAirtimeReconRecord(body.getType(), body.getReconDate()));
    }

    @GetMapping("/kenya-airtime-reconciliation-records")
    public ResponseEntity<KenyaAirtimeReconManagementResponse> fetchKenyaAirtimeRecords(){
        return ResponseEntity.ok().body(this.reconMgtService.getAllKenyaAirtimeRecons());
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

    @GetMapping("/recon-management-records-by-recon-date")
    public ResponseEntity<ReconMgtRecords> fetchReconManagementRecordsByReconDate(@RequestParam(required = false) String date){
        AtomicReference<ReconMgtRecords> response = new AtomicReference<>(new ReconMgtRecords());

        if (Objects.equals(date, "undefined")){
            response.set(reconMgtService.getAllRecords());
        }else{
            Date reconDate = convertStringToDate(date);
            response.set(reconMgtService.getAllReconciliationsByReconDate(reconDate));
        }

        return ResponseEntity.ok().body(response.get());
    }

    public Date convertStringToDate(String dateString) {
        Date date = null;

        try {
            SimpleDateFormat sdf = new SimpleDateFormat("dd-MMM-yy");
            date = sdf.parse(dateString);
            System.out.println("Converted Date: " + date);
        } catch (ParseException e) {
            log.info("Error Parsing Date {}", e.getMessage());
        }

        return date;
    }

}
