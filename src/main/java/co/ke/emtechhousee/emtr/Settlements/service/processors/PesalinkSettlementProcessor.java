package co.ke.emtechhousee.emtr.Settlements.service.processors;

import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class PesalinkSettlementProcessor {

    private final TransactionFilePreview transactionFilePreview;

    @Transactional
    public void readData(SettlementProcessRequest request, ModuleType moduleType) {

        String settlementDate = request.getSettlementDate();
        Long sessionId = request.getModuleSession().getId();

        List<TransactionRecord> settlementRecords = new ArrayList<>();
        populateSettlementRecords(moduleType, sessionId, settlementDate, settlementRecords);

    }

    @SneakyThrows
    private void populateSettlementRecords(ModuleType moduleType,
                                           Long sessionId,
                                           String settlementDate,
                                           List<TransactionRecord> allRecords) {

        for (GlMaintenance gl : moduleType.getGlMaintenances()) {

            log.info("Reading Pesalink settlement file — GL: {} ({}), session: {}, date: {}", gl.getId(), gl.getGlName(), sessionId, settlementDate);

            FileProcessingResult result = transactionFilePreview.processReconciliationFileWithBalances(SourceType.SETTLEMENT, gl.getId(), settlementDate, sessionId, moduleType);

            if (result != null && result.getTransactions() != null) {
                allRecords.addAll(result.getTransactions());
            }
        }
    }

    private List<Settlements> settlementsMapper(List<TransactionRecord> settlementRecords, Date settlementDate, ModuleType moduleType, GlMaintenance glMaintenance, ModuleSession session) {
        if (settlementRecords == null || settlementRecords.isEmpty()) {
            return Collections.emptyList();
        }

        return settlementRecords.stream()
                .filter(Objects::nonNull)
                .map(txn -> {
                    return Settlements.builder()
                            .transactionType(txn.getTranType())
                            .gl_account(txn.getGlAccount())
                            .cardNumber(txn.getCardNumber())
                            .settlementDate(settlementDate)
                            .referenceNumber(txn.getRrn())
                            .settlementAmount(txn.getTranAmount())
                            .subsidiary(moduleType.getSubsidiary().getSubsidiaryName())
                            .partTranType(txn.getTranType())
                            .transParticular(txn.getTranParticular())
                            .terminalNumber(txn.getChannel())
                            .glMaintenance(glMaintenance)
                            .moduleType(moduleType)
                            .session(session)
                            .build();
                })
                .toList();
    }
}