package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response.KenyaAirtimeReconManagementResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response.ReconMgtEntityResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response.ReconMgtRecords;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.ReconMgt.KenyaAirtimeReconManagementData;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.ReconMgt.ReconMgtData;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
public class ReconMgtService {

    private final ReconMgtRepo atmReconMgtRepo;

    public ReconMgtService(ReconMgtRepo atmReconMgtRepo) {
        this.atmReconMgtRepo = atmReconMgtRepo;
    }


    public ReconMgtEntityResponse updateAirtimeReconRecord(@NonNull String type, @NonNull Date reconDate, @NonNull Boolean status) {
        AtomicReference<ReconMgtEntityResponse> response = new AtomicReference<>();
        atmReconMgtRepo.findByReconDateAndType(reconDate, type).ifPresentOrElse(atmReconMgt -> {
            AtomicReference<ReconMgt> reconManagement = new AtomicReference<>(atmReconMgt);
            reconManagement.get().setStatus(status);

            reconManagement.set(atmReconMgtRepo.save(reconManagement.get()));

            response.set(ReconMgtEntityResponse.builder().status(HttpStatus.OK.value()).message("Airtime recon record update successfully").build());
        }, () -> {
            log.info("Airtime recon record does not exist");

            response.set(ReconMgtEntityResponse.builder().status(HttpStatus.OK.value()).message("Airtime recon record does not exist").build());
        });
        return response.get();
    }

    public ReconMgtRecords getAllReconciliationsByName(@NonNull String type) {
        AtomicReference<ReconMgtRecords> response = new AtomicReference<>();

        List<ReconMgtData> reconMgtDataRecords = new ArrayList<>();
        List<ReconMgt> reconMgts;
        reconMgts = atmReconMgtRepo.findAllByType(type);
        if (!reconMgts.isEmpty()) {
            reconMgts.forEach(reconMgt -> {
                ReconMgtData reconMgtData = ReconMgtData
                        .builder()
                        .id(reconMgt.getId())
                        .type(reconMgt.getType())
                        .status(reconMgt.getStatus())
                        .glNumber(reconMgt.getGlNumber())
                        .currency(reconMgt.getCurrency())
                        .subsidiary(reconMgt.getSubsidiary())
                        .initiatedBy(reconMgt.getInitiatedBy())
                        .loadingDate(reconMgt.getLoadingDate())
                        .atmFetchedIds(reconMgt.getAtmFetchedIds())
                        .totalFetchedRecords(reconMgt.getTotalFetchedRecords())
                        .atmsNotFetched(reconMgt.getAtmsNotFetched())
                        .reconDate(reconMgt.getReconDate())
                        .airtimeExceptionsRecords(reconMgt.getExceptionRecords())
                        .airtimeMpesaRecords(reconMgt.getMpesaRecords())
                        .airtimeMatchedRecords(reconMgt.getMatchedRecords())
                        .matchedRecords(Objects.requireNonNullElse(reconMgt.getMatchedRecords(), 0))
                        .manualReversals(Objects.requireNonNullElse(reconMgt.getManualRev(), 0))
                        .spillOversRecords(Objects.requireNonNullElse(reconMgt.getSpillOversRecords(), 0))
                        .reversedRecords(Objects.requireNonNullElse(reconMgt.getAutoReversedRecords(), 0))
                        .manualRecords(Objects.requireNonNullElse(reconMgt.getManualRecords(), 0))
                        .exceptionRecords(Objects.requireNonNullElse(reconMgt.getExceptionRecords(), 0))
                        .floatRecords(Objects.requireNonNullElse(reconMgt.getFloats(), 0))
                        .chargesRecords(Objects.requireNonNullElse(reconMgt.getCharges(), 0))
                        .failedRecords(Objects.requireNonNullElse(reconMgt.getFailedRecords(), 0))
                        .processedRecords(Objects.requireNonNullElse(reconMgt.getProcessedRecords(), 0))
                        .autoLienRecords(Objects.requireNonNullElse(reconMgt.getAutoLienRecords(), 0))
                        .manualCompletions(Objects.requireNonNullElse(reconMgt.getManualCompletions(), 0))
                        .allRecords(Objects.requireNonNullElse(reconMgt.getAllRecords(), 0))
                        .manualValidations(Objects.requireNonNullElse(reconMgt.getManualValidations(), 0))
                        .manualVerifications(Objects.requireNonNullElse(reconMgt.getManualVerifications(), 0))
                        .build();
                log.info("subsidiary as per recom mgt repo:{}", reconMgt.getSubsidiary());
                reconMgtDataRecords.add(reconMgtData);
            });

            response.set(ReconMgtRecords.builder().message(type + " reconciliations records found").status(HttpStatus.OK.value()).data(reconMgtDataRecords).build());
        } else {
            log.info("Airtime reconciliation records not found");

            response.set(ReconMgtRecords.builder().message("\"Airtime reconciliation records not found").status(HttpStatus.NO_CONTENT.value()).build());
        }

        return response.get();
    }

