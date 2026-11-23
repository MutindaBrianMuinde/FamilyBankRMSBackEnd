package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.DynamicTransactionRecordBuilder;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileReadResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.RRNBuilderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Service for parsing XML transaction files with support for:
 * - Namespace-aware parsing
 * - Element and attribute extraction
 * - Nested path navigation (e.g., "Document.BkToCstmrStmt.Stmt.Ntry")
 * - Mixed extraction (try element first, fallback to attribute)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class XMLFileReader {

    private final RRNBuilderService rrnBuilderService;
    private final DynamicTransactionRecordBuilder dynamicRecordBuilder;

    /**
     * Parse XML transaction file and extract transaction records
     *
     * @param fileInfo Configuration containing XML paths and extraction rules
     * @param file     XML file to parse
     * @return FileReadResult with parsed transactions and raw XML elements
     */
    public FileReadResult processXMLTransactionFile(ReconTypeFileInfo fileInfo, File file) {
        List<TransactionRecord> transactionRecordList = new ArrayList<>();
        List<Element> rawElements = new ArrayList<>();

        try {
            // Parse the XML document
            Document document = parseXMLFile(file, fileInfo.getNamespace(), fileInfo.getUseNamespace());

            // Navigate to the record path (e.g., "Document.BkToCstmrStmt.Stmt.Ntry")
            List<Element> recordElements = navigateToRecordPath(document, fileInfo.getRecordPath());            // Store raw elements for balance extraction
            rawElements.addAll(recordElements);

            // Extract transactions from each record element
            for (Element recordElement : recordElements) {
                try {
                    TransactionRecord transaction = extractTransactionFromElement(fileInfo, recordElement);
                    if (transaction != null) {
                        transactionRecordList.add(transaction);
                    }
                } catch (Exception e) {
                    log.warn("Failed to extract transaction from XML element: {}", e.getMessage());
                    // Continue processing other records
                }
            }

            return FileReadResult.builder()
                    .transactions(transactionRecordList)
                    .xmlElements(rawElements)  // Store raw elements for balance extraction
                    .build();

        } catch (Exception e) {
            log.error("Error processing XML transaction file: {}", e.getMessage(), e);
            throw new FileReaderException(
                    "Failed to parse XML file: " + e.getMessage()
            );
        }
    }

    /**
     * Parse XML file into a DOM Document
     */
    private Document parseXMLFile(File file, String namespace, Boolean useNamespace)
            throws ParserConfigurationException, IOException, SAXException {

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();

        // Enable namespace awareness if needed
        if (Boolean.TRUE.equals(useNamespace)) {
            factory.setNamespaceAware(true);
        }

        // Disable DTD validation and external entities for security
        factory.setValidating(false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);

        DocumentBuilder builder = factory.newDocumentBuilder();
        return builder.parse(file);
    }

    /**
     * Navigate to the record path in the XML document
     * Example: "Document.BkToCstmrStmt.Stmt.Ntry" returns all Ntry elements
     * Handles namespace-aware elements (e.g., Saa:DataPDU)
     * Supports nested structures where first path element may not be the root
     */
    private List<Element> navigateToRecordPath(Document document, String recordPath) {
        if (recordPath == null || recordPath.trim().isEmpty()) {
            throw new FileReaderException("Record path is required for XML parsing");
        }

        String[] pathParts = recordPath.split("\\.");
        List<Element> currentElements = new ArrayList<>();

        // Check if first path part matches the root element
        int startIndex = 0;
        String rootName = document.getDocumentElement().getNodeName();
        String rootLocalName = document.getDocumentElement().getLocalName();

        if (rootName.equals(pathParts[0]) || (rootLocalName != null && rootLocalName.equals(pathParts[0]))) {
            // Path starts with root - begin from root
            currentElements.add(document.getDocumentElement());
            startIndex = 1;
        } else {
            // First path part is NOT root - search recursively for it
            List<Element> foundStartElements = findElementsByTagNameRecursive(document.getDocumentElement(), pathParts[0]);
            if (foundStartElements.isEmpty()) {
                log.warn("Starting element '{}' not found in document (root is '{}')", pathParts[0], rootName);
                return Collections.emptyList();
            }
            currentElements.addAll(foundStartElements);
            startIndex = 1;
            log.debug("Found {} starting element(s) for '{}'", foundStartElements.size(), pathParts[0]);
        }

        // Navigate through remaining path
        for (int i = startIndex; i < pathParts.length; i++) {
            String tagName = pathParts[i];
            List<Element> nextElements = new ArrayList<>();

            for (Element currentElement : currentElements) {
                // Try multiple approaches to find elements (namespace-aware)
                List<Element> found = findElementsByTagName(currentElement, tagName);
                nextElements.addAll(found);
            }

            currentElements = nextElements;

            if (currentElements.isEmpty()) {
                log.warn("No elements found at path segment: {} (full path: {})", tagName, recordPath);
                break;
            }
        }

        log.debug("Found {} elements at record path: {}", currentElements.size(), recordPath);
        return currentElements;
    }

    /**
     * Recursively search for elements by tag name throughout the document tree
     * Used when the first path element is not the root element
     */
    private List<Element> findElementsByTagNameRecursive(Element parent, String tagName) {
        List<Element> results = new ArrayList<>();

        // Check direct children first
        List<Element> directChildren = findElementsByTagName(parent, tagName);
        results.addAll(directChildren);

        // If found in direct children, return them
        if (!results.isEmpty()) {
            return results;
        }

        // Recursively search all child elements
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node instanceof Element) {
                List<Element> childResults = findElementsByTagNameRecursive((Element) node, tagName);
                results.addAll(childResults);
            }
        }

        return results;
    }

    /**
     * Find elements by tag name with namespace awareness
     * Tries multiple approaches: exact match, namespace prefix match, local name match
     * Searches ALL descendants (not just direct children) to match Angular behavior
     */
    private List<Element> findElementsByTagName(Element parent, String tagName) {
        List<Element> results = new ArrayList<>();

        if (log.isDebugEnabled()) {
            log.debug("Finding elements with tagName='{}' under parent='{}'", tagName, parent.getNodeName());
        }

        // Try exact match first - get ALL descendants (like Angular's getElementsByTagName)
        NodeList exactMatch = parent.getElementsByTagName(tagName);
        for (int i = 0; i < exactMatch.getLength(); i++) {
            Node node = exactMatch.item(i);
            if (node instanceof Element) {
                results.add((Element) node);
            }
        }

        if (!results.isEmpty()) {
            if (log.isDebugEnabled()) {
                log.debug("Found {} element(s) via exact match for '{}'", results.size(), tagName);
            }
            return results;
        }

        // Try with namespace prefix if tag contains colon
        if (tagName.contains(":")) {
            String localName = tagName.substring(tagName.indexOf(":") + 1);
            NodeList localMatch = parent.getElementsByTagName(localName);
            for (int i = 0; i < localMatch.getLength(); i++) {
                Node node = localMatch.item(i);
                if (node instanceof Element) {
                    results.add((Element) node);
                }
            }

            if (!results.isEmpty()) {
                return results;
            }
        }

        // Try matching by local name (strip namespace prefix)
        NodeList allChildren = parent.getChildNodes();
        if (log.isDebugEnabled()) {
            log.debug("Trying manual iteration for '{}', parent has {} child nodes", tagName, allChildren.getLength());
        }

        for (int i = 0; i < allChildren.getLength(); i++) {
            Node node = allChildren.item(i);
            if (node instanceof Element element) {
                String localName = element.getLocalName() != null ? element.getLocalName() : element.getNodeName();

                if (log.isDebugEnabled()) {
                    log.debug("Child {}: nodeName='{}', localName='{}', namespace='{}'",
                            i, element.getNodeName(), element.getLocalName(), element.getNamespaceURI());
                }

                // Remove namespace prefix if present
                if (localName.contains(":")) {
                    localName = localName.substring(localName.indexOf(":") + 1);
                }

                String searchName = tagName.contains(":") ? tagName.substring(tagName.indexOf(":") + 1) : tagName;

                if (localName.equals(searchName)) {
                    results.add(element);
                    if (log.isDebugEnabled()) {
                        log.debug("MATCH FOUND: localName='{}' matches searchName='{}'", localName, searchName);
                    }
                }
            }
        }

        if (log.isDebugEnabled()) {
            log.debug("Total matches found for '{}': {}", tagName, results.size());
        }

        return results;
    }

    /**
     * Extract a transaction record from an XML element using column configurations.
     * Uses 3-step pattern: (1) extract raw amount, (2) extract base trantype, (3) apply negative handling.
     * All amounts are stored as absolute values; trantype is adjusted by the negative handling strategy.
     */
    private TransactionRecord extractTransactionFromElement(ReconTypeFileInfo fileInfo, Element recordElement) {
        Map<String, ColumnConfig> columnConfigs = fileInfo.getColumnConfigs();

        if (columnConfigs == null || columnConfigs.isEmpty()) {
            throw new FileReaderException("Column configurations are required for XML parsing");
        }

        // Log the record element being processed
        if (log.isDebugEnabled()) {
            log.debug("Extracting transaction from element: {}", recordElement.getNodeName());
        }

        // Step 1: Extract raw amount (may be negative)
        BigDecimal rawAmount = extractRawAmountFromXML(fileInfo, recordElement, columnConfigs);

        // Step 2: Extract base transaction type using configured identification strategy
        String baseTranType = extractTranTypeFromXML(fileInfo, recordElement, columnConfigs);

        // Step 3: Apply negative amount handling to determine final trantype
        String tranType = applyNegativeAmountHandling(rawAmount, baseTranType, fileInfo);

        // Final amount is always stored as absolute value
        BigDecimal amount = (rawAmount != null) ? rawAmount.abs() : null;

        // Extract RRN using the reference pipeline
        boolean mappedCombine = usesMappedColumnCombine(fileInfo);
        String rrn = mappedCombine ? null : extractRRNFromXML(fileInfo, recordElement);

        // Extract all field values
        String solId = extractXMLValue(recordElement, columnConfigs.get("solId"));
        String customerAccount = extractXMLValue(recordElement, columnConfigs.get("accountNumber"));
        String tranId = extractXMLValue(recordElement, columnConfigs.get("tranId"));
        String tranDate = extractXMLValue(recordElement, columnConfigs.get("tranDate"));

        // Log extracted key values for debugging
        if (log.isDebugEnabled()) {
            log.debug("Extracted values - RRN: {}, tranId: {}, tranDate: {}, amount: {}, tranType: {}",
                    rrn, tranId, tranDate, amount, tranType);
        }

        TransactionRecord record = TransactionRecord.builder()
                .rrn(rrn)
                .solId(solId)
                .customerAccount(customerAccount)
                .accountNumber(extractXMLValue(recordElement, columnConfigs.get("accountNumber")))
                .glAccount(extractXMLValue(recordElement, columnConfigs.get("glAccount")))
                .statementAccount(extractXMLValue(recordElement, columnConfigs.get("statementAccount")))
                .tranId(tranId)
                .tranDate(tranDate)
                .valueDate(extractXMLValue(recordElement, columnConfigs.get("valueDate")))
                .processedDate(extractXMLValue(recordElement, columnConfigs.get("processedDate")))
                .tranParticular(extractXMLValue(recordElement, columnConfigs.get("tranParticular")))
                .tranParticular2(extractXMLValue(recordElement, columnConfigs.get("tranParticular2")))
                .transactionCurrency(extractXMLValue(recordElement, columnConfigs.get("transactionCurrency")))
                .accountCurrency(extractXMLValue(recordElement, columnConfigs.get("accountCurrency")))
                .refCurrency(extractXMLValue(recordElement, columnConfigs.get("refCurrency")))
                .refNum(extractXMLValue(recordElement, columnConfigs.get("refNum")))
                .tranRemarks(extractXMLValue(recordElement, columnConfigs.get("tranRemarks")))
                .serialNumber(extractXMLValue(recordElement, columnConfigs.get("serialNumber")))
                .tranAmount(amount) 
                .totalAmount(extractXMLBigDecimal(recordElement, columnConfigs.get("totalAmount")))
                .feeAmount(extractXMLBigDecimal(recordElement, columnConfigs.get("feeAmount")))
                .commissionAmount(extractXMLBigDecimal(recordElement, columnConfigs.get("commissionAmount")))
                .fxAmount(extractXMLBigDecimal(recordElement, columnConfigs.get("fxAmount")))
                .runningBal(extractXMLBigDecimal(recordElement, columnConfigs.get("runningBal")))
                .tranType(tranType)
                .tranStatus(extractXMLValue(recordElement, columnConfigs.get("tranStatus")))
                .invoiceId(extractXMLValue(recordElement, columnConfigs.get("invoiceId")))
                .consumerId(extractXMLValue(recordElement, columnConfigs.get("consumerId")))
                .tranEventCode(extractXMLValue(recordElement, columnConfigs.get("tranEventCode")))
                .paymentTrackingId(extractXMLValue(recordElement, columnConfigs.get("paymentTrackingId")))
                .channel(extractXMLValue(recordElement, columnConfigs.get("channel")))
                .rate(extractXMLBigDecimal(recordElement, columnConfigs.get("rate")))
                .refCurrency(extractXMLValue(recordElement, columnConfigs.get("refCurrency") ))
                .phoneNumber(extractXMLValue(recordElement, columnConfigs.get("phoneNumber")))
                .cardNumber(extractXMLValue(recordElement, columnConfigs.get("cardNumber")))
                .agentCode(extractXMLValue(recordElement, columnConfigs.get("agentCode")))
                .branch(extractXMLValue(recordElement, columnConfigs.get("branchCode")))  // legacy field
                .branchCode(extractXMLValue(recordElement, columnConfigs.get("branchCode")))
                .finResponseCode(extractXMLValue(recordElement, columnConfigs.get("finResponseCode")))
                // Generic columns A-E (numeric)
                .columnA(extractXMLBigDecimal(recordElement, columnConfigs.get("columnA")))
                .columnB(extractXMLBigDecimal(recordElement, columnConfigs.get("columnB")))
                .columnC(extractXMLBigDecimal(recordElement, columnConfigs.get("columnC")))
                .columnD(extractXMLBigDecimal(recordElement, columnConfigs.get("columnD")))
                .columnE(extractXMLBigDecimal(recordElement, columnConfigs.get("columnE")))
                // Generic columns F-Z (string)
                .columnF(extractXMLValue(recordElement, columnConfigs.get("columnF")))
                .columnG(extractXMLValue(recordElement, columnConfigs.get("columnG")))
                .columnH(extractXMLValue(recordElement, columnConfigs.get("columnH")))
                .columnI(extractXMLValue(recordElement, columnConfigs.get("columnI")))
                .columnJ(extractXMLValue(recordElement, columnConfigs.get("columnJ")))
                .columnK(extractXMLValue(recordElement, columnConfigs.get("columnK")))
                .columnL(extractXMLValue(recordElement, columnConfigs.get("columnL")))
                .columnM(extractXMLValue(recordElement, columnConfigs.get("columnM")))
                .columnN(extractXMLValue(recordElement, columnConfigs.get("columnN")))
                .columnO(extractXMLLocalDateTime(recordElement, columnConfigs.get("columnO")))
                .columnP(extractXMLLocalDateTime(recordElement, columnConfigs.get("columnP")))
                .columnQ(extractXMLLocalDateTime(recordElement, columnConfigs.get("columnQ")))
                .columnR(extractXMLLocalDateTime(recordElement, columnConfigs.get("columnR")))
                .columnS(extractXMLBoolean(recordElement, columnConfigs.get("columnS")))
                .columnT(extractXMLBoolean(recordElement, columnConfigs.get("columnT")))
                .columnU(extractXMLLong(recordElement, columnConfigs.get("columnU")))
                .columnV(extractXMLInteger(recordElement, columnConfigs.get("columnV")))
                .columnW(extractXMLValue(recordElement, columnConfigs.get("columnW")))
                .columnX(extractXMLValue(recordElement, columnConfigs.get("columnX")))
                .columnY(extractXMLValue(recordElement, columnConfigs.get("columnY")))
                .columnZ(extractXMLValue(recordElement, columnConfigs.get("columnZ")))
                .build();

        if (mappedCombine) {
            Map<String, String> mappedValues = new HashMap<>();
            fileInfo.getReferencePipeline().getRules().stream()
                    .filter(rule -> "MAPPED_COLUMNS".equalsIgnoreCase(rule.getCombineSource()))
                    .map(rule -> rule.getMappedColumns())
                    .filter(Objects::nonNull)
                    .flatMap(List::stream)
                    .filter(Objects::nonNull)
                    .distinct()
                    .forEach(columnName -> mappedValues.put(
                            columnName, dynamicRecordBuilder.getFieldValueAsString(record, columnName)));
            record.setRrn(rrnBuilderService.extractRRNFromXML(
                    fileInfo.getReferencePipeline(), recordElement, this, mappedValues));
        }

        return record;
    }

    private boolean usesMappedColumnCombine(ReconTypeFileInfo fileInfo) {
        return fileInfo.getReferencePipeline() != null &&
                fileInfo.getReferencePipeline().getRules() != null &&
                fileInfo.getReferencePipeline().getRules().stream()
                        .anyMatch(rule -> "MAPPED_COLUMNS".equalsIgnoreCase(rule.getCombineSource()));
    }

    /**
     * Extract RRN from XML element using reference pipeline
     */
    private String extractRRNFromXML(ReconTypeFileInfo fileInfo, Element recordElement) {
        if (fileInfo.getReferencePipeline() == null) {
            log.warn("No reference pipeline configured - RRN will be null for all transactions");
            return null;
        }

        if (fileInfo.getReferencePipeline().getRules() == null ||
            fileInfo.getReferencePipeline().getRules().isEmpty()) {
            log.warn("Reference pipeline has no rules - RRN will be null for all transactions");
            return null;
        }

        String rrn = rrnBuilderService.extractRRNFromXML(
                fileInfo.getReferencePipeline(),
                recordElement,
                this
        );

        if (log.isDebugEnabled()) {
            if (rrn == null) {
                log.debug("RRN extraction returned null - check rule configuration and XML paths");
            } else {
                log.debug("Successfully extracted RRN from XML: {}", rrn);
            }
        }

        return rrn;
    }

    /**
     * Extract raw amount from XML without sign manipulation.
     * For dual format: returns the non-zero column value as-is.
     * For signed/default: returns the raw parsed value (may be negative).
     */
    private BigDecimal extractRawAmountFromXML(ReconTypeFileInfo fileInfo, Element recordElement,
                                               Map<String, ColumnConfig> columnConfigs) {
        String amountFormat = fileInfo.getAmountFormat();

        if ("dual".equalsIgnoreCase(amountFormat)) {
            ColumnConfig debitConfig = columnConfigs.get("debitAmount");
            ColumnConfig creditConfig = columnConfigs.get("creditAmount");

            String debitValue = extractXMLValue(recordElement, debitConfig);
            String creditValue = extractXMLValue(recordElement, creditConfig);

            BigDecimal debit = toBigDecimal(debitValue);
            BigDecimal credit = toBigDecimal(creditValue);

            // Return whichever column has a non-zero absolute value
            if (debit != null && debit.abs().compareTo(BigDecimal.ZERO) > 0) {
                return debit;
            } else if (credit != null && credit.abs().compareTo(BigDecimal.ZERO) > 0) {
                return credit;
            }
            return BigDecimal.ZERO;

        } else {
            // signed or single_with_type — single amount column
            ColumnConfig amountConfig = columnConfigs.get("tranAmount");
            if (amountConfig == null) {
                amountConfig = columnConfigs.get("amount");
            }
            String amountValue = extractXMLValue(recordElement, amountConfig);
            BigDecimal parsed = toBigDecimal(amountValue);
            return parsed != null ? parsed : BigDecimal.ZERO;
        }
    }

    /**
     * Extract amount from XML based on amountFormat configuration.
     * @deprecated Use {@link #extractRawAmountFromXML} + abs() instead.
     */
    @Deprecated
    private BigDecimal extractAmountFromXML(ReconTypeFileInfo fileInfo, Element recordElement,
                                            Map<String, ColumnConfig> columnConfigs) {
        String amountFormat = fileInfo.getAmountFormat();

        if ("dual".equalsIgnoreCase(amountFormat)) {
            // Dual column format: separate debit and credit columns
            ColumnConfig debitConfig = columnConfigs.get("debitAmount");
            ColumnConfig creditConfig = columnConfigs.get("creditAmount");

            String debitValue = extractXMLValue(recordElement, debitConfig);
            String creditValue = extractXMLValue(recordElement, creditConfig);

            return parseDualAmount(debitValue, creditValue);

        } else if ("signed".equalsIgnoreCase(amountFormat)) {
            // Signed format: single column with negative for debits
            // Try "tranAmount" first (standard naming), fallback to "amount" for backward compatibility
            ColumnConfig amountConfig = columnConfigs.get("tranAmount");
            if (amountConfig == null) {
                amountConfig = columnConfigs.get("amount");
            }
            String amountValue = extractXMLValue(recordElement, amountConfig);
            return toBigDecimal(amountValue);

        } else {
            // Default: single_with_type - single amount column
            // Try "tranAmount" first (standard naming), fallback to "amount" for backward compatibility
            ColumnConfig amountConfig = columnConfigs.get("tranAmount");
            if (amountConfig == null) {
                amountConfig = columnConfigs.get("amount");
            }
            String amountValue = extractXMLValue(recordElement, amountConfig);
            return toBigDecimal(amountValue);
        }
    }

    /**
     * Extract transaction type from XML using tranType filter configuration
     * Applies the same filtering logic as delimited/fixed-width files for consistency
     */
    private String extractTranTypeFromXML(ReconTypeFileInfo fileInfo, Element recordElement,
                                          Map<String, ColumnConfig> columnConfigs) {
        String trantypeIdentifier = fileInfo.getTrantypeIdentifier();

        // Always use trantype filter configuration if available
        if (trantypeIdentifier != null && !trantypeIdentifier.isEmpty()) {
            return applyTranTypeFilter(fileInfo, recordElement, columnConfigs);
        }

        // No trantype filter configured - extract from tranType column if available
        ColumnConfig tranTypeConfig = columnConfigs.get("tranType");
        if (tranTypeConfig != null) {
            return extractXMLValue(recordElement, tranTypeConfig);
        }

        return null;
    }

    /**
     * Apply tranType filter rules to determine transaction type.
     * Supports array-based debit/credit identifiers and per-side identification methods.
     *
     * For amount_columns: delegates directly (no identifiers involved).
     * For identifier-based methods (column, contains, starts_with, ends_with, regex):
     *   - Check debit identifiers using debitIdentifierMethod (fallback: tranTypeIdentifier)
     *   - Check credit identifiers using creditIdentifierMethod (fallback: tranTypeIdentifier)
     *   - If neither matches, apply unmatchedTranType fallback
     */
    private String applyTranTypeFilter(ReconTypeFileInfo fileInfo, Element recordElement,
                                       Map<String, ColumnConfig> columnConfigs) {
        String identifier = fileInfo.getTrantypeIdentifier();

        if (identifier == null) {
            return null;
        }

        String normalizedIdentifier = identifier.toLowerCase().trim();

        // amount_columns: no per-side logic needed
        if ("amount_columns".equals(normalizedIdentifier)) {
            ColumnConfig debitConfig = columnConfigs.get("debitAmount");
            ColumnConfig creditConfig = columnConfigs.get("creditAmount");

            String debitValue = extractXMLValue(recordElement, debitConfig);
            String creditValue = extractXMLValue(recordElement, creditConfig);

            BigDecimal debit = toBigDecimal(debitValue);
            BigDecimal credit = toBigDecimal(creditValue);

            if (debit != null && debit.abs().compareTo(BigDecimal.ZERO) > 0) {
                return "D";
            } else if (credit != null && credit.abs().compareTo(BigDecimal.ZERO) > 0) {
                return "C";
            }
            return null;
        }

        // Identifier-based methods: use per-side method dispatch
        String debitMethod = fileInfo.getDebitIdentifierMethod();
        String creditMethod = fileInfo.getCreditIdentifierMethod();

        // Fall back to global tranTypeIdentifier if per-side method not set
        if (debitMethod == null || debitMethod.trim().isEmpty()) {
            debitMethod = normalizedIdentifier;
        }
        if (creditMethod == null || creditMethod.trim().isEmpty()) {
            creditMethod = normalizedIdentifier;
        }

        java.util.List<String> debitIds = getEffectiveDebitIdentifiers(fileInfo);
        java.util.List<String> creditIds = getEffectiveCreditIdentifiers(fileInfo);

        // Check debit identifiers using debit-side method
        if (!debitIds.isEmpty() && matchXMLIdentifiersWithMethod(recordElement, fileInfo, columnConfigs, debitIds, debitMethod)) {
            return "D";
        }

        // Check credit identifiers using credit-side method
        if (!creditIds.isEmpty() && matchXMLIdentifiersWithMethod(recordElement, fileInfo, columnConfigs, creditIds, creditMethod)) {
            return "C";
        }

        // No match — apply unmatched fallback
        return resolveUnmatchedTranType(fileInfo);
    }

    /**
     * Generic identifier matching for XML using a specified method.
     * Used by applyTranTypeFilter to check each side (debit/credit) independently.
     *
     * @param identifiers list of identifier strings to check
     * @param method      one of: column, contains, starts_with, ends_with, regex
     * @return true if the XML element value matches any identifier using the specified method
     */
    private boolean matchXMLIdentifiersWithMethod(Element recordElement, ReconTypeFileInfo fileInfo,
                                                   Map<String, ColumnConfig> columnConfigs,
                                                   java.util.List<String> identifiers, String method) {
        if (identifiers == null || identifiers.isEmpty()) {
            return false;
        }

        String normalizedMethod = method.toLowerCase().trim();

        switch (normalizedMethod) {
            case "column": {
                String colName = fileInfo.getTrantypeColName();
                if (colName == null || colName.isEmpty()) {
                    colName = "tranType";
                }
                ColumnConfig tranTypeConfig = columnConfigs.get(colName);
                String tranTypeValue = extractXMLValue(recordElement, tranTypeConfig);
                if (tranTypeValue == null || tranTypeValue.trim().isEmpty()) return false;
                return matchesAnyIdentifier(tranTypeValue.trim(), identifiers);
            }

            case "contains":
            case "starts_with":
            case "ends_with":
            case "regex": {
                // Get text content from configured column or full element
                String text = null;
                String trantypeColName = fileInfo.getTrantypeColName();
                if (trantypeColName != null && !trantypeColName.isEmpty()) {
                    ColumnConfig colConfig = columnConfigs.get(trantypeColName);
                    text = extractXMLValue(recordElement, colConfig);
                }
                if (text == null || text.isEmpty()) {
                    text = getElementTextContent(recordElement);
                }
                if (text == null || text.isEmpty()) return false;

                String upperText = text.toUpperCase();
                for (String id : identifiers) {
                    if (id == null || id.isEmpty()) continue;
                    switch (normalizedMethod) {
                        case "contains":
                            if (upperText.contains(id.toUpperCase())) return true;
                            break;
                        case "starts_with":
                            if (upperText.startsWith(id.toUpperCase())) return true;
                            break;
                        case "ends_with":
                            if (upperText.endsWith(id.toUpperCase())) return true;
                            break;
                        case "regex":
                            try {
                                if (java.util.regex.Pattern.compile(id, java.util.regex.Pattern.CASE_INSENSITIVE)
                                        .matcher(text).find()) return true;
                            } catch (Exception e) {
                                log.warn("Invalid regex pattern '{}' for XML tranType matching: {}", id, e.getMessage());
                            }
                            break;
                    }
                }
                return false;
            }

            default:
                log.warn("Unknown identifier method '{}' in XML per-side matching", method);
                return false;
        }
    }

    /**
     * Get text content from XML element for pattern matching
     */
    private String getElementTextContent(Element element) {
        if (element == null) {
            return "";
        }
        String text = element.getTextContent();
        return text != null ? text.trim() : "";
    }

    /**
     * Match transaction type based on pattern (contains, starts_with, ends_with, regex).
     * Now supports array-based debit/credit identifiers.
     */
    private String matchTranTypePattern(String matchType, String text,
                                        java.util.List<String> debitIds, java.util.List<String> creditIds) {
        if (text == null || text.isEmpty()) {
            return null;
        }

        String upperText = text.toUpperCase();

        switch (matchType.toLowerCase()) {
            case "contains":
                for (String id : debitIds) {
                    if (id != null && !id.isEmpty() && upperText.contains(id.toUpperCase())) {
                        return "D";
                    }
                }
                for (String id : creditIds) {
                    if (id != null && !id.isEmpty() && upperText.contains(id.toUpperCase())) {
                        return "C";
                    }
                }
                break;

            case "starts_with":
                for (String id : debitIds) {
                    if (id != null && !id.isEmpty() && upperText.startsWith(id.toUpperCase())) {
                        return "D";
                    }
                }
                for (String id : creditIds) {
                    if (id != null && !id.isEmpty() && upperText.startsWith(id.toUpperCase())) {
                        return "C";
                    }
                }
                break;

            case "ends_with":
                for (String id : debitIds) {
                    if (id != null && !id.isEmpty() && upperText.endsWith(id.toUpperCase())) {
                        return "D";
                    }
                }
                for (String id : creditIds) {
                    if (id != null && !id.isEmpty() && upperText.endsWith(id.toUpperCase())) {
                        return "C";
                    }
                }
                break;

            case "regex":
                try {
                    for (String pattern : debitIds) {
                        if (pattern != null && !pattern.isEmpty() &&
                            java.util.regex.Pattern.compile(pattern, java.util.regex.Pattern.CASE_INSENSITIVE)
                                    .matcher(text).find()) {
                            return "D";
                        }
                    }
                    for (String pattern : creditIds) {
                        if (pattern != null && !pattern.isEmpty() &&
                            java.util.regex.Pattern.compile(pattern, java.util.regex.Pattern.CASE_INSENSITIVE)
                                    .matcher(text).find()) {
                            return "C";
                        }
                    }
                } catch (Exception e) {
                    log.warn("Invalid regex pattern for XML tranType matching: {}", e.getMessage());
                }
                break;
        }

        return null;
    }

    // ─── Array-based identifier helpers & negative amount handling ───────────────

    /**
     * Resolve the fallback transaction type for unmatched lines.
     * Converts the unmatchedTranType config value to the canonical return value.
     *
     * @return "D" for debit fallback, "C" for credit fallback, null for unknown (default)
     */
    private String resolveUnmatchedTranType(ReconTypeFileInfo fileInfo) {
        String unmatched = fileInfo.getUnmatchedTranType();
        if (unmatched == null || unmatched.isEmpty()) {
            return null; // default: unknown
        }
        switch (unmatched.toLowerCase()) {
            case "debit":
                return "D";
            case "credit":
                return "C";
            case "unknown":
            default:
                return null;
        }
    }

    /**
     * Apply negative amount handling strategy.
     * Identical logic to GlobalFileTypeReaders.applyNegativeAmountHandling.
     */
    private String applyNegativeAmountHandling(BigDecimal rawAmount, String baseTranType, ReconTypeFileInfo fileInfo) {
        Boolean hasNeg = fileInfo.getHasNegativeAmounts();
        String strategy = fileInfo.getNegativeAmountHandling();

        if (!Boolean.TRUE.equals(hasNeg) || strategy == null || strategy.isEmpty()) {
            return baseTranType; // No negative handling configured
        }

        boolean isNegative = rawAmount != null && rawAmount.compareTo(BigDecimal.ZERO) < 0;

        switch (strategy.toLowerCase()) {
            case "ignore":
                return baseTranType;
            case "invert_type":
                if (isNegative) {
                    if ("D".equalsIgnoreCase(baseTranType)) return "C";
                    if ("C".equalsIgnoreCase(baseTranType)) return "D";
                }
                return baseTranType;
            case "negatives_as_debit":
                return isNegative ? "D" : baseTranType;
            case "negatives_as_credit":
                return isNegative ? "C" : baseTranType;
            default:
                log.warn("Unknown negativeAmountHandling strategy '{}', using baseTranType", strategy);
                return baseTranType;
        }
    }

    /**
     * Get effective debit identifiers: prefer array, fall back to legacy single field.
     */
    private java.util.List<String> getEffectiveDebitIdentifiers(ReconTypeFileInfo fileInfo) {
        if (fileInfo.getDebitIdentifiers() != null && !fileInfo.getDebitIdentifiers().isEmpty()) {
            return fileInfo.getDebitIdentifiers();
        }
        String legacy = fileInfo.getDebitIdentifier();
        return (legacy != null && !legacy.isEmpty()) ? java.util.List.of(legacy) : java.util.Collections.emptyList();
    }

    /**
     * Get effective credit identifiers: prefer array, fall back to legacy single field.
     */
    private java.util.List<String> getEffectiveCreditIdentifiers(ReconTypeFileInfo fileInfo) {
        if (fileInfo.getCreditIdentifiers() != null && !fileInfo.getCreditIdentifiers().isEmpty()) {
            return fileInfo.getCreditIdentifiers();
        }
        String legacy = fileInfo.getCreditIdentifier();
        return (legacy != null && !legacy.isEmpty()) ? java.util.List.of(legacy) : java.util.Collections.emptyList();
    }

    /**
     * Case-insensitive check if value matches any identifier in the list.
     */
    private boolean matchesAnyIdentifier(String value, java.util.List<String> identifiers) {
        if (value == null || identifiers == null) return false;
        for (String id : identifiers) {
            if (id != null && id.equalsIgnoreCase(value)) return true;
        }
        return false;
    }

    /**
     * Extract a value from XML element based on column configuration
     */
    private String extractXMLValue(Element recordElement, ColumnConfig columnConfig) {
        if (columnConfig == null || recordElement == null) {
            return null;
        }

        String xmlPath = columnConfig.getXmlPath();
        String extractionType = columnConfig.getExtractionType();
        String defaultValue = columnConfig.getDefaultValue();
        String colName = columnConfig.getColName();

        if (xmlPath == null || xmlPath.trim().isEmpty()) {
            if (log.isDebugEnabled()) {
                log.debug("No XML path configured for column: {}", colName);
            }
            return defaultValue;
        }

        try {
            String value = null;

            if ("attribute".equalsIgnoreCase(extractionType)) {
                // Extract from attribute
                value = extractAttribute(recordElement, xmlPath);
                if (log.isDebugEnabled() && value == null) {
                    log.debug("Failed to extract attribute for {}: path={}", colName, xmlPath);
                }
            } else if ("element".equalsIgnoreCase(extractionType)) {
                // Extract from element
                value = extractElement(recordElement, xmlPath);
                if (log.isDebugEnabled() && value == null) {
                    log.debug("Failed to extract element for {}: path={}", colName, xmlPath);
                }
            } else {
                // Mixed or default: try element first, then attribute
                value = extractElement(recordElement, xmlPath);
                if (value == null || value.trim().isEmpty()) {
                    value = extractAttribute(recordElement, xmlPath);
                }
                if (log.isDebugEnabled() && value == null) {
                    log.debug("Failed to extract (mixed) for {}: path={}", colName, xmlPath);
                }
            }

            // Return default value if extraction failed
            if (value == null || value.trim().isEmpty()) {
                if (log.isDebugEnabled() && defaultValue != null) {
                    log.debug("Using default value '{}' for column: {}", defaultValue, colName);
                }
                return defaultValue;
            }

            if (log.isDebugEnabled()) {
                log.debug("Extracted value for {}: '{}' from path: {}", colName, value, xmlPath);
            }

            return value.trim();

        } catch (Exception e) {
            log.warn("Failed to extract XML value for column '{}' at path '{}': {}",
                    colName, xmlPath, e.getMessage());
            return defaultValue;
        }
    }

    /**
     * Extract and parse date value from XML to Date object
     */
    private java.util.Date extractXMLDateValue(Element recordElement, ColumnConfig columnConfig) {
        if (columnConfig == null) {
            return null;
        }
        
        String rawValue = extractXMLValue(recordElement, columnConfig);
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return null;
        }
        
        String format = columnConfig.getFormat();
        if (format == null || format.trim().isEmpty()) {
            log.error("No date format configured for column: {}. Cannot parse date.", columnConfig.getColName());
            return null;
        }
        
        try {
            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat(format);
            sdf.setLenient(false);
            return sdf.parse(rawValue.trim());
        } catch (Exception e) {
            log.error("Failed to parse date '{}' with format '{}' for column '{}': {}",
                    rawValue, format, columnConfig.getColName(), e.getMessage());
            return null;
        }
    }

    /**
     * Extract BigDecimal value from XML
     */
    private BigDecimal extractXMLBigDecimal(Element recordElement, ColumnConfig columnConfig) {
        String value = extractXMLValue(recordElement, columnConfig);
        return toBigDecimal(value);
    }

    private LocalDateTime extractXMLLocalDateTime(Element recordElement, ColumnConfig columnConfig) {
        String value = extractXMLValue(recordElement, columnConfig);
        if (value == null || value.isBlank()) return null;
        String format = columnConfig != null ? columnConfig.getFormat() : null;
        try {
            if (format != null && !format.isBlank()) {
                return LocalDateTime.parse(value.trim(), DateTimeFormatter.ofPattern(format));
            }
            // Try common patterns
            for (String pattern : new String[]{"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd"}) {
                try { return LocalDateTime.parse(value.trim(), DateTimeFormatter.ofPattern(pattern)); } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            log.warn("Cannot parse LocalDateTime from '{}': {}", value, e.getMessage());
        }
        return null;
    }

    private Boolean extractXMLBoolean(Element recordElement, ColumnConfig columnConfig) {
        String value = extractXMLValue(recordElement, columnConfig);
        if (value == null || value.isBlank()) return null;
        return Boolean.parseBoolean(value.trim());
    }

    private Long extractXMLLong(Element recordElement, ColumnConfig columnConfig) {
        String value = extractXMLValue(recordElement, columnConfig);
        if (value == null || value.isBlank()) return null;
        try { return Long.parseLong(value.trim().replace(",", "")); } catch (Exception e) { return null; }
    }

    private Integer extractXMLInteger(Element recordElement, ColumnConfig columnConfig) {
        String value = extractXMLValue(recordElement, columnConfig);
        if (value == null || value.isBlank()) return null;
        try { return Integer.parseInt(value.trim().replace(",", "")); } catch (Exception e) { return null; }
    }

    /**
     * Extract element value by path
     * Supports nested paths like "BkTxCd.Prtry.Cd"
     * Public for use by RRNBuilderService
     * Handles namespace-aware elements
     */
    public String extractElement(Element recordElement, String path) {
        if (path.contains("@")) {
            // Path has attribute notation, extract attribute instead
            return extractAttribute(recordElement, path);
        }

        Element currentElement = recordElement;
        String[] pathParts = path.split("\\.");

        for (String part : pathParts) {
            List<Element> found = findElementsByTagName(currentElement, part);
            if (!found.isEmpty()) {
                currentElement = found.get(0);  // Take the first match
            } else {
                log.debug("No element found for path part: {} in path: {}", part, path);
                return null;
            }
        }

        // Return text content of the final element
        String content = currentElement.getTextContent();
        return content != null ? content.trim() : null;
    }

    /**
     * Extract attribute value
     * Supports notation like "Amount@currency" or "@currency"
     * Public for use by RRNBuilderService
     */
    public String extractAttribute(Element recordElement, String path) {
        String elementPath = null;
        String attributeName = null;

        if (path.contains("@")) {
            String[] parts = path.split("@");
            elementPath = parts[0].trim().isEmpty() ? null : parts[0].trim();
            attributeName = parts.length > 1 ? parts[1].trim() : null;
        } else {
            // Fallback: check deprecated attributeName field in ColumnConfig
            attributeName = path;
        }

        if (attributeName == null || attributeName.isEmpty()) {
            return null;
        }

        Element targetElement = recordElement;

        // Navigate to element if path specified
        if (elementPath != null && !elementPath.isEmpty()) {
            String elementValue = extractElement(recordElement, elementPath);
            if (elementValue == null) {
                // Element not found, try to get the element node itself
                targetElement = getElementByPath(recordElement, elementPath);
                if (targetElement == null) {
                    return null;
                }
            } else {
                // If extractElement returned text, we need the actual element
                targetElement = getElementByPath(recordElement, elementPath);
                if (targetElement == null) {
                    return null;
                }
            }
        }

        // Extract attribute from target element
        return targetElement.getAttribute(attributeName);
    }

    /**
     * Get Element node by path (not the text content)
     * Handles namespace-aware elements
     */
    private Element getElementByPath(Element recordElement, String path) {
        Element currentElement = recordElement;
        String[] pathParts = path.split("\\.");

        for (String part : pathParts) {
            List<Element> found = findElementsByTagName(currentElement, part);
            if (!found.isEmpty()) {
                currentElement = found.get(0);  // Take the first match
            } else {
                return null;
            }
        }

        return currentElement;
    }

    /**
     * Parse dual amount (debit/credit columns)
     */
    private BigDecimal parseDualAmount(String debitValue, String creditValue) {
        BigDecimal debit = toBigDecimal(debitValue);
        BigDecimal credit = toBigDecimal(creditValue);

        if (debit != null && debit.compareTo(BigDecimal.ZERO) != 0) {
            return debit.abs().negate();  // Debits are negative
        } else if (credit != null && credit.compareTo(BigDecimal.ZERO) != 0) {
            return credit.abs();  // Credits are positive
        }

        return BigDecimal.ZERO;
    }

    /**
     * Convert string to BigDecimal, handling various formats
     */
    private BigDecimal toBigDecimal(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        try {
            // Remove common formatting characters
            String cleaned = value.trim()
                    .replace(",", "")
                    .replace(" ", "");

            return new BigDecimal(cleaned);
        } catch (NumberFormatException e) {
            log.warn("Failed to parse BigDecimal from value: {}", value);
            return null;
        }
    }
}
