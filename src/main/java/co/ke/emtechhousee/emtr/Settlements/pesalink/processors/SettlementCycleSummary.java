package co.ke.emtechhousee.emtr.Settlements.pesalink.processors;

import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.NetSettlement;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SettlementCycleSummary {

    private final TransactionFilePreview transactionFilePreview;
    
    @SneakyThrows
    public List<NetSettlement> netFigures(String settlementDate, ModuleType moduleType, Long sessionId) {
        List<GlMaintenance> gls = moduleType.getGlMaintenances();
        List<NetSettlement> allSettlements = new ArrayList<>();

        for (GlMaintenance gl : gls) {
            FileProcessingResult fp = transactionFilePreview.processReconciliationFileWithBalances(
                    SourceType.OTHER, gl.getId(), settlementDate, sessionId, moduleType);

            List<TransactionRecord> records = Optional.ofNullable(fp)
                    .map(FileProcessingResult::getTransactions)
                    .orElse(Collections.emptyList());

            List<NetSettlement> mapped = cbkMapper(records, gl);
            allSettlements.addAll(mapped);
        }

        return allSettlements;
    }

    private List<NetSettlement> cbkMapper(List<TransactionRecord> recordList, GlMaintenance glMaintenance) {
        return recordList.stream()
                .filter(Objects::nonNull)
                .map(rl -> NetSettlement.builder()
                        .netFigure(rl.getFeeAmount())
                        .absoluteAmount(rl.getTranAmount())
                        .type(rl.getTranType())
                        .remarks(rl.getTranRemarks())
                        .glMaintenance(glMaintenance)
                        .build())
                .collect(Collectors.toList());
    }
}