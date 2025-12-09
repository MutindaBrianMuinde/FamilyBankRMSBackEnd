package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileReadResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.RRNBuilderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.w3c.dom.*;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;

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

    /**
     * Parse XML transaction file and extract transaction records
     * 
     * @param fileInfo Configuration containing XML paths and extraction rules
     * @param file XML file to parse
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
            if (node instanceof Element) {
                Element element = (Element) node;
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
     * Extract a transaction record from an XML element using column configurations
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

        // Extract amount and tranType separately
        BigDecimal amount = extractAmountFromXML(fileInfo, recordElement, columnConfigs);
        String tranType = extractTranTypeFromXML(fileInfo, recordElement, columnConfigs);
        
        // Extract RRN using the reference pipeline
        String rrn = extractRRNFromXML(fileInfo, recordElement);
        
        // Extract all field values
        String solId = extractXMLValue(recordElement, columnConfigs.get("solId"));
        String account = extractXMLValue(recordElement, columnConfigs.get("accountNumber"));
        String tranId = extractXMLValue(recordElement, columnConfigs.get("tranId"));
        String tranDate = extractXMLValue(recordElement, columnConfigs.get("tranDate"));
        
        // Log extracted key values for debugging
        if (log.isDebugEnabled()) {
            log.debug("Extracted values - RRN: {}, tranId: {}, tranDate: {}, amount: {}, tranType: {}", 
                rrn, tranId, tranDate, amount, tranType);
        }

        return TransactionRecord.builder()
                .rrn(rrn)
                .solId(solId)
                .account(account)
                .tranId(tranId)
                .tranDate(tranDate)
                .valueDate(extractXMLValue(recordElement, columnConfigs.get("valueDate")))
                .tranParticular(extractXMLValue(recordElement, columnConfigs.get("tranParticular")))
                .transactionCurrency(extractXMLValue(recordElement, columnConfigs.get("transactionCurrency")))
                .accountCurrency(extractXMLValue(recordElement, columnConfigs.get("accountCurrency")))
                .refNum(extractXMLValue(recordElement, columnConfigs.get("refNum")))
                .tranRemarks(extractXMLValue(recordElement, columnConfigs.get("tranRemarks")))
                .amount(amount)
                .tranType(tranType)
                .invoiceId(extractXMLValue(recordElement, columnConfigs.get("invoiceId")))
                .consumerId(extractXMLValue(recordElement, columnConfigs.get("consumerId")))
                .tranEventCode(extractXMLValue(recordElement, columnConfigs.get("tranEventCode")))
                .paymentTrackingId(extractXMLValue(recordElement, columnConfigs.get("paymentTrackingId")))
                .channel(extractXMLValue(recordElement, columnConfigs.get("channel")))
                .rate(extractXMLBigDecimal(recordElement, columnConfigs.get("rate")))
                .refCurrency(extractXMLValue(recordElement, columnConfigs.get("refCurrency")))
                .branch(extractXMLValue(recordElement, columnConfigs.get("branchCode")))
                .finResponseCode(extractXMLValue(recordElement, columnConfigs.get("finResponseCode")))
                .tranStatus(extractXMLValue(recordElement, columnConfigs.get("tranStatus")))
                .build();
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
     * Extract amount from XML based on amountFormat configuration
     */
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
     * Extract transaction type from XML with tranType filter support
     * Applies the same filtering logic as delimited/fixed-width files
     */
    private String extractTranTypeFromXML(ReconTypeFileInfo fileInfo, Element recordElement, 
                                          Map<String, ColumnConfig> columnConfigs) {
        String amountFormat = fileInfo.getAmountFormat();
        String trantypeIdentifier = fileInfo.getTrantypeIdentifier();
        
        // Check if we should use trantype filter rules
        if (trantypeIdentifier != null && !trantypeIdentifier.isEmpty()) {
            return applyTranTypeFilter(fileInfo, recordElement, columnConfigs);
        }
        
        // Fallback to legacy amountFormat-based logic
        if ("dual".equalsIgnoreCase(amountFormat) || "split_columns".equalsIgnoreCase(amountFormat)) {
            // For dual format, determine type based on which column has a value
            ColumnConfig debitConfig = columnConfigs.get("debitAmount");
            ColumnConfig creditConfig = columnConfigs.get("creditAmount");
            
            String debitValue = extractXMLValue(recordElement, debitConfig);
            String creditValue = extractXMLValue(recordElement, creditConfig);
            
            if (debitValue != null && !debitValue.trim().isEmpty() && 
                !"0".equals(debitValue) && !"0.00".equals(debitValue)) {
                return "D";
            } else if (creditValue != null && !creditValue.trim().isEmpty() && 
                      !"0".equals(creditValue) && !"0.00".equals(creditValue)) {
                return "C";
            }
            return null;
            
        } else if ("signed".equalsIgnoreCase(amountFormat)) {
            // For signed format, determine based on amount sign
            ColumnConfig amountConfig = columnConfigs.get("tranAmount");
            if (amountConfig == null) {
                amountConfig = columnConfigs.get("amount");
            }
            String amountValue = extractXMLValue(recordElement, amountConfig);
            BigDecimal amount = toBigDecimal(amountValue);
            
            if (amount != null) {
                return amount.compareTo(BigDecimal.ZERO) < 0 ? "D" : "C";
            }
            return null;
            
        } else {
            // Default: extract from tranType column
            ColumnConfig tranTypeConfig = columnConfigs.get("tranType");
            return extractXMLValue(recordElement, tranTypeConfig);
        }
    }
    
    /**
     * Apply tranType filter rules to determine transaction type
     * Supports: amount_columns, column, contains, starts_with, ends_with, regex
     */
    private String applyTranTypeFilter(ReconTypeFileInfo fileInfo, Element recordElement, 
                                      Map<String, ColumnConfig> columnConfigs) {
        String identifier = fileInfo.getTrantypeIdentifier();
        String debitId = fileInfo.getDebitIdentifier();
        String creditId = fileInfo.getCreditIdentifier();
        
        if (identifier == null) {
            return null;
        }
        
        switch (identifier.toLowerCase()) {
            case "amount_columns":
                // Determine from debit/credit amount columns
                ColumnConfig debitConfig = columnConfigs.get("debitAmount");
                ColumnConfig creditConfig = columnConfigs.get("creditAmount");
                
                String debitValue = extractXMLValue(recordElement, debitConfig);
                String creditValue = extractXMLValue(recordElement, creditConfig);
                
                BigDecimal debit = toBigDecimal(debitValue);
                BigDecimal credit = toBigDecimal(creditValue);
                
                if (debit != null && debit.compareTo(BigDecimal.ZERO) > 0) {
                    return "D";
                } else if (credit != null && credit.compareTo(BigDecimal.ZERO) > 0) {
                    return "C";
                }
                return null;
                
            case "column":
                // Extract from specified column and match against identifiers
                String colName = fileInfo.getTrantypeColName();
                if (colName == null || colName.isEmpty()) {
                    colName = "tranType"; // fallback
                }
                
                ColumnConfig tranTypeConfig = columnConfigs.get(colName);
                String tranTypeValue = extractXMLValue(recordElement, tranTypeConfig);
                
                if (tranTypeValue == null || tranTypeValue.trim().isEmpty()) {
                    return null;
                }
                
                // Match against debit/credit identifiers
                if (debitId != null && tranTypeValue.toUpperCase().contains(debitId.toUpperCase())) {
                    return "D";
                } else if (creditId != null && tranTypeValue.toUpperCase().contains(creditId.toUpperCase())) {
                    return "C";
                }
                return tranTypeValue; // Return as-is if no match
                
            case "contains":
            case "starts_with":
            case "ends_with":
            case "regex":
                // These require access to the full XML element text content
                // For XML, we'll get text from the entire record element
                String elementText = getElementTextContent(recordElement);
                return matchTranTypePattern(identifier, elementText, debitId, creditId);
                
            default:
                log.warn("Unknown tranType identifier: {}", identifier);
                return null;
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
     * Match transaction type based on pattern (contains, starts_with, ends_with, regex)
     */
    private String matchTranTypePattern(String matchType, String text, String debitId, String creditId) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        
        String upperText = text.toUpperCase();
        String upperDebit = debitId != null ? debitId.toUpperCase() : "";
        String upperCredit = creditId != null ? creditId.toUpperCase() : "";
        
        switch (matchType.toLowerCase()) {
            case "contains":
                if (!upperDebit.isEmpty() && upperText.contains(upperDebit)) {
                    return "D";
                } else if (!upperCredit.isEmpty() && upperText.contains(upperCredit)) {
                    return "C";
                }
                break;
                
            case "starts_with":
                if (!upperDebit.isEmpty() && upperText.startsWith(upperDebit)) {
                    return "D";
                } else if (!upperCredit.isEmpty() && upperText.startsWith(upperCredit)) {
                    return "C";
                }
                break;
                
            case "ends_with":
                if (!upperDebit.isEmpty() && upperText.endsWith(upperDebit)) {
                    return "D";
                } else if (!upperCredit.isEmpty() && upperText.endsWith(upperCredit)) {
                    return "C";
                }
                break;
                
            case "regex":
                try {
                    if (debitId != null && !debitId.isEmpty() && text.matches(debitId)) {
                        return "D";
                    } else if (creditId != null && !creditId.isEmpty() && text.matches(creditId)) {
                        return "C";
                    }
                } catch (Exception e) {
                    log.warn("Invalid regex pattern for tranType matching: {}", e.getMessage());
                }
                break;
        }
        
        return null;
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
     * Extract BigDecimal value from XML
     */
    private BigDecimal extractXMLBigDecimal(Element recordElement, ColumnConfig columnConfig) {
        String value = extractXMLValue(recordElement, columnConfig);
        return toBigDecimal(value);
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
