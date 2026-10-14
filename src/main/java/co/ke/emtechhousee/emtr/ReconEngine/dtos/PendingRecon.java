package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.DuplicateKeysIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;

import java.time.Instant;
import java.util.Date;
import java.util.List;

public record PendingRecon(
        ModuleType moduleType,
        List<GlMaintenance> gls,
        List<GlMaintenance> validatedGls,
        List<TransactionPairIdentifier> tpis,
        List<MatchingRuleConfig> mrcs,
        List<String> coreDup,
        List<String> thirdPartyDup,
        String processingDateStr,
        Date processingDate,
        Long sessionId,
        ModuleSession session,
        boolean hasBridgeFile,
        List<Transactions> allCoreRecords,
        List<Transactions> allThirdPartyRecords,
        List<Transactions> bridgedRecords,
        List<GLBalance> allGlBalances,
        Instant executionStartTime
) {}