    public KenyaAirtimeReconManagementResponse getAllKenyaAirtimeRecons() {
        AtomicReference<KenyaAirtimeReconManagementResponse> response = new AtomicReference<>();

        List<KenyaAirtimeReconManagementData> reconMgtDataRecords = new ArrayList<>();
        List<ReconMgt> reconMgts;
        reconMgts = atmReconMgtRepo.findAllByType("KENYA_AIRTIME");

        if (!reconMgts.isEmpty()) {
            reconMgts.forEach(reconMgt -> {
                KenyaAirtimeReconManagementData kenyaAirtimeReconManagementData = KenyaAirtimeReconManagementData
                        .builder()
                        .id(reconMgt.getId())
                        .type(reconMgt.getType())
                        .status(reconMgt.getStatus())
                        .reconDate(reconMgt.getReconDate())
                        .kenyaAirtimeExceptionRecords(reconMgt.getExceptionRecords())
                        .KenyaAirtimeInvestigateRecords(reconMgt.getInvestigateRecords())
                        .kenyaAirtimeMatchedRecords(reconMgt.getMatchedRecords())
                        .KenyaAirtimeSpillOverRecords(reconMgt.getSpillOversRecords())
                        .KenyaAirtimeEBankingRecords(reconMgt.getEBankingRecords())
                        .KenyaAirtimeAutoReversedRecords(reconMgt.getAutoReversedRecords())
                        .build();

                reconMgtDataRecords.add(kenyaAirtimeReconManagementData);
            });

            response.set(KenyaAirtimeReconManagementResponse.builder().message("Airtime reconciliations records found").status(HttpStatus.OK.value()).data(reconMgtDataRecords).build());
        } else {
            log.info("Airtime reconciliation records not found");

            response.set(KenyaAirtimeReconManagementResponse.builder().message("Airtime reconciliation records not found").status(HttpStatus.NO_CONTENT.value()).build());
        }

        return response.get();
    }

    public ReconMgtEntityResponse deleteAirtimeReconRecord(@NonNull String type, @NonNull Date reconDate) {
        AtomicReference<ReconMgtEntityResponse> response = new AtomicReference<>();
        atmReconMgtRepo.findByReconDateAndType(reconDate, type).ifPresentOrElse(atmReconMgt -> {
            this.atmReconMgtRepo.delete(atmReconMgt);

            response.set(ReconMgtEntityResponse.builder().status(HttpStatus.OK.value()).message("Recon deleted successfully").build());
        }, () -> {
            log.info("Recon does not exist");

            response.set(ReconMgtEntityResponse.builder().status(HttpStatus.BAD_REQUEST.value()).message("Airtime recon record not found").build());
        });
        return response.get();
    }

    public ReconMgtRecords getAllReconciliationsByReconDate(@NonNull Date reconDate) {
        AtomicReference<ReconMgtRecords> response = new AtomicReference<>();

        List<ReconMgtData> reconMgtDataRecords = new ArrayList<>();
        List<ReconMgt> reconMgts = new ArrayList<>();
        reconMgts = atmReconMgtRepo.findAllByReconDate(reconDate);

        if (!reconMgts.isEmpty()) {
            reconMgts.forEach(reconMgt -> {
                ReconMgtData reconMgtData = ReconMgtData
                        .builder()
                        .id(reconMgt.getId())
                        .type(reconMgt.getType())
                        .status(reconMgt.getStatus())
                        .atmFetchedIds(reconMgt.getAtmFetchedIds())
                        .totalFetchedRecords(reconMgt.getTotalFetchedRecords())
                        .atmsNotFetched(reconMgt.getAtmsNotFetched())
                        .reconDate(reconMgt.getReconDate())
                        .airtimeExceptionsRecords(reconMgt.getExceptionRecords())
                        .airtimeMpesaRecords(reconMgt.getMpesaRecords())
                        .airtimeMatchedRecords(reconMgt.getMatchedRecords())
                        .spillOversRecords(reconMgt.getSpillOversRecords())
                        .matchedRecords(reconMgt.getMatchedRecords())
                        .exceptionRecords(reconMgt.getExceptionRecords())
                        .build();

                reconMgtDataRecords.add(reconMgtData);
            });

            response.set(ReconMgtRecords.builder().message("Airtime reconciliations records found").status(HttpStatus.OK.value()).data(reconMgtDataRecords).build());
        } else {
            log.info("Airtime reconciliation records not found");

            response.set(ReconMgtRecords.builder().message("\"Airtime reconciliation records not found").status(HttpStatus.NO_CONTENT.value()).build());
        }

        return response.get();
    }

    public ReconMgtRecords getAllRecords() {
        AtomicReference<ReconMgtRecords> response = new AtomicReference<>();

        List<ReconMgtData> reconMgtDataRecords = new ArrayList<>();
        List<ReconMgt> reconMgts = new ArrayList<>();
        reconMgts = atmReconMgtRepo.findAll();

        if (!reconMgts.isEmpty()) {
            reconMgts.forEach(reconMgt -> {
                ReconMgtData reconMgtData = ReconMgtData
                        .builder()
                        .id(reconMgt.getId())
                        .type(reconMgt.getType())
                        .status(reconMgt.getStatus())
                        .atmFetchedIds(reconMgt.getAtmFetchedIds())
                        .totalFetchedRecords(reconMgt.getTotalFetchedRecords())
                        .atmsNotFetched(reconMgt.getAtmsNotFetched())
                        .reconDate(reconMgt.getReconDate())
                        .airtimeExceptionsRecords(reconMgt.getExceptionRecords())
                        .airtimeMpesaRecords(reconMgt.getMpesaRecords())
                        .airtimeMatchedRecords(reconMgt.getMatchedRecords())
                        .spillOversRecords(reconMgt.getSpillOversRecords())
                        .matchedRecords(reconMgt.getMatchedRecords())
                        .exceptionRecords(reconMgt.getExceptionRecords())
                        .build();

                reconMgtDataRecords.add(reconMgtData);
            });

            response.set(ReconMgtRecords.builder().message("Airtime reconciliations records found").status(HttpStatus.OK.value()).data(reconMgtDataRecords).build());
        } else {
            log.info("Airtime reconciliation records not found");

            response.set(ReconMgtRecords.builder().message("\"Airtime reconciliation records not found").status(HttpStatus.NO_CONTENT.value()).build());
        }

        return response.get();
    }

}
