package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.GFRLineFiltersHelper;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.LineFilterRuleInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.CalculationConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceExtractionMethod;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.IdentifierMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.StaticRowPosition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.SearchDirection;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionLogic;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceSourceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.OpeningBalanceSource;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.w3c.dom.Element;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.text.ParseException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class BalanceBuilderService {

    private final GFRLineFiltersHelper lineFiltersHelper;
    private final DatabaseQueryService databaseQueryService;
    private final TransactionFilterService transactionFilterService;


    public Balances extractBalances(BalanceConfig balanceConfig,
                                    List<TransactionRecord> transactions,
                                    List<String> rawFileLines,
                                    String account,
                                    String delimiter,
                                    List<LineFilterRuleInfo> lineFilters,
                                    LocalDate reconDate,
                                    String glAccount) {
        return extractBalances(balanceConfig, transactions, rawFileLines, account, delimiter, lineFilters, reconDate, null, glAccount);
    }

    /**
     * Full overload: extract balances with reconDate, glMaintenanceId, and glAccount for DATABASE_QUERY source.
     *
     * @param reconDate        The base reconciliation date; combined with each rule's reconDateOffset
     *                         to bind {@code :reconDate} in the query.
     * @param glMaintenanceId  GL Maintenance ID from Step 1 to bind as {@code :glMaintenanceId}.
     * @param glAccount        The GL account number to bind as {@code :glAccount} (legacy).
     */
    public Balances extractBalances(BalanceConfig balanceConfig,
                                    List<TransactionRecord> transactions,
                                    List<String> rawFileLines,
                                    String account,
                                    String delimiter,
                                    List<LineFilterRuleInfo> lineFilters,
                                    LocalDate reconDate,
                                    Long glMaintenanceId,
                                    String glAccount) {
        
        if (balanceConfig == null || !balanceConfig.getEnabled()) {
            log.debug("Balance extraction is disabled");
            return Balances.builder()
                    .account(account)
                    .openingBalance(0.0)
                    .closingBalance(0.0)
                    .build();
        }


        if (Boolean.TRUE.equals(balanceConfig.getUseTransactionFilters())) {
            // Apply FULL line filters to raw file lines, then extract running balance from filtered result.
            // This works correctly for both Preview (where transactions may already be filtered)
            // and Process (where transactions is the full unfiltered set from the entire file).
            List<String> fullyFilteredLines = applyFullLineFilters(rawFileLines, lineFilters, delimiter);
            log.info("[Balance] useTransactionFilters=true — applied full filters: {} lines remain from {} raw",
                    fullyFilteredLines.size(), rawFileLines.size());
            
            // Check if closing balance rule uses CALCULATED source type
            // If so, we need to delegate to the normal extraction flow instead of just using running balance
            BalanceRule closingRule = balanceConfig.getClosingBalanceRule();
            boolean closingIsCalculated = closingRule != null 
                    && closingRule.getEnabled() 
                    && closingRule.getSourceType() == BalanceSourceType.CALCULATED;
            
            if (closingIsCalculated) {
                log.info("[Balance] Closing balance uses CALCULATED source type — delegating to rule-based extraction");
                // For CALCULATED closing balance, we need to:
                // 1. Extract opening balance from filtered lines (first running balance)
                // 2. Calculate closing balance using opening + transactions
                
                double openingBal = 0.0;
                boolean openingExtractionSucceeded = false;
                
                // Extract opening balance using the opening balance rule
                if (balanceConfig.getOpeningBalanceRule() != null && balanceConfig.getOpeningBalanceRule().getEnabled()) {
                    Double extracted = extractSingleBalance(
                            balanceConfig.getOpeningBalanceRule(),
                            transactions,
                            fullyFilteredLines,
                            delimiter,
                            0.0,
                            reconDate,
                            glMaintenanceId,
                            glAccount);
                    if (extracted != null) {
                        openingBal = extracted;
                        openingExtractionSucceeded = true;
                    } else if (balanceConfig.getOpeningBalanceRule().getFallbackValue() != null) {
                        openingBal = balanceConfig.getOpeningBalanceRule().getFallbackValue();
                    }
                }
                
                // Calculate closing balance using the CALCULATED rule
                Double closingBal = extractSingleBalance(
                        closingRule,
                        transactions,
                        fullyFilteredLines,
                        delimiter,
                        openingBal,
                        reconDate,
                        glMaintenanceId,
                        glAccount);
                
                boolean closingExtractionSucceeded = closingBal != null;
                if (closingBal == null) {
                    closingBal = closingRule.getFallbackValue() != null ? closingRule.getFallbackValue() : 0.0;
                }
                
                log.info("[Balance] CALCULATED closing: Opening={}, Closing={}", openingBal, closingBal);
                
                return Balances.builder()
                        .account(account)
                        .openingBalance(openingBal)
                        .closingBalance(closingBal)
                        .openingExtractionSucceeded(openingExtractionSucceeded)
                        .closingExtractionSucceeded(closingExtractionSucceeded)
                        .build();
            }
            
            // Default behavior: Extract first/last running balance from the filtered lines
            BigDecimal firstRunningBal = null;
            BigDecimal lastRunningBal = null;
            
            Integer balColIdx = (balanceConfig.getClosingBalanceRule() != null && balanceConfig.getClosingBalanceRule().getBalanceColumnIndex() != null) 
                    ? balanceConfig.getClosingBalanceRule().getBalanceColumnIndex()
                    : (balanceConfig.getOpeningBalanceRule() != null ? balanceConfig.getOpeningBalanceRule().getBalanceColumnIndex() : null);
            
            if (balColIdx != null && !fullyFilteredLines.isEmpty()) {
                String delim = (delimiter != null && !delimiter.isEmpty()) ? delimiter : ";";
                for (String line : fullyFilteredLines) {
                    String[] cols = line.split(java.util.regex.Pattern.quote(delim), -1);
                    if (balColIdx < cols.length) {
                        Double val = parseNumericValue(cols[balColIdx]);
                        if (val != null) {
                            if (firstRunningBal == null) {
                                firstRunningBal = BigDecimal.valueOf(val);
                            }
                            lastRunningBal = BigDecimal.valueOf(val);
                        }
                    }
                }
                log.info("[Balance] From filtered lines — Opening (first): {}, Closing (last): {}", firstRunningBal, lastRunningBal);
            } else {
                // Fallback: use transaction records' runningBal (works when transactions are pre-filtered in preview)
                log.info("[Balance] No balance column index or no filtered lines, falling back to transaction runningBal");
                for (TransactionRecord txn : transactions) {
                    if (txn.getRunningBal() != null) {
                        if (firstRunningBal == null) {
                            firstRunningBal = txn.getRunningBal();
                        }
                        lastRunningBal = txn.getRunningBal();
                    }
                }
            }
            
            double openingBal = firstRunningBal != null ? firstRunningBal.doubleValue() : 0.0;
            double closingBal = lastRunningBal != null ? lastRunningBal.doubleValue() : 0.0;
            
            log.info("[Balance] From transactions — Opening (first runningBal): {}, Closing (last runningBal): {}", openingBal, closingBal);

            if (balanceConfig.getClosingBalanceRule() != null
                    && Boolean.TRUE.equals(balanceConfig.getClosingBalanceRule().getVerifyClosingBalance())) {
                
                int windowSize = balanceConfig.getClosingBalanceRule().getVerificationWindowSize() != null
                        ? balanceConfig.getClosingBalanceRule().getVerificationWindowSize() : 10;
                int totalTxns = transactions.size();
                windowSize = Math.min(windowSize, totalTxns);
                
                if (windowSize >= 2) {
                    int anchorIndex = totalTxns - windowSize - 1;
                    if (anchorIndex < 0) anchorIndex = 0;

                    for (int i = totalTxns - windowSize; i > 0; i--) {
                        TransactionRecord current = transactions.get(i);
                        TransactionRecord previous = transactions.get(i - 1);
                        
                        if (current.getRunningBal() == null || previous.getRunningBal() == null) continue;
                        
                        BigDecimal txnAmount = getSignedAmountFromTransaction(current);
                        if (txnAmount == null) continue;
                        
                        BigDecimal expected = previous.getRunningBal().add(txnAmount);
                        if (expected.subtract(current.getRunningBal()).abs().compareTo(new BigDecimal("0.01")) <= 0) {
                            anchorIndex = i;
                            break;
                        }
                    }
                    
                    BigDecimal currentBalance = transactions.get(anchorIndex).getRunningBal();
                    if (currentBalance == null) {
                        log.warn("[BalanceVerification] Anchor at index {} has null runningBal, skipping verification", anchorIndex);
                    } else {
                        log.info("[BalanceVerification] Anchor found at index {}: balance={}", anchorIndex, currentBalance);

                        List<TransactionRecord> unresolved = new ArrayList<>(
                                transactions.subList(anchorIndex + 1, totalTxns));
                        
                        log.info("[BalanceVerification] {} unresolved transactions to chain-order", unresolved.size());
                        
                        // Step 3: Iteratively find the next transaction in the chain
                        BigDecimal tolerance = new BigDecimal("0.01");
                        int resolvedCount = 0;
                        
                        while (!unresolved.isEmpty()) {
                            boolean foundNext = false;
                            
                            for (int i = 0; i < unresolved.size(); i++) {
                                TransactionRecord candidate = unresolved.get(i);
                                if (candidate.getRunningBal() == null) continue;
                                
                                BigDecimal txnAmount = getSignedAmountFromTransaction(candidate);
                                if (txnAmount == null) continue;
                                
                                BigDecimal expectedBalance = currentBalance.add(txnAmount);
                                
                                if (expectedBalance.subtract(candidate.getRunningBal()).abs().compareTo(tolerance) <= 0) {
                                    currentBalance = candidate.getRunningBal();
                                    unresolved.remove(i);
                                    resolvedCount++;
                                    foundNext = true;
                                    log.debug("[BalanceVerification] Resolved txn: {} ± {} = {} (matched). {} remaining",
                                            currentBalance, txnAmount, candidate.getRunningBal(), unresolved.size());
                                    break;
                                }
                            }
                            
                            if (!foundNext) {
                                log.warn("[BalanceVerification] Cannot resolve further. {} transactions remain unchained. " +
                                        "Current balance: {}", unresolved.size(), currentBalance);
                                break;
                            }
                        }

                        log.info("[BalanceVerification] Resolution complete: resolved {} transactions. " +
                                "True closing balance: {} (original was: {})", resolvedCount, currentBalance, closingBal);
                        closingBal = currentBalance.doubleValue();
                    }
                }
            }
            
            boolean openingOk = balanceConfig.getOpeningBalanceRule() == null 
                    || !balanceConfig.getOpeningBalanceRule().getEnabled() 
                    || firstRunningBal != null;
            boolean closingOk = balanceConfig.getClosingBalanceRule() == null 
                    || !balanceConfig.getClosingBalanceRule().getEnabled() 
                    || lastRunningBal != null;
            
            return Balances.builder()
                    .account(account)
                    .openingBalance(openingBal)
                    .closingBalance(closingBal)
                    .openingExtractionSucceeded(openingOk)
                    .closingExtractionSucceeded(closingOk)
                    .build();
        }

        List<String> filteredLines = applyLineFilters(rawFileLines, lineFilters, delimiter);
        log.info("[Balance] After preprocessing filters: {} lines (useTransactionFilters=false)", filteredLines.size());
        if (!filteredLines.isEmpty()) {
            log.info("[Balance] First line: '{}'", filteredLines.get(0).length() > 120 ? filteredLines.get(0).substring(0, 120) + "..." : filteredLines.get(0));
            log.info("[Balance] Last line: '{}'", filteredLines.get(filteredLines.size() - 1).length() > 120 ? filteredLines.get(filteredLines.size() - 1).substring(0, 120) + "..." : filteredLines.get(filteredLines.size() - 1));
        }

        double openingBalance = 0.0;
        double closingBalance = 0.0;
        boolean openingExtractionSucceeded = false;
        boolean openingUsedFallback = false;
        boolean closingExtractionSucceeded = false;
        boolean closingUsedFallback = false;

        // Extract opening balance
        if (balanceConfig.getOpeningBalanceRule() != null && balanceConfig.getOpeningBalanceRule().getEnabled()) {
            Double extracted = extractSingleBalance(
                    balanceConfig.getOpeningBalanceRule(),
                    transactions,
                    filteredLines,
                    delimiter,
                    0.0,
                    reconDate,
                    glMaintenanceId,
                    glAccount);

            if (extracted != null) {
                openingBalance = extracted;
                openingExtractionSucceeded = true;
            } else if (balanceConfig.getOpeningBalanceRule().getFallbackValue() != null) {
                openingBalance = balanceConfig.getOpeningBalanceRule().getFallbackValue();
                openingUsedFallback = true;
            } else {
                openingBalance = 0.0;

            }
        }

        // Extract closing balance (pass opening balance for CALCULATED source type)
        if (balanceConfig.getClosingBalanceRule() != null && balanceConfig.getClosingBalanceRule().getEnabled()) {
            Double extracted = extractSingleBalance(
                    balanceConfig.getClosingBalanceRule(),
                    transactions,
                    filteredLines,
                    delimiter,
                    openingBalance,
                    reconDate,
                    glMaintenanceId,
                    glAccount);

            if (extracted != null) {
                closingBalance = extracted;
                closingExtractionSucceeded = true;
            } else if (balanceConfig.getClosingBalanceRule().getFallbackValue() != null) {
                closingBalance = balanceConfig.getClosingBalanceRule().getFallbackValue();
                closingUsedFallback = true;
            } else {
                closingBalance = 0.0;
                // Both flags remain false = total failure
            }
        }

        if (closingExtractionSucceeded && balanceConfig.getClosingBalanceRule() != null
                && Boolean.TRUE.equals(balanceConfig.getClosingBalanceRule().getVerifyClosingBalance())
                && balanceConfig.getClosingBalanceRule().getExtractionMethod() == BalanceExtractionMethod.RUNNING_BALANCE) {
            Double verifiedBalance = verifyAndRecomputeClosingBalance(
                    closingBalance, balanceConfig.getClosingBalanceRule(), filteredLines, delimiter);
            if (verifiedBalance != null) {
                closingBalance = verifiedBalance;
            }
        }

        return Balances.builder()
                .account(account)
                .openingBalance(openingBalance)
                .closingBalance(closingBalance)
                .openingExtractionSucceeded(openingExtractionSucceeded)
                .openingUsedFallback(openingUsedFallback)
                .closingExtractionSucceeded(closingExtractionSucceeded)
                .closingUsedFallback(closingUsedFallback)
                .build();
    }

    /**
     * Apply FULL line filters (including column-based filters) for balance extraction.
     * Used when useTransactionFilters=true — gives balance extraction the same filtered
     * dataset that transaction processing uses.
     */
    private List<String> applyFullLineFilters(List<String> rawLines, List<LineFilterRuleInfo> lineFilters, String delimiter) {
        if (rawLines == null || rawLines.isEmpty()) {
            return new ArrayList<>();
        }
        if (lineFilters == null || lineFilters.isEmpty()) {
            return rawLines;
        }
        try {
            return lineFiltersHelper.applyMultipleFilters(rawLines, lineFilters, delimiter);
        } catch (Exception e) {
            log.error("Error applying full line filters for balance: {}", e.getMessage(), e);
            return rawLines;
        }
    }

    private List<String> applyLineFilters(List<String> rawLines, List<LineFilterRuleInfo> lineFilters, String delimiter) {
        if (rawLines == null || rawLines.isEmpty()) {
            return new ArrayList<>();
        }

        if (lineFilters == null || lineFilters.isEmpty()) {
            log.debug("No line filters to apply");
            return rawLines;
        }

        try {
            return lineFiltersHelper.applyPreProcessingFiltersOnly(rawLines, lineFilters);
        } catch (Exception e) {
            log.error("Error applying line filters: {}", e.getMessage(), e);
            return rawLines; // Return unfiltered lines on error
        }
    }

    public Balances extractBalancesFromXML(BalanceConfig balanceConfig,
                                           List<TransactionRecord> transactions,
                                           List<Element> xmlElements,
                                           XMLFileReader xmlReader,
                                           String account) {
        if (balanceConfig == null || !balanceConfig.getEnabled()) {
            log.debug("Balance extraction is disabled");
            return Balances.builder()
                    .account(account)
                    .openingBalance(0.0)
                    .closingBalance(0.0)
                    .openingExtractionSucceeded(false)
                    .openingUsedFallback(false)
                    .closingExtractionSucceeded(false)
                    .closingUsedFallback(false)
                    .build();
        }

        double openingBalance = 0.0;
        double closingBalance = 0.0;
        boolean openingExtractionSucceeded = false;
        boolean openingUsedFallback = false;
        boolean closingExtractionSucceeded = false;
        boolean closingUsedFallback = false;

        // Extract opening balance
        if (balanceConfig.getOpeningBalanceRule() != null && balanceConfig.getOpeningBalanceRule().getEnabled()) {
            Double extracted = extractSingleBalanceFromXML(
                    balanceConfig.getOpeningBalanceRule(),
                    transactions,
                    xmlElements,
                    xmlReader);
            
            if (extracted != null) {
                openingBalance = extracted;
                openingExtractionSucceeded = true;
            } else if (balanceConfig.getOpeningBalanceRule().getFallbackValue() != null) {
                openingBalance = balanceConfig.getOpeningBalanceRule().getFallbackValue();
                openingUsedFallback = true;
            } else {
                openingBalance = 0.0;
            }
        }

        // Extract closing balance
        if (balanceConfig.getClosingBalanceRule() != null && balanceConfig.getClosingBalanceRule().getEnabled()) {
            Double extracted = extractSingleBalanceFromXML(
                    balanceConfig.getClosingBalanceRule(),
                    transactions,
                    xmlElements,
                    xmlReader);
            
            if (extracted != null) {
                closingBalance = extracted;
                closingExtractionSucceeded = true;
            } else if (balanceConfig.getClosingBalanceRule().getFallbackValue() != null) {
                closingBalance = balanceConfig.getClosingBalanceRule().getFallbackValue();
                closingUsedFallback = true;
            } else {
                closingBalance = 0.0;
            }
        }

        return Balances.builder()
                .account(account)
                .openingBalance(openingBalance)
                .closingBalance(closingBalance)
                .openingExtractionSucceeded(openingExtractionSucceeded)
                .openingUsedFallback(openingUsedFallback)
                .closingExtractionSucceeded(closingExtractionSucceeded)
                .closingUsedFallback(closingUsedFallback)
                .build();
    }
    
    /**
     * Extract a single balance from XML elements
     */
    private Double extractSingleBalanceFromXML(BalanceRule rule,
                                               List<TransactionRecord> transactions,
                                               List<Element> xmlElements,
                                               XMLFileReader xmlReader) {
        if (rule == null || !rule.getEnabled()) {
            return null;
        }

        try {
            if (rule.getExtractionMethod() == BalanceExtractionMethod.RUNNING_BALANCE) {
                // For running balance, still use transactions
                return extractFromTransactions(rule, transactions);
            } else if (rule.getExtractionMethod() == BalanceExtractionMethod.XML_EXTRACTION) {
                // For XML extraction, use XML elements
                return extractFromXMLElements(rule, xmlElements, xmlReader);
            } else {
                log.warn("Unsupported extraction method for XML: {}", rule.getExtractionMethod());
                return rule.getFallbackValue();
            }
        } catch (Exception e) {
            log.error("Error extracting {} balance from XML: {}",
                    rule.getBalanceType(), e.getMessage(), e);
            return rule.getFallbackValue();
        }
    }
    
    /**
     * Extract balance from XML elements using XML_EXTRACTION method
     */
    private Double extractFromXMLElements(BalanceRule rule, List<Element> xmlElements, XMLFileReader xmlReader) {
        if (xmlElements == null || xmlElements.isEmpty()) {
            log.warn("No XML elements available for balance extraction");
            return null;
        }

        String xmlRecordPath = rule.getXmlRecordPath();
        String xmlValuePath = rule.getXmlValuePath();
        String xmlConditionPath = rule.getXmlConditionPath();
        String xmlConditionValue = rule.getXmlConditionValue();

        if (!StringUtils.hasText(xmlValuePath)) {
            log.warn("XML value path not specified for balance extraction");
            return null;
        }

        try {
            // If recordPath is specified, we need to navigate to balance elements separately
            // Otherwise, use the transaction elements directly
            List<Element> balanceElements = xmlElements;
            
            if (StringUtils.hasText(xmlRecordPath)) {
                // Navigate to balance-specific elements (e.g., different from transaction elements)
                // For now, we'll search through existing elements
                // In a full implementation, you might re-parse the document
                log.debug("XML record path specified: {}", xmlRecordPath);
            }

            // Find the matching element
            for (Element element : balanceElements) {
                // Check condition if specified
                if (StringUtils.hasText(xmlConditionPath) && StringUtils.hasText(xmlConditionValue)) {
                    String conditionActualValue = xmlReader.extractElement(element, xmlConditionPath);
                    if (conditionActualValue == null || !conditionActualValue.equals(xmlConditionValue)) {
                        continue; // Skip this element
                    }
                }

                // Extract the balance value
                String valueStr = xmlReader.extractElement(element, xmlValuePath);
                if (StringUtils.hasText(valueStr)) {
                    Double parsed = parseNumericValue(valueStr);
                    if (parsed != null) {
                        return parsed;
                    }
                    log.warn("Failed to parse balance value '{}'", valueStr);
                }
            }

            log.warn("No matching XML element found for balance extraction");
            return null;

        } catch (Exception e) {
            log.error("Error extracting balance from XML: {}", e.getMessage(), e);
            return null;
        }
    }

    public List<Balances> extractMultipleBalances(BalanceConfig balanceConfig,
                                                  List<String> rawFileLines,
                                                  String delimiter) {
        List<Balances> result = new ArrayList<>();

        if (balanceConfig == null || !Boolean.TRUE.equals(balanceConfig.getMultiBalanceMode())) {
            log.debug("Multi-balance mode is not enabled");
            return result;
        }

        Integer identifierCol = balanceConfig.getMultiBalanceIdentifierCol();
        Integer openingCol = balanceConfig.getMultiBalanceOpeningCol();
        Integer closingCol = balanceConfig.getMultiBalanceClosingCol();
        int skipRows = balanceConfig.getMultiBalanceSkipHeaderRows() != null
                ? balanceConfig.getMultiBalanceSkipHeaderRows() : 0;

        if (identifierCol == null) {
            log.warn("Multi-balance mode: identifier column index is not configured");
            return result;
        }

        if (openingCol == null && closingCol == null) {
            log.warn("Multi-balance mode: neither opening nor closing balance column is configured");
            return result;
        }

        if (rawFileLines == null || rawFileLines.isEmpty()) {
            log.warn("Multi-balance mode: no raw file lines available");
            return result;
        }

        String delim = (delimiter != null && !delimiter.isEmpty()) ? delimiter : ";";

        for (int i = skipRows; i < rawFileLines.size(); i++) {
            String line = rawFileLines.get(i);
            if (line == null || line.trim().isEmpty()) {
                continue;
            }

            String[] columns = line.split(java.util.regex.Pattern.quote(delim));

            // Extract identifier
            if (identifierCol >= columns.length) {
                continue;
            }
            String identifier = columns[identifierCol] != null ? columns[identifierCol].trim() : "";
            if (identifier.isEmpty()) {
                continue;
            }

            // Extract opening balance (nullable)
            Double openingBalance = null;
            if (openingCol != null && openingCol < columns.length) {
                openingBalance = parseNumericValue(columns[openingCol]);
            }

            // Extract closing balance (nullable)
            Double closingBalance = null;
            if (closingCol != null && closingCol < columns.length) {
                closingBalance = parseNumericValue(columns[closingCol]);
            }

            // Skip row if we couldn't parse any balance value
            if (openingBalance == null && closingBalance == null) {
                log.trace("Multi-balance mode: skipping row {} — no parseable balance values", i);
                continue;
            }

            Balances balances = Balances.builder()
                    .account(identifier)
                    .openingBalance(openingBalance != null ? openingBalance : 0.0)
                    .closingBalance(closingBalance != null ? closingBalance : 0.0)
                    .openingExtractionSucceeded(openingBalance != null)
                    .closingExtractionSucceeded(closingBalance != null)
                    .build();
            log.info("Account: {}, Opening Balance: {}, Closing Balance: {}", balances.getAccount(), balances.getOpeningBalance(), balances.getClosingBalance());

            result.add(balances);
        }

        log.info("Multi-balance mode: extracted {} balance entries", result.size());
        return result;
    }

    /**
     * Extract a single balance value (either opening or closing)
     *
     * @param rule The balance extraction rule
     * @param transactions List of processed transactions
     * @param rawFileLines Raw file lines
     * @param delimiter Column delimiter
     * @return Extracted balance value or null if extraction fails
     */
    private Double extractSingleBalance(BalanceRule rule,
                                       List<TransactionRecord> transactions,
                                       List<String> rawFileLines,
                                       String delimiter) {
        return extractSingleBalance(rule, transactions, rawFileLines, delimiter, 0.0, null, null, null);
    }

    private Double extractSingleBalance(BalanceRule rule,
                                       List<TransactionRecord> transactions,
                                       List<String> rawFileLines,
                                       String delimiter,
                                       double extractedOpeningBalance,
                                       LocalDate reconDate,
                                       Long glMaintenanceId,
                                       String glAccount) {
        if (rule == null || !rule.getEnabled()) {
            return null;
        }

        try {
            // Check sourceType first (defaults to FILE_EXTRACTION for backward compatibility)
            BalanceSourceType sourceType = rule.getSourceType() != null ? 
                    rule.getSourceType() : BalanceSourceType.FILE_EXTRACTION;

            log.info("[extractSingleBalance] Rule: balanceType={}, sourceType={}, transactionsCount={}, rawLinesCount={}",
                    rule.getBalanceType(), sourceType, 
                    transactions != null ? transactions.size() : 0,
                    rawFileLines != null ? rawFileLines.size() : 0);

            switch (sourceType) {
                case FILE_EXTRACTION:
                    // Use existing extraction methods
                    return extractBalanceFromFile(rule, transactions, rawFileLines, delimiter);

                case DATABASE_QUERY:
                    // Execute database query to get balance
                    return extractBalanceFromDatabaseQuery(rule, reconDate, glMaintenanceId, glAccount);

                case CALCULATED:
                    // Log transaction sample for debugging
                    if (transactions != null && !transactions.isEmpty()) {
                        TransactionRecord sample = transactions.get(0);
                        log.info("[CALCULATED] First transaction sample: tranType='{}', tranAmount={}, rrn='{}'",
                                sample.getTranType(), sample.getTranAmount(), sample.getRrn());
                        if (transactions.size() > 1) {
                            TransactionRecord last = transactions.get(transactions.size() - 1);
                            log.info("[CALCULATED] Last transaction sample: tranType='{}', tranAmount={}, rrn='{}'",
                                    last.getTranType(), last.getTranAmount(), last.getRrn());
                        }
                    }
                    // Calculate balance from filtered transactions
                    return extractBalanceFromCalculation(rule, transactions, rawFileLines, delimiter, extractedOpeningBalance, reconDate, glAccount);

                default:
                    log.warn("Unknown source type: {}", sourceType);
                    return rule.getFallbackValue();
            }
        } catch (Exception e) {
            log.error("Error extracting {} balance: {}", 
                    rule.getBalanceType(), e.getMessage(), e);
            return rule.getFallbackValue();
        }
    }

    /**
     * Extract balance from file using existing extraction methods.
     * This is the legacy/default behavior.
     */
    private Double extractBalanceFromFile(BalanceRule rule, 
                                          List<TransactionRecord> transactions,
                                          List<String> rawFileLines,
                                          String delimiter) {
        // Require extractionMethod for FILE_EXTRACTION
        if (rule.getExtractionMethod() == null) {
            log.warn("Extraction method required for FILE_EXTRACTION source type");
            return rule.getFallbackValue();
        }

        switch (rule.getExtractionMethod()) {
            case RUNNING_BALANCE:
                return extractRunningBalanceFromRawLines(rule, rawFileLines, delimiter);

            case STATIC_VALUE:
                return extractStaticValue(rule, rawFileLines, delimiter);

            case ROW_IDENTIFIER:
                return extractByRowIdentifier(rule, rawFileLines, delimiter);

            case CALCULATION:
                return extractByCalculation(rule, rawFileLines, delimiter);

            case REGEX_EXTRACTION:
                return extractByRegex(rule, rawFileLines, delimiter);
                
            case XML_EXTRACTION:
                log.warn("XML_EXTRACTION method requires XML elements - use extractBalancesFromXML instead");
                return rule.getFallbackValue();

            default:
                log.warn("Unknown extraction method: {}", rule.getExtractionMethod());
                return rule.getFallbackValue();
        }
    }

    /**
     * Extract balance using DATABASE_QUERY source type.
     * 
     * @param rule The balance rule containing the query and parameters
     * @param reconDate Base reconciliation date
     * @param glMaintenanceId GL Maintenance ID from Step 1 (used for :glMaintenanceId parameter)
     * @param glAccount GL account number (legacy, used for :glAccount parameter)
     */
    private Double extractBalanceFromDatabaseQuery(BalanceRule rule, LocalDate reconDate, 
                                                   Long glMaintenanceId, String glAccount) {
        if (!StringUtils.hasText(rule.getDatabaseQuery())) {
            log.warn("Database query required for DATABASE_QUERY source type");
            return rule.getFallbackValue();
        }

        try {
            Map<String, String> queryParams = rule.getQueryParameters();
            int reconDateOffset = resolveReconDateOffset(queryParams);
            
            // Extract sourceType from queryParameters (SOURCE or DESTINATION)
            String sourceType = queryParams != null ? queryParams.get("sourceType") : null;

            log.info("[DATABASE_QUERY] Executing query with glMaintenanceId={}, sourceType={}, glAccount={}, reconDate={}, offset={}",
                    glMaintenanceId, sourceType, glAccount, reconDate, reconDateOffset);

            BigDecimal result = databaseQueryService.executeBalanceQuery(
                    rule.getDatabaseQuery(),
                    glMaintenanceId,
                    sourceType,
                    glAccount,
                    reconDate,
                    reconDateOffset
            );

            if (result != null) {
                log.info("Successfully extracted {} balance from database query: {}",
                        rule.getBalanceType(), result);
                return result.doubleValue();
            } else {
                log.warn("Database query returned null for {} balance", rule.getBalanceType());
                return rule.getFallbackValue();
            }
        } catch (Exception e) {
            log.error("Error executing database query for balance extraction: {}", e.getMessage(), e);
            return rule.getFallbackValue();
        }
    }

    /**
     * Parse {@code reconDateOffset} from the rule's queryParameters map.
     * Defaults to {@code 0} when not present or not parseable.
     */
    private int resolveReconDateOffset(Map<String, String> queryParameters) {
        if (queryParameters == null) return 0;
        String raw = queryParameters.get("reconDateOffset");
        if (!StringUtils.hasText(raw)) return 0;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            log.warn("Invalid reconDateOffset '{}' — defaulting to 0", raw);
            return 0;
        }
    }

    /**
     * Calculate balance from filtered transactions.
     */
    private Double extractBalanceFromCalculation(BalanceRule rule,
                                                 List<TransactionRecord> transactions,
                                                 List<String> rawFileLines,
                                                 String delimiter,
                                                 double extractedOpeningBalance,
                                                 LocalDate reconDate,
                                                 String glAccount) {
        CalculationConfig config = rule.getCalculationConfig();
        if (config == null) {
            log.warn("Calculation config required for CALCULATED source type");
            return rule.getFallbackValue();
        }

        // Log configuration for debugging
        log.info("[CALCULATED] Config: useOpeningBalance={}, openingBalanceSource={}, " +
                 "tranTypeSource={}, debitOperation={}, creditOperation={}, applyTransactionFiltering={}",
                config.getUseOpeningBalance(),
                config.getOpeningBalanceSource(),
                config.getTranTypeSource(),
                config.getDebitOperation(),
                config.getCreditOperation(),
                config.getApplyTransactionFiltering());

        try {
            // STEP 1: Get opening balance
            BigDecimal openingBalance = BigDecimal.ZERO;
            if (config.getUseOpeningBalance() != null && config.getUseOpeningBalance()) {
                openingBalance = getOpeningBalanceForCalculation(rule, transactions, rawFileLines, delimiter, config, extractedOpeningBalance, reconDate, glAccount);
                log.info("[CALCULATED] Opening balance resolved: {}", openingBalance);
            } else {
                log.info("[CALCULATED] useOpeningBalance=false, starting from 0");
            }

            // STEP 2: Filter transactions if configured
            List<TransactionRecord> transactionsToProcess = transactions;
            if (config.getApplyTransactionFiltering() != null && config.getApplyTransactionFiltering() 
                    && rule.getTransactionFilters() != null && !rule.getTransactionFilters().isEmpty()) {
                
                String filterLogic = config.getFilterLogic() != null ? config.getFilterLogic() : "AND";
                transactionsToProcess = transactionFilterService.filterTransactions(
                        transactions,
                        rawFileLines,
                        delimiter,
                        rule.getTransactionFilters(),
                        filterLogic
                );
                log.info("[CALCULATED] Filtered transactions: {} of {} remain after applying {} filter(s) with logic={}",
                        transactionsToProcess.size(), transactions.size(), 
                        rule.getTransactionFilters().size(), filterLogic);
            } else {
                log.info("[CALCULATED] No transaction filtering applied, processing all {} transactions", 
                        transactions != null ? transactions.size() : 0);
            }

            // STEP 3: Calculate balance by applying transaction operations
            BigDecimal calculatedBalance = openingBalance;
            int debitCount = 0, creditCount = 0, skippedCount = 0;
            BigDecimal totalDebits = BigDecimal.ZERO, totalCredits = BigDecimal.ZERO;
            
            for (TransactionRecord transaction : transactionsToProcess) {
                if (transaction.getTranAmount() == null) {
                    skippedCount++;
                    continue;
                }

                BigDecimal amount = transaction.getTranAmount();
                
                // Determine whether this is debit or credit using tranTypeSource config
                boolean isDebit = isDebitTransaction(transaction, config);
                
                // Get the configured operation for this transaction type
                BalanceOperation operation = isDebit ? config.getDebitOperation() : config.getCreditOperation();
                if (operation == null) {
                    // Default: debits subtract, credits add
                    operation = isDebit ? BalanceOperation.SUBTRACT : BalanceOperation.ADD;
                    log.debug("[CALCULATED] Operation was null for {}, defaulting to {}", 
                             isDebit ? "debit" : "credit", operation);
                }

                // Track for logging
                if (isDebit) {
                    debitCount++;
                    totalDebits = totalDebits.add(amount);
                } else {
                    creditCount++;
                    totalCredits = totalCredits.add(amount);
                }

                // Apply the operation
                BigDecimal beforeBalance = calculatedBalance;
                if (operation == BalanceOperation.ADD) {
                    calculatedBalance = calculatedBalance.add(amount);
                } else {
                    calculatedBalance = calculatedBalance.subtract(amount);
                }
                
                // Debug log first few transactions
                if (debitCount + creditCount <= 5) {
                    log.debug("[CALCULATED] Txn: tranType='{}', amount={}, isDebit={}, operation={}, balance: {} -> {}",
                            transaction.getTranType(), amount, isDebit, operation, beforeBalance, calculatedBalance);
                }
            }

            log.info("[CALCULATED] Summary: {} debits (total={}), {} credits (total={}), {} skipped (null amount)",
                    debitCount, totalDebits, creditCount, totalCredits, skippedCount);
            log.info("[CALCULATED] {} balance: Opening={}, Final={} (change={})",
                    rule.getBalanceType(), openingBalance, calculatedBalance, 
                    calculatedBalance.subtract(openingBalance));

            return calculatedBalance.doubleValue();

        } catch (Exception e) {
            log.error("Error calculating balance: {}", e.getMessage(), e);
            return rule.getFallbackValue();
        }
    }

    /**
     * Get opening balance for CALCULATED source type.
     */
    private BigDecimal getOpeningBalanceForCalculation(BalanceRule rule,
                                                       List<TransactionRecord> transactions,
                                                       List<String> rawFileLines,
                                                       String delimiter,
                                                       CalculationConfig config,
                                                       double extractedOpeningBalance,
                                                       LocalDate reconDate,
                                                       String glAccount) {
        OpeningBalanceSource source = config.getOpeningBalanceSource();
        if (source == null) {
            source = OpeningBalanceSource.OPENING_RULE; // Default
        }

        switch (source) {
            case STATIC_VALUE:
                BigDecimal staticValue = config.getStaticOpeningValue();
                if (staticValue != null) {
                    log.debug("Using static opening balance: {}", staticValue);
                    return staticValue;
                } else {
                    log.warn("Static opening value not configured, using 0");
                    return BigDecimal.ZERO;
                }

            case QUERY:
                // Execute separate query for opening balance
                if (!StringUtils.hasText(config.getOpeningBalanceQuery())) {
                    log.warn("Opening balance query not configured");
                    return BigDecimal.ZERO;
                }

                try {
                    int queryOffset = 0;
                    if (config.getOpeningBalanceQueryParameters() != null) {
                        String rawOffset = config.getOpeningBalanceQueryParameters().get("reconDateOffset");
                        if (StringUtils.hasText(rawOffset)) {
                            try { queryOffset = Integer.parseInt(rawOffset.trim()); }
                            catch (NumberFormatException ignore) { /* use 0 */ }
                        }
                    }

                    BigDecimal result = databaseQueryService.executeBalanceQuery(
                            config.getOpeningBalanceQuery(),
                            glAccount,
                            reconDate,
                            queryOffset
                    );

                    if (result != null) {
                        log.debug("Opening balance from query: {}", result);
                        return result;
                    } else {
                        log.warn("Opening balance query returned null");
                        return BigDecimal.ZERO;
                    }
                } catch (Exception e) {
                    log.error("Error executing opening balance query: {}", e.getMessage());
                    return BigDecimal.ZERO;
                }

            case OPENING_RULE:
            default:
                // Use the already-extracted opening balance from the parent extractBalances() flow
                log.info("Using extracted opening balance for calculation: {}", extractedOpeningBalance);
                return BigDecimal.valueOf(extractedOpeningBalance);
        }
    }

    /**
     * Determine if a transaction is a debit based on the tranTypeSource configuration.
     * 
     * When tranTypeSource = "use_step2_config" (default):
     *   Uses the already-resolved tranType on the TransactionRecord (set during Step 2 processing).
     * 
     * When tranTypeSource = "custom":
     *   Uses the customTranTypeConfig to re-evaluate with its own debit/credit identifiers.
     */
    private boolean isDebitTransaction(TransactionRecord transaction, CalculationConfig config) {
        String tranTypeSource = config != null ? config.getTranTypeSource() : null;

        // Handle "custom" tran type source
        if ("custom".equalsIgnoreCase(tranTypeSource) && config.getCustomTranTypeConfig() != null) {
            return isDebitFromCustomConfig(transaction, config.getCustomTranTypeConfig());
        }

        // Default: "use_step2_config" — use the already-resolved tranType on TransactionRecord
        return isDebitFromTranType(transaction);
    }

    /**
     * Determine debit/credit using the already-resolved tranType on TransactionRecord.
     * The tranType is set during Step 2 processing using the global trantypeFilter config.
     */
    private boolean isDebitFromTranType(TransactionRecord transaction) {
        String tranType = transaction.getTranType();
        
        if (tranType != null && !tranType.isEmpty()) {
            String type = tranType.trim().toUpperCase();
            
            // Single-character indicators (most common from trantypeFilter)
            if (type.equals("D")) {
                log.trace("[CALCULATED] TranType='{}' -> DEBIT (exact match 'D')", tranType);
                return true;
            }
            if (type.equals("C")) {
                log.trace("[CALCULATED] TranType='{}' -> CREDIT (exact match 'C')", tranType);
                return false;
            }
            
            // Full word indicators
            if (type.contains("DEBIT") || type.contains("DR") || type.contains("WITHDRAWAL")) {
                log.trace("[CALCULATED] TranType='{}' -> DEBIT (contains keyword)", tranType);
                return true;
            }
            if (type.contains("CREDIT") || type.contains("CR") || type.contains("DEPOSIT")) {
                log.trace("[CALCULATED] TranType='{}' -> CREDIT (contains keyword)", tranType);
                return false;
            }
            
            log.warn("[CALCULATED] TranType='{}' does not match known D/C patterns, falling back to amount sign", tranType);
        } else {
            log.warn("[CALCULATED] TranType is null/empty, falling back to amount sign");
        }

        // Fall back to amount sign (negative = debit, positive = credit)
        BigDecimal amount = transaction.getTranAmount();
        if (amount != null) {
            boolean isDebit = amount.compareTo(BigDecimal.ZERO) < 0;
            log.trace("[CALCULATED] Fallback to amount sign: amount={}, isDebit={}", amount, isDebit);
            return isDebit;
        }

        // Default to credit
        log.trace("[CALCULATED] No tranType or amount, defaulting to CREDIT");
        return false;
    }

    /**
     * Determine debit/credit using a custom tranTypeConfig (same structure as trantypeFilter).
     * Handles: static_type, column, contains, starts_with, ends_with, regex, amount_columns.
     */
    @SuppressWarnings("unchecked")
    private boolean isDebitFromCustomConfig(TransactionRecord transaction, Map<String, Object> customConfig) {
        String identifier = (String) customConfig.getOrDefault("tranTypeIdentifier", "");
        
        switch (identifier.toLowerCase()) {
            case "static_type": {
                String staticType = (String) customConfig.getOrDefault("staticTranType", "CREDIT");
                return "DEBIT".equalsIgnoreCase(staticType) || "D".equalsIgnoreCase(staticType);
            }

            case "amount_columns": {
                // Debit and credit from separate amount columns — check amount sign
                BigDecimal amount = transaction.getTranAmount();
                if (amount != null) {
                    return amount.compareTo(BigDecimal.ZERO) < 0;
                }
                return false;
            }

            case "column":
            case "contains":
            case "starts_with":
            case "ends_with":
            case "regex": {
                // Get the tran type value from the transaction (already resolved by Step 2)
                String tranType = transaction.getTranType();
                if (tranType == null || tranType.isEmpty()) {
                    return false;
                }

                // Check against debit/credit identifiers
                List<String> debitIdentifiers = getStringList(customConfig, "debitIdentifiers");
                List<String> creditIdentifiers = getStringList(customConfig, "creditIdentifiers");
                String debitMethod = (String) customConfig.getOrDefault("debitIdentifierMethod", "EXACT");
                String creditMethod = (String) customConfig.getOrDefault("creditIdentifierMethod", "EXACT");

                if (matchesIdentifiers(tranType, debitIdentifiers, debitMethod)) {
                    return true;
                }
                if (matchesIdentifiers(tranType, creditIdentifiers, creditMethod)) {
                    return false;
                }

                // Fall back to amount sign
                BigDecimal amount = transaction.getTranAmount();
                if (amount != null) {
                    return amount.compareTo(BigDecimal.ZERO) < 0;
                }
                return false;
            }

            default:
                log.warn("Unknown tranTypeIdentifier in custom config: {}", identifier);
                return isDebitFromTranType(transaction);
        }
    }

    /**
     * Extract a list of strings from a Map value (handles both List<String> and String).
     */
    @SuppressWarnings("unchecked")
    private List<String> getStringList(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value instanceof List) {
            return (List<String>) value;
        }
        if (value instanceof String) {
            return List.of(((String) value).split(","));
        }
        return Collections.emptyList();
    }

    /**
     * Check if a value matches any of the identifiers using the specified method.
     */
    private boolean matchesIdentifiers(String value, List<String> identifiers, String method) {
        if (identifiers == null || identifiers.isEmpty()) return false;
        String upperValue = value.trim().toUpperCase();
        
        for (String identifier : identifiers) {
            String upperIdentifier = identifier.trim().toUpperCase();
            boolean matches;
            
            switch (method.toUpperCase()) {
                case "CONTAINS":
                    matches = upperValue.contains(upperIdentifier);
                    break;
                case "STARTS_WITH":
                    matches = upperValue.startsWith(upperIdentifier);
                    break;
                case "ENDS_WITH":
                    matches = upperValue.endsWith(upperIdentifier);
                    break;
                case "REGEX":
                    matches = upperValue.matches(identifier);
                    break;
                case "EXACT":
                default:
                    matches = upperValue.equals(upperIdentifier);
                    break;
            }
            
            if (matches) return true;
        }
        return false;
    }

    /**
     * Extract balance from raw file lines using RUNNING_BALANCE method.
     * This extracts from the first or last line based on balanceType and staticRowPosition.
     * Uses the balanceColumnIndex to identify which column contains the balance.
     */
    private Double extractFromTransactions(BalanceRule rule, List<TransactionRecord> transactions) {
        // RUNNING_BALANCE method should NOT use transactions - it should use raw file lines
        // This is a misnomer - it's actually extracting from raw data at first/last position
        log.warn("RUNNING_BALANCE method called with transactions - this method requires raw file lines");
        return null;
    }

    /**
     * Extract balance from raw file lines at first or last position.
     * This is the correct implementation for RUNNING_BALANCE extraction.
     * Supports conditional filtering based on other column values.
     */
    private Double extractRunningBalanceFromRawLines(BalanceRule rule, List<String> rawLines, String delimiter) {
        if (rawLines == null || rawLines.isEmpty()) {
            log.warn("No raw file lines available for RUNNING_BALANCE extraction");
            return null;
        }

        Integer colIndex = rule.getBalanceColumnIndex();
        if (colIndex == null) {
            log.warn("Balance column index not specified for RUNNING_BALANCE");
            return null;
        }

        // STEP 1: Check if conditional filtering is enabled
        if (rule.getUseConditionalFiltering() != null && rule.getUseConditionalFiltering() 
                && rule.getConditions() != null && !rule.getConditions().isEmpty()) {
            
             return extractRunningBalanceWithConditionalFiltering(rule, rawLines, delimiter, colIndex);
        }

        // STEP 2: Legacy mode - no conditional filtering
        log.debug("Using legacy RUNNING_BALANCE extraction (no conditional filtering)");
        return extractRunningBalanceLegacy(rule, rawLines, delimiter, colIndex);
    }

    /**
     * Extract running balance with conditional filtering
     */
    private Double extractRunningBalanceWithConditionalFiltering(
            BalanceRule rule, List<String> rawLines, String delimiter, Integer balanceColIndex) {
        
        String delim = (delimiter != null && !delimiter.isEmpty()) ? delimiter : "~;~";
        ConditionLogic logic = rule.getConditionLogic() != null ? rule.getConditionLogic() : ConditionLogic.AND;
        SearchDirection direction = rule.getSearchDirection() != null ? rule.getSearchDirection() : 
                (rule.getBalanceType() == BalanceType.OPENING ? SearchDirection.FIRST : SearchDirection.LAST);

        // Log all conditions
        for (int i = 0; i < rule.getConditions().size(); i++) {
            BalanceCondition cond = rule.getConditions().get(i);
        }

        // Filter rows based on conditions
        List<String> filteredLines = new ArrayList<>();
        for (int i = 0; i < rawLines.size(); i++) {
            String line = rawLines.get(i);
            String[] columns = line.split(Pattern.quote(delim));
            
            log.debug("Evaluating row {}: {} columns, Line preview: '{}'", 
                    i, columns.length, line.length() > 100 ? line.substring(0, 100) + "..." : line);
            
            if (evaluateRowConditions(columns, rule.getConditions(), logic)) {
                filteredLines.add(line);
            }
        }

        if (filteredLines.isEmpty()) {
            return rule.getFallbackValue();
        }

        log.info("Filtered {} rows out of {} total rows", filteredLines.size(), rawLines.size());

        // Select row based on search direction
        String selectedLine = direction == SearchDirection.FIRST ? 
                filteredLines.get(0) : filteredLines.get(filteredLines.size() - 1);
        
        int selectedIndex = direction == SearchDirection.FIRST ? 0 : filteredLines.size() - 1;

        String[] columns = selectedLine.split(Pattern.quote(delim));
        
        if (balanceColIndex >= columns.length) {
            return rule.getFallbackValue();
        }

        String rawValue = columns[balanceColIndex];
        Double value = parseNumericValue(rawValue);
        
        return value;
    }

    /**
     * Evaluate if a row matches all/any conditions based on logic
     */
    private boolean evaluateRowConditions(String[] columns, List<BalanceCondition> conditions, ConditionLogic logic) {
        if (logic == ConditionLogic.AND) {
            // All conditions must match
            return conditions.stream().allMatch(cond -> evaluateCondition(columns, cond));
        } else {
            // At least one condition must match
            return conditions.stream().anyMatch(cond -> evaluateCondition(columns, cond));
        }
    }

    /**
     * Evaluate a single condition against a row
     */
    private boolean evaluateCondition(String[] columns, BalanceCondition condition) {
        Integer colIndex = condition.getColumnIndex();
        
        if (colIndex == null || colIndex >= columns.length) {
            log.debug("Column index {} out of bounds (colIndex={}, columns.length={})", colIndex, colIndex, columns.length);
            return false;
        }

        String cellValue = columns[colIndex];
        ConditionMatchType matchType = condition.getMatchType();

        if (matchType == null) {
            log.warn("Match type is null for condition on column {}", colIndex);
            return false;
        }

        boolean result;
        switch (matchType) {
            case IS_EMPTY:
                result = cellValue == null || cellValue.trim().isEmpty();
                log.debug("IS_EMPTY check on column {} - value='{}', result={}", colIndex, cellValue, result);
                return result;
                
            case IS_NOT_EMPTY:
                result = cellValue != null && !cellValue.trim().isEmpty();
                log.debug("IS_NOT_EMPTY check on column {} - value='{}', result={}", colIndex, cellValue, result);
                return result;
                
            case EQUALS:
                String matchValue = condition.getValue();
                if (matchValue == null || cellValue == null) {
                    log.debug("EQUALS check on column {} - matchValue or cellValue is null, result=false", colIndex);
                    return false;
                }
                result = cellValue.trim().equals(matchValue.trim());
                log.debug("EQUALS check on column {} - cellValue='{}', matchValue='{}', result={}", colIndex, cellValue, matchValue, result);
                return result;
                
            case CONTAINS:
                String containsValue = condition.getValue();
                if (containsValue == null || cellValue == null) {
                    log.debug("CONTAINS check on column {} - containsValue or cellValue is null, result=false", colIndex);
                    return false;
                }
                result = cellValue.contains(containsValue);
                log.debug("CONTAINS check on column {} - cellValue='{}', containsValue='{}', result={}", colIndex, cellValue, containsValue, result);
                return result;
                
            case STARTS_WITH:
                String startsValue = condition.getValue();
                if (startsValue == null || cellValue == null) {
                    log.debug("STARTS_WITH check on column {} - startsValue or cellValue is null, result=false", colIndex);
                    return false;
                }
                result = cellValue.startsWith(startsValue);
                log.debug("STARTS_WITH check on column {} - cellValue='{}', startsValue='{}', result={}", colIndex, cellValue, startsValue, result);
                return result;
                
            case ENDS_WITH:
                String endsValue = condition.getValue();
                if (endsValue == null || cellValue == null) {
                    log.debug("ENDS_WITH check on column {} - endsValue or cellValue is null, result=false", colIndex);
                    return false;
                }
                result = cellValue.endsWith(endsValue);
                log.debug("ENDS_WITH check on column {} - cellValue='{}', endsValue='{}', result={}", colIndex, cellValue, endsValue, result);
                return result;
                
            case REGEX:
                String regexPattern = condition.getRegexPattern();
                if (regexPattern == null || cellValue == null) {
                    log.debug("REGEX check on column {} - regexPattern or cellValue is null, result=false", colIndex);
                    return false;
                }
                try {
                    int flags = 0;
                    String regexFlags = condition.getRegexFlags();
                    if (regexFlags != null) {
                        if (regexFlags.contains("i")) flags |= Pattern.CASE_INSENSITIVE;
                        if (regexFlags.contains("m")) flags |= Pattern.MULTILINE;
                        if (regexFlags.contains("s")) flags |= Pattern.DOTALL;
                    }
                    Pattern pattern = Pattern.compile(regexPattern, flags);
                    result = pattern.matcher(cellValue).find();
                    log.debug("REGEX check on column {} - cellValue='{}', pattern='{}', flags='{}', result={}", 
                            colIndex, cellValue, regexPattern, regexFlags, result);
                    return result;
                } catch (Exception e) {
                    log.error("Error evaluating regex pattern '{}' on column {}: {}", regexPattern, colIndex, e.getMessage());
                    return false;
                }
                
            default:
                log.warn("Unknown match type: {} on column {}", matchType, colIndex);
                return false;
        }
    }

    /**
     * Legacy running balance extraction (backward compatible)
     */
    private Double extractRunningBalanceLegacy(BalanceRule rule, List<String> rawLines, String delimiter, Integer colIndex) {
        // Determine which line to use based on staticRowPosition or balanceType
        StaticRowPosition position = rule.getStaticRowPosition();
        if (position == null) {
            // Fallback to balanceType if staticRowPosition not set
            position = (rule.getBalanceType() == BalanceType.OPENING) ?  StaticRowPosition.FIRST : StaticRowPosition.LAST;
        }

        int rowIndex;
        switch (position) {
            case FIRST:
                rowIndex = 0;
                log.debug("Extracting {} balance from FIRST line at column {}", 
                        rule.getBalanceType(), colIndex);
                break;
            case LAST:
                rowIndex = rawLines.size() - 1;
                log.debug("Extracting {} balance from LAST line at column {}", 
                        rule.getBalanceType(), colIndex);
                break;
            case SPECIFIC:
                Integer rowNumber = rule.getStaticRowNumber();
                if (rowNumber == null || rowNumber < 1) {
                    log.warn("Invalid static row number: {}", rowNumber);
                    return null;
                }
                rowIndex = rowNumber - 1; // Convert to 0-based
                log.debug("Extracting {} balance from SPECIFIC line {} at column {}", 
                        rule.getBalanceType(), rowNumber, colIndex);
                break;
            default:
                log.warn("Unknown static row position: {}", position);
                return null;
        }

        if (rowIndex < 0 || rowIndex >= rawLines.size()) {
            log.warn("Row index {} out of bounds (total lines: {})", rowIndex, rawLines.size());
            return null;
        }

        String line = rawLines.get(rowIndex);
        
        // Use provided delimiter or default to semicolon
        String delim = (delimiter != null && !delimiter.isEmpty()) ? delimiter : ";";
        String[] columns = line.split(Pattern.quote(delim));

        if (colIndex >= columns.length) {
            log.warn("Column index {} out of bounds for line {} (columns available: {})", 
                    colIndex, rowIndex, columns.length);
            return null;
        }

        String rawValue = columns[colIndex];
        log.info("RUNNING_BALANCE extraction - Row {}, Column {}, Raw value: '{}', Line: '{}'", 
                rowIndex, colIndex, rawValue, line);
        
        Double value = parseNumericValue(rawValue);
        log.info("Extracted {} balance from row {} column {} - Raw: '{}' -> Parsed: {}", 
                rule.getBalanceType(), rowIndex, colIndex, rawValue, value);
        return value;
    }

    /**
     * Verify and recompute a closing balance extracted via RUNNING_BALANCE method.
     *
     * Problem: Some files have out-of-order transactions at the end due to system commit timing.
     * The "last row balance" may not be the true closing balance.
     *
     * Algorithm:
     * 1. Start from the last row and walk backward within a configurable window
     * 2. For each row, verify: previous_balance ± transaction_amount == current_balance
     * 3. If the chain breaks, the row BEFORE the break is the last verified anchor
     * 4. Recompute from anchor forward: anchor_balance + sum(remaining credits) - sum(remaining debits)
     *
     * If all rows in window are consistent → original balance is correct, return as-is.
     *
     * @param extractedBalance The balance originally extracted from the last row
     * @param rule The balance rule with verification config
     * @param rawLines The raw file lines (after skip_header/footer filtering)
     * @param delimiter Column delimiter
     * @return Verified/recomputed balance, or the original if verification passes
     */
    public Double verifyAndRecomputeClosingBalance(Double extractedBalance, BalanceRule rule,
                                                    List<String> rawLines, String delimiter) {
        if (extractedBalance == null || rawLines == null || rawLines.isEmpty()) {
            return extractedBalance;
        }

        // Guard: only runs when verification is enabled
        if (rule.getVerifyClosingBalance() == null || !rule.getVerifyClosingBalance()) {
            return extractedBalance;
        }

        Integer balanceColIdx = rule.getBalanceColumnIndex();
        if (balanceColIdx == null) {
            log.warn("[BalanceVerification] Balance column index not set, skipping verification");
            return extractedBalance;
        }

        int windowSize = rule.getVerificationWindowSize() != null ? rule.getVerificationWindowSize() : 10;
        windowSize = Math.min(windowSize, rawLines.size());

        if (windowSize < 2) {
            log.debug("[BalanceVerification] Window too small ({}), skipping verification", windowSize);
            return extractedBalance;
        }

        String delim = (delimiter != null && !delimiter.isEmpty()) ? delimiter : ";";
        int totalRows = rawLines.size();
        int windowStart = totalRows - windowSize;

        log.info("[BalanceVerification] Starting verification: windowSize={}, totalRows={}, windowStart={}",
                windowSize, totalRows, windowStart);

        // Step 1: Walk backward and verify chain consistency
        int verifiedAnchorIndex = totalRows - 1; // Assume last row is correct initially
        boolean chainBroken = false;

        for (int i = totalRows - 1; i > windowStart; i--) {
            String currentLine = rawLines.get(i);
            String previousLine = rawLines.get(i - 1);

            String[] currentCols = currentLine.split(java.util.regex.Pattern.quote(delim), -1);
            String[] previousCols = previousLine.split(java.util.regex.Pattern.quote(delim), -1);

            Double currentBalance = safeParseColumn(currentCols, balanceColIdx);
            Double previousBalance = safeParseColumn(previousCols, balanceColIdx);

            if (currentBalance == null || previousBalance == null) {
                log.debug("[BalanceVerification] Null balance at row {} or {}, stopping chain check", i, i - 1);
                verifiedAnchorIndex = i;
                chainBroken = true;
                break;
            }

            Double transactionAmount = getSignedTransactionAmount(currentCols, rule);
            if (transactionAmount == null) {
                log.debug("[BalanceVerification] Cannot determine transaction amount at row {}, stopping", i);
                verifiedAnchorIndex = i;
                chainBroken = true;
                break;
            }

            double expectedBalance = previousBalance + transactionAmount;
            double tolerance = 0.01;

            if (Math.abs(expectedBalance - currentBalance) <= tolerance) {
                // Chain is consistent — keep walking back
                log.trace("[BalanceVerification] Row {} verified: prev={} + txn={} = expected={} vs actual={}",
                        i, previousBalance, transactionAmount, expectedBalance, currentBalance);
            } else {
                // Chain broken! Row i's balance is inconsistent with row i-1
                log.info("[BalanceVerification] Chain BREAK at row {}: prev={} + txn={} = expected={} but actual={}",
                        i, previousBalance, transactionAmount, expectedBalance, currentBalance);
                verifiedAnchorIndex = i - 1;
                chainBroken = true;
                break;
            }
        }

        // Step 2: If chain is fully consistent within window, balance is correct
        if (!chainBroken) {
            log.info("[BalanceVerification] All {} rows in window verified — original balance {} is correct",
                    windowSize, extractedBalance);
            return extractedBalance;
        }

        // Step 3: Recompute from verified anchor forward
        String anchorLine = rawLines.get(verifiedAnchorIndex);
        String[] anchorCols = anchorLine.split(java.util.regex.Pattern.quote(delim), -1);
        Double anchorBalance = safeParseColumn(anchorCols, balanceColIdx);

        if (anchorBalance == null) {
            log.warn("[BalanceVerification] Anchor balance at row {} is null, falling back to extracted balance",
                    verifiedAnchorIndex);
            return extractedBalance;
        }

        log.info("[BalanceVerification] Anchor found at row {}: balance={}. Recomputing from row {} to {}",
                verifiedAnchorIndex, anchorBalance, verifiedAnchorIndex + 1, totalRows - 1);

        double recomputedBalance = anchorBalance;
        for (int i = verifiedAnchorIndex + 1; i < totalRows; i++) {
            String line = rawLines.get(i);
            String[] cols = line.split(java.util.regex.Pattern.quote(delim), -1);

            Double txnAmount = getSignedTransactionAmount(cols, rule);
            if (txnAmount != null) {
                recomputedBalance += txnAmount;
                log.trace("[BalanceVerification] Row {}: txn={}, running={}", i, txnAmount, recomputedBalance);
            } else {
                log.warn("[BalanceVerification] Could not parse transaction amount at row {}, skipping", i);
            }
        }

        log.info("[BalanceVerification] Recomputed closing balance: {} (original was: {}, anchor was: {})",
                recomputedBalance, extractedBalance, anchorBalance);
        return recomputedBalance;
    }

    /**
     * Get signed amount from a TransactionRecord for balance verification.
     * Uses the transaction's own fields (tranAmount, debitAmount, creditAmount, tranType).
     * Credit adds to balance, debit subtracts.
     */
    /**
     * Get signed amount from a TransactionRecord for balance verification.
     * Uses tranAmount + tranType to determine sign.
     * Credit (C) = positive (adds to balance), Debit (D) = negative (subtracts from balance).
     */
    private BigDecimal getSignedAmountFromTransaction(TransactionRecord txn) {
        if (txn == null) return null;
        
        BigDecimal amount = txn.getTranAmount();
        if (amount == null) return null;
        
        String tranType = txn.getTranType();
        if (tranType != null && !tranType.isEmpty()) {
            String type = tranType.trim().toUpperCase();
            if (type.equals("D") || type.equals("DR") || type.contains("DEBIT") || type.contains("WITHDRAWAL")) {
                // Debit subtracts from balance
                return amount.abs().negate();
            }
            if (type.equals("C") || type.equals("CR") || type.contains("CREDIT") || type.contains("DEPOSIT")) {
                // Credit adds to balance
                return amount.abs();
            }
        }
        
        // If no type info, assume the amount is already signed (positive = credit, negative = debit)
        return amount;
    }

    /**
     * Get the signed transaction amount for verification purposes.
     * Uses the verification-specific column configuration on the BalanceRule.
     * 
     * Logic:
     * - If debitColIndex AND creditColIndex are set → split columns mode (debit is negative)
     * - If amountColIndex AND tranTypeColIndex are set → single amount + type indicator mode
     * - If only amountColIndex is set → signed amount mode (already signed)
     */
    private Double getSignedTransactionAmount(String[] columns, BalanceRule rule) {
        Integer debitCol = rule.getVerificationDebitColIndex();
        Integer creditCol = rule.getVerificationCreditColIndex();
        Integer amountCol = rule.getVerificationAmountColIndex();
        Integer tranTypeCol = rule.getVerificationTranTypeColIndex();

        // Mode 1: Split debit/credit columns
        if (debitCol != null && creditCol != null) {
            Double debit = safeParseColumn(columns, debitCol);
            Double credit = safeParseColumn(columns, creditCol);
            
            double debitVal = (debit != null && debit != 0.0) ? debit : 0.0;
            double creditVal = (credit != null && credit != 0.0) ? credit : 0.0;
            
            // Credit adds to balance, debit subtracts
            return creditVal - debitVal;
        }

        // Mode 2: Single amount + transaction type column
        if (amountCol != null && tranTypeCol != null) {
            Double amount = safeParseColumn(columns, amountCol);
            if (amount == null) return null;
            
            String tranType = safeGetColumn(columns, tranTypeCol);
            if (tranType == null || tranType.trim().isEmpty()) return null;
            
            String type = tranType.trim().toUpperCase();
            boolean isDebit = type.equals("D") || type.equals("DR") || type.contains("DEBIT");
            
            return isDebit ? -Math.abs(amount) : Math.abs(amount);
        }

        // Mode 3: Already-signed amount column
        if (amountCol != null) {
            return safeParseColumn(columns, amountCol);
        }

        log.debug("[BalanceVerification] No valid amount column configuration found");
        return null;
    }

    /**
     * Safely parse a numeric value from a column array.
     */
    private Double safeParseColumn(String[] columns, int colIndex) {
        if (colIndex < 0 || colIndex >= columns.length) return null;
        return parseNumericValue(columns[colIndex]);
    }

    /**
     * Safely get a string value from a column array.
     */
    private String safeGetColumn(String[] columns, int colIndex) {
        if (colIndex < 0 || colIndex >= columns.length) return null;
        return columns[colIndex];
    }

    /**
     * Extract from specific row and column position in raw file
     */
    private Double extractStaticValue(BalanceRule rule, List<String> rawLines, String delimiter) {
        Integer colIndex = rule.getStaticColumnIndex();
        StaticRowPosition position = rule.getStaticRowPosition();

        if (colIndex == null || position == null || rawLines == null || rawLines.isEmpty()) {
            log.warn("[STATIC_VALUE] Incomplete config or empty data (colIndex={}, position={}, lines={})",
                    colIndex, position, rawLines == null ? "null" : rawLines.size());
            return null;
        }

        log.info("[STATIC_VALUE] totalLines={}, position={}, colIndex={}", rawLines.size(), position, colIndex);
        log.info("[STATIC_VALUE] firstLine (idx 0): '{}'", rawLines.get(0));
        if (rawLines.size() > 1) {
            log.info("[STATIC_VALUE] lastLine  (idx {}): '{}'", rawLines.size() - 1, rawLines.get(rawLines.size() - 1));
        }

        int rowIndex;
        switch (position) {
            case FIRST:
                rowIndex = 0;
                break;
            case LAST:
                rowIndex = rawLines.size() - 1;
                break;
            case SPECIFIC:
                Integer rowNumber = rule.getStaticRowNumber();
                if (rowNumber == null || rowNumber < 1) {
                    log.warn("[STATIC_VALUE] Invalid static row number: {}", rowNumber);
                    return null;
                }
                rowIndex = rowNumber - 1; // Convert to 0-based
                break;
            default:
                return null;
        }

        if (rowIndex < 0 || rowIndex >= rawLines.size()) {
            log.warn("[STATIC_VALUE] rowIndex={} out of bounds (totalLines={})", rowIndex, rawLines.size());
            return null;
        }

        String line = rawLines.get(rowIndex);
        String delim = (delimiter != null && !delimiter.isEmpty()) ? delimiter : ";";
        String[] columns = line.split(Pattern.quote(delim));

        log.info("[STATIC_VALUE] selectedRow={}, rawLine='{}', columns.length={}", rowIndex, line, columns.length);

        if (colIndex >= columns.length) {
            log.warn("[STATIC_VALUE] colIndex={} out of bounds for row={} (available columns: {})", colIndex, rowIndex, columns.length);
            return null;
        }

        Double value = parseNumericValue(columns[colIndex]);
        log.info("[STATIC_VALUE] extracted row={}, col={}, rawCell='{}', parsed={}", rowIndex, colIndex, columns[colIndex], value);
        return value;
    }

    /**
     * Extract by searching for a row containing a specific identifier
     */
    private Double extractByRowIdentifier(BalanceRule rule, List<String> rawLines, String delimiter) {
        Integer identifierColIndex = rule.getIdentifierColumnIndex();
        Integer valueColIndex = rule.getValueColumnIndex();
        String identifierValue = rule.getIdentifierValue();
        IdentifierMatchType matchType = rule.getIdentifierMatchType();

        if (identifierColIndex == null || valueColIndex == null || !StringUtils.hasText(identifierValue) 
                || rawLines == null || rawLines.isEmpty()) {
            log.warn("Row identifier configuration incomplete or no data");
            return null;
        }

        String delim = (delimiter != null && !delimiter.isEmpty()) ? delimiter : ";";

        for (String line : rawLines) {
            String[] columns = line.split(Pattern.quote(delim));

            if (identifierColIndex >= columns.length) {
                continue;
            }

            String cellValue = columns[identifierColIndex];
            if (cellValue == null) {
                continue;
            }

            boolean matches = matchesIdentifier(cellValue, identifierValue, matchType);
            if (matches) {
                if (valueColIndex >= columns.length) {
                    log.warn("Value column {} out of bounds in matching row", valueColIndex);
                    continue;
                }

                Double value = parseNumericValue(columns[valueColIndex]);
                if (value != null) {
                    log.debug("Found balance in row containing '{}': {}", identifierValue, value);
                    return value;
                }
            }
        }

        log.debug("No row found containing identifier '{}'", identifierValue);
        return null;
    }

    /**
     * Calculate balance from multiple columns using an expression
     */
    private Double extractByCalculation(BalanceRule rule, List<String> rawLines, String delimiter) {
        String expression = rule.getCalculationExpression();
        List<Integer> columnIndexes = rule.getCalculationColumns();

        if (!StringUtils.hasText(expression) || columnIndexes == null || columnIndexes.isEmpty()
                || rawLines == null || rawLines.isEmpty()) {
            log.warn("Calculation configuration incomplete or no data");
            return null;
        }

        // Use appropriate row based on balance type
        int rowIndex = rule.getBalanceType() == BalanceType.OPENING ? 0 : rawLines.size() - 1;
        if (rowIndex < 0 || rowIndex >= rawLines.size()) {
            log.warn("Row index {} out of bounds", rowIndex);
            return null;
        }

        String line = rawLines.get(rowIndex);
        String delim = (delimiter != null && !delimiter.isEmpty()) ? delimiter : ";";
        String[] columns = line.split(Pattern.quote(delim));

        // Replace placeholders {0}, {1}, etc. with actual values
        String evaluableExpression = expression;
        for (int i = 0; i < columnIndexes.size(); i++) {
            Integer colIndex = columnIndexes.get(i);
            if (colIndex >= columns.length) {
                log.warn("Column index {} out of bounds in calculation", colIndex);
                return null;
            }

            Double value = parseNumericValue(columns[colIndex]);
            if (value == null) {
                value = 0.0; // Use 0 for null values in calculations
            }

            evaluableExpression = evaluableExpression.replace("{" + i + "}", value.toString());
        }

        try {
            // Simple arithmetic evaluation
            // For production, use a library like exp4j
            Double result = evaluateSimpleExpression(evaluableExpression);
            log.debug("Calculated balance using expression '{}': {}", expression, result);
            return result;
        } catch (Exception e) {
            log.error("Error evaluating calculation expression '{}': {}", evaluableExpression, e.getMessage());
            return null;
        }
    }

    /**
     * Extract balance using regex pattern
     */
    private Double extractByRegex(BalanceRule rule, List<String> rawLines, String delimiter) {
        String regexPattern = rule.getRegexPattern();
        String flags = rule.getRegexFlags();
        Integer colIndex = rule.getRegexColumnIndex();
        Integer captureGroup = rule.getRegexCaptureGroup();

        log.info("Regex {}", regexPattern);
        log.info("Column {}", colIndex);
        log.info("Capture group {}", captureGroup);

        if (!StringUtils.hasText(regexPattern) || colIndex == null || rawLines == null || rawLines.isEmpty()) {
            log.warn("Regex configuration incomplete or no data");
            return null;
        }

        if (captureGroup == null || captureGroup < 1) {
            captureGroup = 1; // Default to first capture group
        }

        String delim = (delimiter != null && !delimiter.isEmpty()) ? delimiter : ";";

        try {
            // Build regex pattern with flags
            int patternFlags = 0;
            if (StringUtils.hasText(flags)) {
                if (flags.contains("i")) patternFlags |= Pattern.CASE_INSENSITIVE;
                if (flags.contains("m")) patternFlags |= Pattern.MULTILINE;
                if (flags.contains("s")) patternFlags |= Pattern.DOTALL;
            }

            Pattern pattern = Pattern.compile(regexPattern, patternFlags);

            // Search through lines based on balance type
            List<String> searchLines = rule.getBalanceType() == BalanceType.OPENING 
                    ? rawLines 
                    : reverseList(rawLines);

            for (String line : searchLines) {
                String[] columns = line.split(Pattern.quote(delim));

                if (colIndex >= columns.length) {
                    continue;
                }

                String cellValue = columns[colIndex];
                if (cellValue == null) {
                    continue;
                }

                Matcher matcher = pattern.matcher(cellValue);
                if (matcher.find() && matcher.groupCount() >= captureGroup) {
                    String captured = matcher.group(captureGroup);
                    Double value = parseNumericValue(captured);
                    if (value != null) {
                        log.debug("Extracted balance using regex from column {}: {}", colIndex, value);
                        return value;
                    }
                }
            }

            log.debug("No regex match found in column {}", colIndex);
            return null;

        } catch (Exception e) {
            log.error("Error in regex extraction: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Check if a value matches the identifier based on match type
     */
    private boolean matchesIdentifier(String cellValue, String identifierValue, IdentifierMatchType matchType) {
        if (cellValue == null || identifierValue == null) {
            return false;
        }

        switch (matchType) {
            case EQUALS:
                return cellValue.equals(identifierValue);

            case CONTAINS:
                return cellValue.toLowerCase().contains(identifierValue.toLowerCase());

            case STARTS_WITH:
                return cellValue.toLowerCase().startsWith(identifierValue.toLowerCase());

            case ENDS_WITH:
                return cellValue.toLowerCase().endsWith(identifierValue.toLowerCase());

            case REGEX:
                try {
                    return Pattern.compile(identifierValue).matcher(cellValue).find();
                } catch (Exception e) {
                    log.warn("Invalid regex pattern '{}': {}", identifierValue, e.getMessage());
                    return false;
                }

            default:
                return false;
        }
    }

    /**
     * Parse a string value to Double, handling various number formats
     */
    private Double parseNumericValue(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        String original = value.trim();
        
        try {
            // Step 1: Check if it's scientific notation (e.g., 5.4417323928E8)
            // Scientific notation pattern: optional minus, digits, optional decimal, optional exponent
            if (original.matches("-?\\d+(\\.\\d+)?[Ee][+-]?\\d+")) {
                // It's in scientific notation - parse directly
                double result = Double.parseDouble(original);
                log.debug("Parsed scientific notation '{}' -> {}", original, result);
                return result;
            }
            
            // Step 2: Remove currency symbols and whitespace
            String cleaned = original
                    .replaceAll("[^0-9.,\\-]", "") // Keep only digits, comma, period, and minus
                    .trim();

            if (cleaned.isEmpty() || cleaned.equals("-")) {
                return null;
            }

            // Step 3: Determine decimal separator and thousand separator
            // Logic: Last occurrence of . or , is the decimal separator
            int lastComma = cleaned.lastIndexOf(',');
            int lastPeriod = cleaned.lastIndexOf('.');
            
            String normalized;
            if (lastComma > lastPeriod) {
                // Comma is decimal separator (European format: 1.234.567,89)
                normalized = cleaned
                        .replace(".", "")  // Remove thousand separator
                        .replace(",", "."); // Convert decimal separator to period
            } else if (lastPeriod > lastComma) {
                // Period is decimal separator (US format: 1,234,567.89)
                normalized = cleaned.replace(",", ""); // Remove thousand separator
            } else if (lastComma == -1 && lastPeriod == -1) {
                // No separators, just digits
                normalized = cleaned;
            } else {
                // Single separator - need to determine if it's decimal or thousand
                // If only one separator and it has 3 digits after it, it's likely a thousand separator
                // Otherwise, treat as decimal
                if (lastComma >= 0) {
                    String afterComma = cleaned.substring(lastComma + 1);
                    if (afterComma.length() == 3 && !afterComma.contains(".")) {
                        // Likely thousand separator: 1,234
                        normalized = cleaned.replace(",", "");
                    } else {
                        // Likely decimal: 1,23 or 1,2345
                        normalized = cleaned.replace(",", ".");
                    }
                } else {
                    // Only period
                    String afterPeriod = cleaned.substring(lastPeriod + 1);
                    if (afterPeriod.length() == 3 && cleaned.indexOf('.') == lastPeriod) {
                        // Likely thousand separator: 1.234
                        normalized = cleaned.replace(".", "");
                    } else {
                        // Likely decimal: 1.23 or 1.2345
                        normalized = cleaned;
                    }
                }
            }

            // Step 4: Parse using BigDecimal for precision, then convert to Double
            BigDecimal bd = new BigDecimal(normalized);
            double result = bd.doubleValue();
            
            log.debug("Parsed '{}' -> cleaned: '{}' -> normalized: '{}' -> result: {}", 
                    original, cleaned, normalized, result);
            
            return result;
            
        } catch (NumberFormatException e) {
//            log.warn("Failed to parse numeric value: '{}' - {}", original, e.getMessage());
            return null;
        }
    }

    /**
     * Simple expression evaluator for basic arithmetic
     * For production, use a library like exp4j or mXparser
     */
    private Double evaluateSimpleExpression(String expression) {
        // Placeholder - in production, use a proper expression parser library
//        log.warn("Expression evaluation not fully implemented: {}", expression);
        return null;
    }

    /**
     * Reverse a list
     */
    private List<String> reverseList(List<String> original) {
        List<String> reversed = new ArrayList<>(original);
        java.util.Collections.reverse(reversed);
        return reversed;
    }

    /**
     * Get description of balance source for user display
     */
    public String getBalanceSource(BalanceRule rule) {
        if (rule == null) {
            return "Not configured";
        }

        // Check sourceType first for new multi-source balance extraction
        BalanceSourceType sourceType = rule.getSourceType();
        if (sourceType != null) {
            switch (sourceType) {
                case DATABASE_QUERY:
                    return String.format("Database query: %s",
                            rule.getDatabaseQuery() != null ? 
                                    (rule.getDatabaseQuery().length() > 60 ? 
                                            rule.getDatabaseQuery().substring(0, 60) + "..." : rule.getDatabaseQuery()) 
                                    : "N/A");
                case CALCULATED:
                    return "Calculated from filtered transactions";
                case FILE_EXTRACTION:
                    // Fall through to extraction method handling below
                    break;
            }
        }

        // FILE_EXTRACTION source: use extractionMethod
        if (rule.getExtractionMethod() == null) {
            return "Unknown method (no extraction method set)";
        }

        switch (rule.getExtractionMethod()) {
            case RUNNING_BALANCE:
                return String.format("%s transaction balance", 
                        rule.getBalanceType() == BalanceType.OPENING ? "First" : "Last");

            case STATIC_VALUE:
                return String.format("Static value at %s row, column %d", 
                        rule.getStaticRowPosition(), rule.getStaticColumnIndex());

            case ROW_IDENTIFIER:
                return String.format("Row containing \"%s\" in column %d", 
                        rule.getIdentifierValue(), rule.getIdentifierColumnIndex());

            case CALCULATION:
                return String.format("Calculation: %s", rule.getCalculationExpression());

            case REGEX_EXTRACTION:
                return String.format("Regex pattern \"%s\" from column %d", 
                        rule.getRegexPattern(), rule.getRegexColumnIndex());

            default:
                return "Unknown method";
        }
    }
}
