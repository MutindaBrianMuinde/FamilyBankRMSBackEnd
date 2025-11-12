package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.enums.Status;
import co.ke.emtechhousee.emtr.ReconEngine.mock.CoreDTO;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.mock.ThirdPartyDTO;
import co.ke.emtechhousee.emtr.ReconEngine.models.MatchingConfig;
import co.ke.emtechhousee.emtr.ReconEngine.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReconLogic {

    private final MockService mockService;
    @PersistenceContext
    private EntityManager entityManager;

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class MatchResult {
        private Long coreId;
        private Long thirdPartyId;
        private String ruleName;
        private Map<String, String> matchedFields;
        private String matchedOn;
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ExceptionResult {
        private String type;
        private String rrn;
        private String amount;
        private String reason;
        private Map<String, String> keyValues;
    }

    @Data
    @AllArgsConstructor
    public static class ReconciliationReport {
        private Long glMaintenanceId;
        private String glName;
        private String date;
        private int totalCore;
        private int totalThirdParty;
        private int matches;
        private int exceptions;
        private List<MatchResult> matchPairs;
        private List<ExceptionResult> exceptionsList;
    }

    @Transactional
    public ReconciliationReport performReconciliation(Long glMaintenanceId, String processingDateStr) throws Exception {

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        Date processingDate = sdf.parse(processingDateStr);

        List<CoreDTO> coreDTOs = mockService.getCoreTips(glMaintenanceId, processingDate);
        List<ThirdPartyDTO> tpDTOs = mockService.getThirdPartyTips(glMaintenanceId, processingDate);

        List<Map<String, String>> coreMaps = dtoToMapList(coreDTOs, glMaintenanceId, "CORE");
        List<Map<String, String>> tpMaps = dtoToMapList(tpDTOs, glMaintenanceId, "THIRDPARTY");

        return reconcile(coreMaps, tpMaps, glMaintenanceId, processingDateStr);
    }

    private ReconciliationReport reconcile(
            List<Map<String, String>> coreMaps,
            List<Map<String, String>> tpMaps,
            Long glMaintenanceId,
            String dateStr) throws Exception {

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        Date processingDate = sdf.parse(dateStr);


        GlMaintenance gl = entityManager.find(GlMaintenance.class, glMaintenanceId);
        if (gl == null) throw new IllegalArgumentException("GL not found");

        List<MatchingRuleConfig> rules = entityManager.createQuery("""
                SELECT r FROM MatchingRuleConfig r 
                JOIN FETCH r.matchingConfigs 
                WHERE r.glMaintenance.id = :id AND r.status = true
                ORDER BY r.id
                """, MatchingRuleConfig.class)
                .setParameter("id", glMaintenanceId)
                .getResultList();

        List<MatchResult> matches = new ArrayList<>();
        List<ExceptionResult> exceptions = new ArrayList<>();
        Set<Integer> usedCore = new HashSet<>();
        Set<Integer> usedTp = new HashSet<>();


        List<Transactions> coreTxns = persistAll(coreMaps, glMaintenanceId, "CORE", processingDate);
        List<Transactions> tpTxns = persistAll(tpMaps, glMaintenanceId, "THIRDPARTY", processingDate);

        for (MatchingRuleConfig rule : rules) {
            log.info("Applying rule: {}", rule.getMatchingConfigName());

            Map<String, Integer> tpKeyMap = new HashMap<>();
            for (int i = 0; i < tpTxns.size(); i++) {
                if (usedTp.contains(i)) continue;
                String key = buildKey(tpMaps.get(i), rule, false);
                if (key != null) tpKeyMap.put(key, i);
            }

            for (int i = 0; i < coreTxns.size(); i++) {
                if (usedCore.contains(i)) continue;
                String key = buildKey(coreMaps.get(i), rule, true);
                if (key == null) continue;

                Integer tpIdx = tpKeyMap.get(key);
                if (tpIdx != null && !usedTp.contains(tpIdx)) {
                    usedCore.add(i);
                    usedTp.add(tpIdx);

                    Transactions coreTxn = coreTxns.get(i);
                    Transactions tpTxn = tpTxns.get(tpIdx);

                    coreTxn.setStatus(Status.MATCH);
                    tpTxn.setStatus(Status.MATCH);
                    coreTxn.setDescription("MATCHED → " + rule.getMatchingConfigName());
                    tpTxn.setDescription("MATCHED → " + rule.getMatchingConfigName());
                    coreTxn.setMatchDate(new Date());
                    tpTxn.setMatchDate(new Date());

                    MatchResult match = new MatchResult(
                            coreTxn.getId(), tpTxn.getId(), rule.getMatchingConfigName(),
                            extractMatchedFields(coreMaps.get(i), tpMaps.get(tpIdx), rule),
                            dateStr
                    );
                    matches.add(match);
                }
            }
        }


        IntStream.range(0, coreTxns.size()).filter(i -> !usedCore.contains(i)).forEach(i -> {
            Transactions t = coreTxns.get(i);
            t.setStatus(Status.EXCEPTION);
            t.setDescription("NO MATCH FOUND");
            exceptions.add(new ExceptionResult("CORE", t.getRrn(), t.getTranAmount() + "", "No ThirdParty match", coreMaps.get(i)));
        });

        IntStream.range(0, tpTxns.size()).filter(i -> !usedTp.contains(i)).forEach(i -> {
            Transactions t = tpTxns.get(i);
            t.setStatus(Status.EXCEPTION);
            t.setDescription("NO MATCH FOUND");
            exceptions.add(new ExceptionResult("THIRDPARTY", t.getRrn(), t.getTranAmount() + "", "No Core match", tpMaps.get(i)));
        });

        entityManager.flush();

        ReconciliationReport report = new ReconciliationReport(
                glMaintenanceId, gl.getGlName(), dateStr,
                coreMaps.size(), tpMaps.size(),
                matches.size(), exceptions.size(),
                matches, exceptions
        );

        return report;
    }

    private List<Map<String, String>> dtoToMapList(List<?> dtos, Long glId, String type) {
        return dtos.stream().map(dto -> {
            Map<String, String> map = new HashMap<>();
            if (dto instanceof CoreDTO c) {
                map.put("RRN", c.getRrn());
                map.put("AMOUNT", c.getAmount() != null ? c.getAmount().toPlainString() : "");
                map.put("TRAN_TYPE", c.getTranType());
                map.put("PHONE", c.getPhoneNumber());
                map.put("ACCOUNT", c.getAccount());
                map.put("DATE", c.getTranDate() != null ? new SimpleDateFormat("yyyy-MM-dd").format(c.getTranDate()) : "");
            } else if (dto instanceof ThirdPartyDTO t) {
                map.put("RRN", t.getReference());
                map.put("AMOUNT", t.getAmount() != null ? t.getAmount().toPlainString() : "");
                map.put("CARD_NO", t.getCardNumber());
                map.put("PHONE", t.getPhoneNumber());
                map.put("ACCOUNT", t.getAccountNumber());
                map.put("DATE", t.getTransactionDate() != null ? new SimpleDateFormat("yyyy-MM-dd").format(t.getTransactionDate()) : "");
            }
            return map;
        }).toList();
    }

    private List<Transactions> persistAll(List<Map<String, String>> maps, Long glId, String type, Date processingDate) {
        GlMaintenance gl = entityManager.getReference(GlMaintenance.class, glId);
        List<Transactions> list = new ArrayList<>();
        for (Map<String, String> map : maps) {
            Transactions t = new Transactions();
            t.setGlMaintenance(gl);
            t.setSide(type);
            t.setReconDate(processingDate);
            t.setRrn(map.getOrDefault("RRN", ""));
            t.setTranAmount(parseAmount(map.get("AMOUNT")));
            t.setTranType(map.get("TRAN_TYPE"));
            t.setPhoneNumber(map.get("PHONE"));
            t.setSourceAccount(map.get("ACCOUNT"));
            t.setDestinationAccount(map.get("ACCOUNT"));
            t.setCardNumber(map.get("CARD_NO"));
            entityManager.persist(t);
            list.add(t);
        }
        return list;
    }

    private String buildKey(Map<String, String> map, MatchingRuleConfig rule, boolean isCore) {
        StringBuilder sb = new StringBuilder();
        for (MatchingConfig cfg : rule.getMatchingConfigs()) {
            String field = isCore ? cfg.getSourceA() : cfg.getSourceB();
            String val = map.getOrDefault(field, "").trim();
            if (val.isEmpty()) return null;

            if (isNumericField(field)) {
                try {
                    BigDecimal num = new BigDecimal(val);
                    BigDecimal tol = cfg.getTolerance() != null ? new BigDecimal(cfg.getTolerance()) : BigDecimal.ZERO;
                    if (tol.compareTo(BigDecimal.ZERO) > 0) {
                        num = num.subtract(num.remainder(tol));
                    }
                    sb.append(num.stripTrailingZeros().toPlainString());
                } catch (Exception e) { return null; }
            } else {
                sb.append(val.toUpperCase());
            }
            sb.append("|||");
        }
        return sb.toString();
    }

    private Map<String, String> extractMatchedFields(Map<String, String> core, Map<String, String> tp, MatchingRuleConfig rule) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (MatchingConfig cfg : rule.getMatchingConfigs()) {
            fields.put(cfg.getSourceA() + " → " + cfg.getSourceB(),
                    core.getOrDefault(cfg.getSourceA(), "NULL") + " = " +
                            tp.getOrDefault(cfg.getSourceB(), "NULL"));
        }
        return fields;
    }

    private boolean isNumericField(String field) {
        return Set.of("AMOUNT", "TRANAMOUNT", "FEE", "DEBIT", "CREDIT").contains(field.toUpperCase());
    }

    private BigDecimal parseAmount(String s) {
        try { return s != null && !s.isBlank() ? new BigDecimal(s) : BigDecimal.ZERO; }
        catch (Exception e) { return BigDecimal.ZERO; }
    }
}