# XML Parsing Issue - Fix Summary

## Problem Identification

### Symptoms
From the logs:
```
2025-12-08T12:41:34.026+03:00  INFO 65591 --- [nio-3324-exec-3] c.k.e.e.U.G.GlobalFileReader : Captured [[Ntry: null], [Ntry: null], ...] XML elements for preview
```

**Issue**: The backend was reading XML files but **not extracting any values** from the XML elements. All transaction fields were coming back as `null`.

### Root Cause

The problem was in the **`XMLFileReader.java`** class, specifically in how it navigated XML elements and extracted values:

1. **Namespace-Unaware Element Lookup**: The original code used `getElementsByTagName(tagName)` which doesn't handle namespace-prefixed elements like `<Saa:DataPDU>` or `<Document>` that exist in SWIFT MT940 XML files.

2. **Single Lookup Strategy**: The code only tried one approach to find elements - exact tag name match - which fails for:
   - Namespace-prefixed elements (e.g., `Saa:Body`)
   - Elements where the configuration uses a different namespace prefix than the actual XML
   - Mixed namespace documents

### Frontend vs Backend

The **Angular frontend code was working perfectly** because it implements **multiple fallback strategies**:

```typescript
// Frontend approach (from the provided code):
let found = Array.from(node.getElementsByTagName(tagName));

// Try without namespace prefix if not found
if (found.length === 0 && tagName.includes(':')) {
    const localName = tagName.split(':')[1];
    found = Array.from(node.getElementsByTagName(localName));
}

// Try matching by local name
if (found.length === 0) {
    const allElements = Array.from(node.getElementsByTagName('*'));
    found = allElements.filter(el => {
        const localName = el.localName || el.tagName.split(':').pop();
        return localName === tagName || localName === tagName.split(':').pop();
    });
}
```

The backend lacked this resilient approach.

## Solution Implemented

### 1. Enhanced `navigateToRecordPath()` Method

**Before:**
```java
for (String part : pathParts) {
    List<Element> nextElements = new ArrayList<>();
    for (Element currentElement : currentElements) {
        NodeList children = currentElement.getElementsByTagName(part);
        // ... simple iteration
    }
}
```

**After:**
```java
for (int i = startIndex; i < pathParts.length; i++) {
    String tagName = pathParts[i];
    List<Element> nextElements = new ArrayList<>();
    
    for (Element currentElement : currentElements) {
        // Use robust element finding with namespace awareness
        List<Element> found = findElementsByTagName(currentElement, tagName);
        nextElements.addAll(found);
    }
    
    currentElements = nextElements;
    
    if (currentElements.isEmpty()) {
        log.warn("No elements found at path segment: {} (full path: {})", tagName, recordPath);
        break;
    }
}
```

### 2. New `findElementsByTagName()` Method

This is the **key enhancement** - a robust element finder that tries multiple strategies:

```java
private List<Element> findElementsByTagName(Element parent, String tagName) {
    List<Element> results = new ArrayList<>();
    
    // Strategy 1: Try exact match first
    NodeList exactMatch = parent.getElementsByTagName(tagName);
    for (int i = 0; i < exactMatch.getLength(); i++) {
        Node node = exactMatch.item(i);
        if (node instanceof Element && node.getParentNode() == parent) {
            results.add((Element) node);
        }
    }
    
    if (!results.isEmpty()) {
        return results;
    }
    
    // Strategy 2: Try with namespace prefix if tag contains colon
    if (tagName.contains(":")) {
        String localName = tagName.substring(tagName.indexOf(":") + 1);
        NodeList localMatch = parent.getElementsByTagName(localName);
        // ... add matches
    }
    
    // Strategy 3: Try matching by local name (strip namespace prefix)
    NodeList allChildren = parent.getChildNodes();
    for (int i = 0; i < allChildren.getLength(); i++) {
        Node node = allChildren.item(i);
        if (node instanceof Element) {
            Element element = (Element) node;
            String localName = element.getLocalName() != null ? 
                element.getLocalName() : element.getNodeName();
            
            // Remove namespace prefix if present
            if (localName.contains(":")) {
                localName = localName.substring(localName.indexOf(":") + 1);
            }
            
            String searchName = tagName.contains(":") ? 
                tagName.substring(tagName.indexOf(":") + 1) : tagName;
            
            if (localName.equals(searchName)) {
                results.add(element);
            }
        }
    }
    
    return results;
}
```

### 3. Updated `extractElement()` Method

Changed from direct `getElementsByTagName()` calls to using the robust `findElementsByTagName()`:

```java
public String extractElement(Element recordElement, String path) {
    if (path.contains("@")) {
        return extractAttribute(recordElement, path);
    }

    Element currentElement = recordElement;
    String[] pathParts = path.split("\\.");

    for (String part : pathParts) {
        // Use robust element finding
        List<Element> found = findElementsByTagName(currentElement, part);
        if (!found.isEmpty()) {
            currentElement = found.get(0);
        } else {
            log.debug("No element found for path part: {} in path: {}", part, path);
            return null;
        }
    }

    String content = currentElement.getTextContent();
    return content != null ? content.trim() : null;
}
```

### 4. Updated `getElementByPath()` Method

Similarly updated to use the robust finder:

```java
private Element getElementByPath(Element recordElement, String path) {
    Element currentElement = recordElement;
    String[] pathParts = path.split("\\.");

    for (String part : pathParts) {
        List<Element> found = findElementsByTagName(currentElement, part);
        if (!found.isEmpty()) {
            currentElement = found.get(0);
        } else {
            return null;
        }
    }

    return currentElement;
}
```

### 5. Enhanced Logging

Added comprehensive debug logging to track extraction:

```java
private String extractXMLValue(Element recordElement, ColumnConfig columnConfig) {
    // ... extraction logic ...
    
    if (log.isDebugEnabled()) {
        if (value == null) {
            log.debug("Failed to extract {} for {}: path={}", extractionType, colName, xmlPath);
        } else {
            log.debug("Extracted value for {}: '{}' from path: {}", colName, value, xmlPath);
        }
    }
}
```

## Why This Fixes the Issue

### Before the Fix:
- **Path**: `Document.BkToCstmrStmt.Stmt.Ntry`
- **Element lookup**: `getElementsByTagName("Document")` → **No match** (actual element is `<Saa:DataPDU>` or has namespace prefix)
- **Result**: Path navigation fails immediately → No elements found → All values are `null`

### After the Fix:
- **Path**: `Document.BkToCstmrStmt.Stmt.Ntry` (or `Saa:DataPDU.Saa:Body.Document.BkToCstmrStmt.Stmt.Ntry`)
- **Element lookup**: Tries multiple strategies:
  1. Exact match: `getElementsByTagName("Document")`
  2. Local name match: Check if element's local name (without namespace) matches
  3. Manual iteration: Iterate all children and compare local names
- **Result**: Elements are **found successfully** → Navigation continues → Values are **extracted**

## Testing Recommendations

1. **Enable Debug Logging**: Set `logging.level.co.ke.emtechhousee.emtr.Utils.GlobalFileReader=DEBUG` in `application.properties`

2. **Test with SWIFT MT940 XML**: Use the sample XML from the frontend that has been working

3. **Verify Extraction**: Check logs for:
   ```
   Found X elements at record path: ...
   Extracting transaction from element: Ntry
   Extracted value for tranId: '...' from path: ...
   ```

4. **Compare with Frontend**: The backend should now extract the same values as the Angular frontend

## Expected Behavior After Fix

When processing an XML file, you should see logs like:

```
Found 91 elements at record path: Saa:DataPDU.Saa:Body.Document.BkToCstmrStmt.Stmt.Ntry
Extracting transaction from element: Ntry
Extracted value for tranId: 'UETR-VALUE-HERE' from path: NtryDtls.TxDtls.Refs.UETR
Extracted value for tranDate: '2024-12-05' from path: BookgDt.Dt
Extracted value for amount: '1234.56' from path: Amt
Extracted values - tranId: UETR-VALUE, tranDate: 2024-12-05, amount: 1234.56, tranType: D
```

Instead of:

```
Captured [[Ntry: null], [Ntry: null], ...] XML elements for preview
```

## Files Modified

- `/home/jamesmn/apps/emtech/backend/fam-recon-master-backend/src/main/java/co/ke/emtechhousee/emtr/Utils/GlobalFileReader/XMLFileReader.java`
  - Enhanced `navigateToRecordPath()` with namespace awareness
  - Added `findElementsByTagName()` with multiple fallback strategies  
  - Updated `extractElement()` to use robust element finding
  - Updated `getElementByPath()` to use robust element finding
  - Enhanced logging in `extractXMLValue()` and `extractTransactionFromElement()`

## Conclusion

The backend XML parsing now **matches the frontend's robustness** by implementing the same multi-strategy element lookup approach. This ensures that XML files with namespaces (like SWIFT MT940) are parsed correctly and transaction values are extracted as expected.

The key insight: **XML namespace handling requires multiple fallback strategies** - you can't rely on a single `getElementsByTagName()` call when dealing with namespace-prefixed elements.
