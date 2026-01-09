# GlobalFileReader (GFR) Package - Complete Architecture Documentation

**Package**: `co.ke.emtechhousee.emtr.Utils.GlobalFileReader`

---

## 📋 TABLE OF CONTENTS

1. [Overview](#overview)
2. [Architecture Layers](#architecture-layers)
3. [Database Schema](#database-schema)
4. [Core Components](#core-components)
5. [File Processing Flow](#file-processing-flow)
6. [Configuration System](#configuration-system)
7. [RRN Builder System](#rrn-builder-system)
8. [Feature Matrix](#feature-matrix)
9. [API Endpoints](#api-endpoints)
10. [Data Flow Diagrams](#data-flow-diagrams)
11. [Implementation Gaps](#implementation-gaps)
12. [Enhancement Roadmap](#enhancement-roadmap)

---

## 1. OVERVIEW

### Purpose
The GlobalFileReader (GFR) is a **dynamic, configuration-driven file parsing engine** designed to:
- Read various file formats (TXT, CSV, XLSX)
- Support multiple parsing methods (delimited, fixed-width)
- Handle complex transaction data extraction
- Enable runtime configuration without code changes
- Provide transaction preview capabilities
- Support reconciliation workflows

### Key Capabilities ✅
- ✅ **Delimited File Parsing** (CSV, TXT with custom delimiters)
- ✅ **Excel File Parsing** (XLSX with sheet selection)
- ✅ **Dynamic Column Mapping**
- ✅ **Line Filtering** (starts_with, ends_with, contains, regex, not_contains)
- ✅ **Transaction Type Detection** (debit/credit identification)
- ✅ **Header/Footer Skipping**
- ✅ **Amount Format Handling** (split_columns, single_column)
- ✅ **Date Format Conversion**
- ✅ **Preview with Caching** (15-minute TTL)
- ✅ **Pagination & Search**
- ✅ **RRN Builder Framework** (reference number generation)

### Missing Features ⚠️
- ⚠️ **Fixed-Width File Parsing** (fields defined but not implemented)
- ⚠️ **Balance Builder** (no implementation found)
- ⚠️ **Transaction Type Filter Implementation** (configured but not used)
- ⚠️ **Custom Delimiter Support** (field exists, not implemented)
- ⚠️ **RRN Builder Execution Engine** (models exist, no processor)

---

## 2. ARCHITECTURE LAYERS

```
┌─────────────────────────────────────────────────────────────────┐
│                     PRESENTATION LAYER                           │
│  • GFRController - REST endpoints                               │
│  • Request/Response DTOs                                         │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│                      SERVICE LAYER                               │
│  • GFRService - Business logic & CRUD                           │
│  • ConfigurationLoader - DB to Config mapper                    │
│  • TransactionFilePreview - Preview orchestrator                │
│  • PreviewCacheService - In-memory cache                        │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│                    PROCESSING LAYER                              │
│  • GlobalFileReader - Main orchestrator                         │
│  • GlobalFileTypeReaders - Format-specific readers              │
│  • ReconTypeConfigProcessor - Config validator & mapper         │
│  • TransactionUtils - Data transformation                       │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│                      DATA LAYER                                  │
│  • Repositories (JPA)                                            │
│  • Entity Models (GFRProductConfig, etc.)                       │
│  • TransactionRecord (DTO)                                       │
└─────────────────────────────────────────────────────────────────┘
```

---

## 3. DATABASE SCHEMA

### Entity Relationship Diagram

```
GFRProductConfig (1)
    ├── id (PK)
    ├── configName (UNIQUE)
    ├── createdAt, createdBy
    └── updatedAt, updatedBy
    │
    └─── (1:N) GFRReconTypeConfig
            ├── id (PK)
            ├── products_config_id (FK)
            ├── configName
            ├── reconType (e.g., "PAYPAL", "MONEYGRAM")
            └── mgtType (e.g., "RECONCILIATION", "SETTLEMENT")
            │
            └─── (1:N) GFRFiletypeConfig
                    ├── id (PK)
                    ├── recontype_id (FK)
                    ├── fileType (e.g., "FINACLE", "THIRDPARTY")
                    ├── delimiter
                    ├── parsingMethod (delimited/fixed_width)
                    ├── skipLines
                    ├── sheetIndex
                    ├── totalColumns
                    ├── amountFormat
                    │
                    ├─── (1:N) GFRFileColumnConfig
                    │       ├── id (PK)
                    │       ├── filetype_config_id (FK)
                    │       ├── colName
                    │       ├── colIndex
                    │       ├── header
                    │       ├── format
                    │       ├── mandatory
                    │       ├── type
                    │       ├── startPosition (for fixed-width)
                    │       └── endPosition (for fixed-width)
                    │
                    ├─── (1:1) GFRLineFilter
                    │       ├── id (PK/FK)
                    │       ├── lineIdentifierType
                    │       ├── lineIdentifierValue
                    │       ├── skipHeaderLines
                    │       └── skipFooterLines
                    │
                    └─── (1:1) GFRTrantypeFilter
                            ├── id (PK/FK)
                            ├── tranTypeIdentifier
                            ├── tranTypeIdentifierValue
                            ├── colName
                            ├── debitIdentifier
                            └── creditIdentifier
```

### RRN Builder Schema

```
ReferencePipeline (1)
    ├── id (PK)
    ├── name (UNIQUE)
    ├── description
    ├── globalFallback
    ├── createdBy
    ├── createdAt
    └── updatedAt
    │
    └─── (1:N) ReferenceRule (ABSTRACT)
            ├── id (PK)
            ├── pipeline_id (FK)
            ├── name
            ├── type (discriminator)
            ├── fallbackValue
            ├── priorityOrder
            ├── conditions (JSON)
            └── conditionLogic (AND/OR)
            │
            ├─── DirectRule
            │       └── col
            │
            ├─── RegexRule
            │       ├── col
            │       ├── regex
            │       ├── flags
            │       └── group
            │
            ├─── SubstringRule
            │       ├── col
            │       ├── start
            │       ├── len
            │       └── trim
            │
            ├─── CombineRule
            │       ├── cols (List)
            │       ├── sep
            │       ├── prefix
            │       └── suffix
            │
            └─── ConstantRule
                    └── value
```

---

## 4. CORE COMPONENTS

### 4.1 GlobalFileReader
**Purpose**: Main orchestrator for file reading operations

**Key Methods**:
```java
Pair<ReconTypeFileInfo, List<TransactionRecord>> readTransactionsFile(
    String reconType,
    String fileType,
    String mgtType,
    List<File> files,
    String action,
    GFRProductConfigRequest request
)
```

**Flow**:
1. Load configuration via `ReconTypeConfigProcessor`
2. Fetch file config from `ReconFileRepository`
3. Route to appropriate reader based on file extension
4. Return `TransactionRecord` list

**Supported Extensions**:
- `.txt` → `processedTXTTransactionsFile()`
- `.xlsx` → `processedXLSXTransactionsFile()`
- `.csv` → `processedCSVFinacleFile()`

---

### 4.2 GlobalFileTypeReaders
**Purpose**: Format-specific file parsing logic

#### Common Processing Pipeline:
```
1. Read all lines/rows from file
   ↓
2. Apply header/footer skip (applySkips)
   ↓
3. Apply line filtering (applyLineFilter)
   ↓
4. Extract data to TransactionRecord (extractFileData)
   ↓
5. Return List<TransactionRecord>
```

#### Line Filter Types:
| Type | Description | Example |
|------|-------------|---------|
| `all` | No filtering | - |
| `starts_with` | Line starts with value | `"ACC"` |
| `ends_with` | Line ends with value | `"END"` |
| `contains` | Line contains value | `"TRANSACTION"` |
| `not_contains` | Line doesn't contain value | `"HEADER"` |
| `regex` | Regex pattern match | `"^\\d{6}"` |

#### Amount Format Types:
| Format | Description | Implementation |
|--------|-------------|----------------|
| `split_columns` | Separate debit/credit columns | Uses `debitAmountIdx` & `creditAmountIdx`, returns amount + type (D/C) |
| `single_column` | One amount column | Uses `tranAmountIdx`, type from `tranTypeIdx` |
| `signed` | Negative = debit | ⚠️ **NOT IMPLEMENTED** |

---

### 4.3 TransactionRecord (DTO)
**Purpose**: Unified transaction data structure

```java
@Data @Builder
public class TransactionRecord {
    // Identity
    private Long id;
    private String rrn;              // ⚠️ Set by RRN builder (not implemented)
    
    // Core Fields
    private String account;
    private String tranId;
    private String tranType;
    private BigDecimal amount;
    private String tranDate;
    private String valueDate;
    
    // Additional Fields
    private String solId;
    private String branch;
    private String refNum;
    private String tranRemarks;
    private String tranParticular;
    
    // Currency
    private String accountCurrency;
    private String transactionCurrency;
    private String refCurrency;
    private BigDecimal rate;
    
    // Optional Fields
    private String channel;
    private String invoiceId;
    private String consumerId;
    private String tranEventCode;
    private String paymentTrackingId;
    private String finResponseCode;
    private String tranStatus;
}
```

---

### 4.4 ConfigurationLoader
**Purpose**: Maps database entities to `ProductsConfig` for processing

**Key Methods**:
```java
// Load from DB for processing
ProductsConfig loadFromDatabase(String configName, String reconType, String fileType, String mgtType)

// Map preview request for validation
ProductsConfig mapPreviewToProductsConfig(GFRProductConfigRequest request)
```

**Naming Convention**:
```
configName = "{RECONTYPE}_{FILETYPE}_{MGTTYPE}_CONFIG"
Example: "PAYPAL_FINACLE_RECONCILIATION_CONFIG"
```

---

### 4.5 PreviewCacheService
**Purpose**: In-memory cache for preview data

**Features**:
- TTL: 15 minutes
- UUID-based keys
- Auto-eviction (scheduled every 1 minute)
- Thread-safe (`ConcurrentHashMap`)

**Cache Entry**:
```java
public class CachedPreview {
    private final List<Object> headers;
    private final List<List<Object>> rows;
    private final long expiresAtMillis;
}
```

---

## 5. FILE PROCESSING FLOW

### 5.1 Processing Mode Flow

```
┌─────────────────────────────────────────────────────────────────┐
│  1. Client Request                                               │
│     - reconType: "PAYPAL"                                        │
│     - fileType: "FINACLE"                                        │
│     - mgtType: "RECONCILIATION"                                  │
│     - action: "Process"                                          │
│     - files: [file1.txt, file2.txt]                             │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│  2. Load Configuration                                           │
│     ConfigName = "PAYPAL_FINACLE_RECONCILIATION_CONFIG"         │
│     → Load from DB (GFRProductConfig)                           │
│     → Map to ProductsConfig                                     │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│  3. Process Each File                                            │
│     For each file in files:                                      │
│       - Detect extension (.txt, .csv, .xlsx)                    │
│       - Route to appropriate reader                             │
│       - Apply line filters                                       │
│       - Extract TransactionRecords                              │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│  4. Return Results                                               │
│     Pair<ReconTypeFileInfo, List<TransactionRecord>>            │
└─────────────────────────────────────────────────────────────────┘
```

### 5.2 Preview Mode Flow

```
┌─────────────────────────────────────────────────────────────────┐
│  1. Client Preview Request                                       │
│     - GFRProductConfigRequest (config to test)                  │
│     - reconDate: "2025-12-08"                                   │
│     - page, size, sort, searchValue                             │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│  2. Load File from ReconFileConfig                              │
│     - Fetch file path from ReconFileRepository                  │
│     - Locate file matching date pattern                         │
│     - Example: "PAYPAL20251208.txt"                            │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│  3. Process with Preview Config                                  │
│     - Map request to ProductsConfig                             │
│     - Process file (no DB save)                                 │
│     - Convert to table format                                    │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│  4. Cache & Return                                               │
│     - Generate previewId (UUID)                                 │
│     - Store in cache (15min TTL)                                │
│     - Apply search/sort/pagination                              │
│     - Return PreviewPageDTO                                     │
└─────────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────────┐
│  5. Subsequent Requests (with previewId)                        │
│     - Fetch from cache                                           │
│     - Apply new search/sort/page                                │
│     - No file re-processing                                      │
└─────────────────────────────────────────────────────────────────┘
```

---

## 6. CONFIGURATION SYSTEM

### 6.1 Required Columns

```java
private static final List<String> REQUIRED_COLUMNS = Arrays.asList(
    "glAccount", "accountNumber", "tranDate", "tranId", "tranType",
    "valueDate", "tranAmount", "tranParticular", "tranParticular2", 
    "transactionCurrency", "accountCurrency", "refNum", "tranRemarks", 
    "rate", "solId", "tranEventCode", "invoiceId", "consumerId",
    "paymentTrackingId", "channel", "refCurrency", "branchCode", 
    "finResponseCode", "tranStatus"
);
```

**Date Columns** (require format):
- `tranDate`
- `valueDate`

**Mandatory Validation**:
- Checks if column exists in config
- Validates date format for date columns
- Throws `IllegalArgumentException` on failure

---

### 6.2 Column Configuration Example

```json
{
  "products": {
    "PAYPAL_FINACLE_RECONCILIATION_CONFIG": {
      "PAYPAL": {
        "fileTypes": [
          {
            "type": "FINACLE",
            "delimiter": "|",
            "totalColumns": 20,
            "sheetIndex": 0,
            "amountFormat": "split_columns",
            "columns": {
              "accountNumber": {
                "index": 0,
                "mandatory": true
              },
              "tranDate": {
                "index": 1,
                "format": "dd-MM-yyyy",
                "mandatory": true
              },
              "tranId": {
                "index": 2,
                "mandatory": true
              },
              "debitAmount": {
                "index": 5,
                "mandatory": false
              },
              "creditAmount": {
                "index": 6,
                "mandatory": false
              }
            },
            "lineFilter": {
              "identifier": "starts_with",
              "value": "TXN",
              "skipHeaderLines": 2,
              "skipFooterLines": 1
            },
            "trantypeFilter": {
              "identifier": "amount_columns",
              "debitIdentifier": "D",
              "creditIdentifier": "C"
            }
          }
        ]
      }
    }
  }
}
```

---

## 7. RRN BUILDER SYSTEM

### 7.1 Architecture

```
ReferencePipeline
    ├── name: "PayPal RRN Generator"
    ├── globalFallback: "UNKNOWN"
    └── rules: [
            {
                type: "direct",
                name: "Use RefNum",
                priorityOrder: 1,
                col: 8,
                conditions: [
                    {col: 8, operator: "NOT_EMPTY"}
                ],
                fallbackValue: null
            },
            {
                type: "combine",
                name: "Combine Date + TranId",
                priorityOrder: 2,
                cols: [1, 2],
                sep: "-",
                conditions: [],
                fallbackValue: null
            },
            {
                type: "constant",
                name: "Default RRN",
                priorityOrder: 3,
                value: "GEN-{timestamp}",
                conditions: []
            }
        ]
```

### 7.2 Rule Types

| Type | Purpose | Fields | Example |
|------|---------|--------|---------|
| **DirectRule** | Use column value as-is | `col` | Use column 5 directly |
| **RegexRule** | Extract via regex | `col`, `regex`, `group`, `flags` | Extract `\d{6}` from remarks |
| **SubstringRule** | Substring extraction | `col`, `start`, `len`, `trim` | Take chars 0-10 |
| **CombineRule** | Concatenate columns | `cols`, `sep`, `prefix`, `suffix` | `{col1}-{col2}` |
| **ConstantRule** | Fixed value | `value` | `"MANUAL"` |

### 7.3 Condition System

**RuleCondition**:
```java
public class RuleCondition {
    private Integer col;              // Column index
    private ConditionOperator operator; // EQUALS, NOT_EMPTY, etc.
    private String value;             // Comparison value
    private Boolean caseSensitive;    // Case-sensitive comparison
}
```

**Operators**:
```java
public enum ConditionOperator {
    EQUALS, NOT_EQUALS,
    CONTAINS, NOT_CONTAINS,
    STARTS_WITH, ENDS_WITH,
    GREATER_THAN, LESS_THAN,
    IS_EMPTY, NOT_EMPTY,
    MATCHES_REGEX
}
```

**Logic**:
```java
public enum ConditionLogic {
    AND,  // All conditions must pass
    OR    // Any condition must pass
}
```

### 7.4 Execution Flow (⚠️ NOT IMPLEMENTED)

**Expected Behavior**:
```
For each TransactionRecord:
    1. Get ReferencePipeline for product
    2. Sort rules by priorityOrder
    3. For each rule:
        - Evaluate conditions (AND/OR logic)
        - If conditions pass:
            * Execute rule logic
            * If result non-empty → return as RRN
            * Else use fallbackValue
        - If all rules fail → use globalFallback
    4. Set RRN in TransactionRecord
```

---

## 8. FEATURE MATRIX

### 8.1 File Format Support

| Format | Status | Notes |
|--------|--------|-------|
| CSV | ✅ Implemented | Uses OpenCSV library |
| TXT (Delimited) | ✅ Implemented | BufferedReader with delimiter split |
| XLSX | ✅ Implemented | Apache POI with sheet selection |
| Fixed-Width TXT | ⚠️ Partial | Fields defined, no implementation |
| JSON | ❌ Not Supported | - |
| XML | ❌ Not Supported | - |

### 8.2 Parsing Methods

| Method | Status | Implementation |
|--------|--------|----------------|
| Delimited | ✅ Full | `String.split(delimiter)` |
| Fixed-Width | ⚠️ Fields Only | `startPosition`, `endPosition` exist but unused |
| Header-Based | ❌ Missing | No header row matching |

### 8.3 Column Operations

| Operation | Status | Details |
|-----------|--------|---------|
| Index-based extraction | ✅ Full | Works for all formats |
| Position-based extraction | ⚠️ Not Implemented | For fixed-width files |
| Header-name mapping | ❌ Missing | Cannot map by column name |
| Dynamic column detection | ❌ Missing | Must pre-configure all columns |

### 8.4 Amount Handling

| Type | Status | Implementation |
|------|--------|----------------|
| Split Columns (D/C) | ✅ Full | Separate debit/credit columns |
| Single Column | ✅ Full | Amount in one column, type in another |
| Signed Amount | ⚠️ Not Implemented | Negative = debit |
| Multi-currency | ✅ Supported | accountCurrency, refCurrency, transactionCurrency |

### 8.5 Filtering

| Filter Type | Status | Use Case |
|-------------|--------|----------|
| Line Start | ✅ Implemented | Skip non-transaction lines |
| Line End | ✅ Implemented | Filter by suffix |
| Contains | ✅ Implemented | Include/exclude patterns |
| Regex | ✅ Implemented | Complex patterns |
| Header Skip | ✅ Implemented | Skip N lines from top |
| Footer Skip | ✅ Implemented | Skip N lines from bottom |
| Transaction Type | ⚠️ Configured Only | `GFRTrantypeFilter` not used in processing |

### 8.6 Preview Features

| Feature | Status | Details |
|---------|--------|---------|
| File Preview | ✅ Full | Display parsed transactions |
| Pagination | ✅ Full | Page-based navigation |
| Search | ✅ Full | Case-insensitive search across all columns |
| Sorting | ✅ Full | Column-based ascending/descending |
| Caching | ✅ Full | 15-minute TTL, auto-eviction |
| Export | ❌ Missing | No CSV/Excel export |

---

## 9. API ENDPOINTS

### 9.1 Configuration Management

#### POST `/api/v1/gfr/add`
**Create New Configuration**

**Request**:
```json
{
  "configName": "PAYPAL_FINACLE_RECONCILIATION_CONFIG",
  "reconType": "PAYPAL",
  "fileType": "FINACLE",
  "mgtType": "RECONCILIATION",
  "delimiter": "|",
  "sheetIndex": 0,
  "totalColumns": 20,
  "amountFormat": "split_columns",
  "columns": [
    {
      "colName": "accountNumber",
      "colIndex": 0,
      "format": null,
      "mandatory": true
    },
    {
      "colName": "tranDate",
      "colIndex": 1,
      "format": "dd-MM-yyyy",
      "mandatory": true
    }
  ],
  "lineFilter": {
    "lineIdentifierType": "starts_with",
    "lineIdentifierValue": "TXN",
    "skipHeaderLines": 2,
    "skipFooterLines": 1
  },
  "trantypeFilter": {
    "tranTypeIdentifier": "amount_columns",
    "debitIdentifier": "D",
    "creditIdentifier": "C"
  }
}
```

**Response**: `200 OK`

---

#### PUT `/api/v1/gfr/update`
**Update Existing Configuration**

**Request**: Same as POST with `id` field

**Response**: `200 OK`

---

#### GET `/api/v1/gfr?page=0&size=20&sort=createdAt`
**List All Configurations**

**Response**:
```json
{
  "data": [
    {
      "id": 1,
      "configName": "PAYPAL_FINACLE_RECONCILIATION_CONFIG",
      "reconType": "PAYPAL",
      "fileType": "FINACLE",
      "createdAt": "2025-12-08T10:00:00"
    }
  ],
  "currentPage": 0,
  "totalItems": 50,
  "totalPages": 3
}
```

---

#### GET `/api/v1/gfr/{id}`
**Get Configuration Details**

**Response**:
```json
{
  "id": 1,
  "configName": "PAYPAL_FINACLE_RECONCILIATION_CONFIG",
  "createdAt": "2025-12-08T10:00:00",
  "createdBy": "admin",
  "reconTypes": [
    {
      "id": 1,
      "reconType": "PAYPAL",
      "mgtType": "RECONCILIATION",
      "fileTypes": [
        {
          "id": 1,
          "fileType": "FINACLE",
          "delimiter": "|",
          "totalColumns": 20,
          "columns": [...]
        }
      ]
    }
  ]
}
```

---

### 9.2 Preview

#### POST `/api/v1/gfr/preview?reconDate=2025-12-08&page=0&size=25&sort=-amount&searchValue=PAYPAL&previewId={uuid}`
**Preview File Parsing**

**Request Body**: `GFRProductConfigRequest` (same as add/update)

**Response**:
```json
{
  "previewId": "550e8400-e29b-41d4-a716-446655440000",
  "headers": [
    "account", "tranDate", "tranId", "amount", "tranType"
  ],
  "rows": [
    ["1234567890", "2025-12-08", "TXN001", 1000.00, "D"],
    ["0987654321", "2025-12-08", "TXN002", 500.50, "C"]
  ],
  "page": 0,
  "size": 25,
  "totalElements": 1500,
  "totalPages": 60
}
```

**Query Parameters**:
- `reconDate`: Date in format `YYYY-MM-dd`
- `page`: Page number (0-indexed)
- `size`: Page size
- `sort`: Column name (prefix `-` for descending)
- `searchValue`: Search term (case-insensitive)
- `previewId`: For cached results (optional, returned in first response)

---

### 9.3 Utilities

#### GET `/api/v1/gfr/fileTypes`
**Get Available File Types**

**Response**:
```json
["FINACLE", "THIRDPARTY", "MPESA", "EQUITY"]
```

---

#### GET `/api/v1/gfr/reconTypes`
**Get Available Recon Types**

**Response**:
```json
["PAYPAL", "MONEYGRAM", "KPLC", "AIRTIME"]
```

---

## 10. DATA FLOW DIAGRAMS

### 10.1 Configuration Creation Flow

```
User → GFRController.addGFRConfig()
          ↓
    GFRService.addGFRConfiguration()
          ↓
    Validate: Check duplicate configName
          ↓
    Create GFRFileColumnConfig entities (from request.columns)
          ↓
    Create GFRLineFilter entity (from request.lineFilter)
          ↓
    Create GFRTrantypeFilter entity (from request.trantypeFilter)
          ↓
    Create GFRFiletypeConfig entity
          ├── Set columns
          ├── Set lineFilter
          └── Set trantypeFilter
          ↓
    Create GFRReconTypeConfig entity
          └── Set fileTypes
          ↓
    Create GFRProductConfig entity
          └── Set reconTypes
          ↓
    Save to database (cascades all relationships)
          ↓
    Return 200 OK
```

---

### 10.2 File Processing Flow (Delimited)

```
GlobalFileReader.readTransactionsFile()
    ↓
ReconTypeConfigProcessor.globalFileProcessor()
    ├── Build configName: "PAYPAL_FINACLE_RECONCILIATION_CONFIG"
    ├── Load config (DB or Preview)
    └── Validate mandatory columns
    ↓
GlobalFileReader.processTransactionsFiles()
    ├── For each file:
    │   ├── Check extension
    │   └── Route to reader
    │
    └── GlobalFileTypeReaders.processedTXTTransactionsFile()
            ├── BufferedReader: read all lines
            ├── applySkips(lines, skipHeader, skipFooter)
            ├── applyLineFilter(lines, fileInfo)
            │   └── Filter by: starts_with, ends_with, contains, regex
            ├── For each filtered line:
            │   └── extractFileData()
            │       ├── Split by delimiter
            │       ├── Resize array to totalColumns
            │       ├── extractAmount() → (amount, tranType)
            │       ├── getStringValue() for each column
            │       └── Build TransactionRecord
            │
            └── Return List<TransactionRecord>
```

---

### 10.3 Preview Search & Sort Flow

```
GFRService.previewGFRConfig()
    ↓
Check if previewId exists:
    ├── YES: Fetch from PreviewCacheService
    └── NO:  Process file → cache results → generate previewId
    ↓
applySearchSortAndPage(headers, rows, page, size, sort, searchValue)
    ↓
1. Filter rows by searchValue (if provided)
   └── Case-insensitive search across all columns
    ↓
2. Sort rows (if sort parameter provided)
   ├── Parse sort: "columnName" or "-columnName"
   ├── Find column index in headers
   └── Sort using compareCells()
       ├── Handle null values
       ├── Numeric comparison for numbers
       └── String comparison otherwise
    ↓
3. Paginate
   ├── Calculate start = page * size
   ├── Calculate end = min(start + size, total)
   └── Slice rows[start:end]
    ↓
4. Build PreviewPageDTO
   └── Return with metadata (totalPages, totalElements, etc.)
```

---

## 11. IMPLEMENTATION GAPS

### 11.1 Critical Gaps ⚠️

#### 1. Fixed-Width File Parsing
**Status**: ⚠️ **NOT IMPLEMENTED**

**Existing Infrastructure**:
```java
// GFRFileColumnConfig.java
private Integer startPosition;
private Integer endPosition;

// GFRFiletypeConfig.java
private String parsingMethod; // "delimited" | "fixed_width"
```

**Missing**:
- No extraction logic using `startPosition`/`endPosition`
- No fixed-width reader in `GlobalFileTypeReaders`
- No validation for position conflicts

**Required Implementation**:
```java
private String extractFixedWidthValue(String line, Integer start, Integer end) {
    if (line == null || start == null || end == null) return "";
    if (start < 0 || end > line.length() || start >= end) {
        throw new FileReaderException("Invalid position range");
    }
    return line.substring(start, end).trim();
}
```

---

#### 2. RRN Builder Execution Engine
**Status**: ⚠️ **MODELS ONLY**

**Existing**:
- ✅ Database schema complete
- ✅ Entity models (`ReferencePipeline`, `ReferenceRule`, subtypes)
- ✅ Condition system (`RuleCondition`, `ConditionOperator`, `ConditionLogic`)

**Missing**:
- ❌ Rule evaluation engine
- ❌ Condition evaluator
- ❌ Pipeline executor
- ❌ Integration with `TransactionRecord.rrn` field

**Required Components**:
```java
// Service to execute RRN generation
public interface RRNBuilderService {
    String generateRRN(String[] transactionRow, ReferencePipeline pipeline);
}

// Condition evaluator
public class ConditionEvaluator {
    boolean evaluate(RuleCondition condition, String cellValue);
    boolean evaluateAll(List<RuleCondition> conditions, String[] row, ConditionLogic logic);
}

// Rule executors (one per type)
public interface RuleExecutor {
    String execute(ReferenceRule rule, String[] row);
}
```

---

#### 3. Transaction Type Filter Usage
**Status**: ⚠️ **CONFIGURED BUT UNUSED**

**Existing**:
```java
// GFRTrantypeFilter entity exists
private String tranTypeIdentifier;     // "amount_columns", "column", etc.
private String tranTypeIdentifierValue;
private String colName;
private String debitIdentifier;        // "D"
private String creditIdentifier;       // "C"
```

**Problem**:
- Currently only `amount_columns` is used implicitly in `extractAmount()`
- Other identifiers (`column`, `contains`, `starts_with`, `ends_with`, `regex`) are ignored
- No dynamic transaction type detection

**Required**:
```java
private String extractTransactionType(String[] values, GFRTrantypeFilter filter) {
    switch (filter.getTranTypeIdentifier()) {
        case "column":
            return getStringValue(values, Integer.parseInt(filter.getColName()));
        case "contains":
            String cellValue = getStringValue(values, Integer.parseInt(filter.getColName()));
            if (cellValue.contains(filter.getDebitIdentifier())) return "D";
            if (cellValue.contains(filter.getCreditIdentifier())) return "C";
            return "UNKNOWN";
        // ... handle other identifiers
    }
}
```

---

#### 4. Balance Builder
**Status**: ❌ **NOT FOUND**

**Expected Functionality**:
- Running balance calculation
- Opening/closing balance tracking
- Balance validation against file totals

**No Evidence Of**:
- No `BalanceBuilder` class
- No balance-related fields in `TransactionRecord`
- No balance calculation logic

---

### 11.2 Minor Gaps

#### 5. Custom Delimiter
**Field exists but not used**:
```java
// GFRFiletypeConfig.java
private String customDelimiter; // NOT USED
```

Should allow delimiters like `\t`, `||`, custom regex.

---

#### 6. Signed Amount Format
**Mentioned but not implemented**:
```java
// Comments reference "signed" format
// Expected: negative amounts = debits, positive = credits
```

---

#### 7. Header-Based Column Mapping
**No support for**:
- Reading column headers from first row
- Mapping columns by name instead of index
- Auto-detecting column positions

---

#### 8. Export Functionality
**Preview supports view but not export**:
- No CSV export
- No Excel export
- No PDF export

---

## 12. ENHANCEMENT ROADMAP

### Phase 1: Critical Fixes (Priority: HIGH)

#### 1.1 Fixed-Width File Support
**Tasks**:
- [ ] Add `processedFixedWidthFile()` method
- [ ] Implement position-based extraction
- [ ] Add validation for overlapping positions
- [ ] Update `ReconTypeConfigProcessor` to pass position data
- [ ] Add unit tests for fixed-width parsing

**Estimated Effort**: 2-3 days

---

#### 1.2 RRN Builder Execution
**Tasks**:
- [ ] Create `RRNBuilderService` interface
- [ ] Implement `ConditionEvaluator`
- [ ] Implement rule executors:
  - [ ] `DirectRuleExecutor`
  - [ ] `RegexRuleExecutor`
  - [ ] `SubstringRuleExecutor`
  - [ ] `CombineRuleExecutor`
  - [ ] `ConstantRuleExecutor`
- [ ] Create `PipelineExecutor` with fallback logic
- [ ] Integrate with `GlobalFileReader`
- [ ] Add RRN generation to `TransactionRecord`
- [ ] Create CRUD APIs for `ReferencePipeline`
- [ ] Add unit tests for all rule types

**Estimated Effort**: 5-7 days

---

#### 1.3 Transaction Type Filter Implementation
**Tasks**:
- [ ] Implement `extractTransactionType()` method
- [ ] Support all identifier types:
  - [ ] `column`
  - [ ] `contains`
  - [ ] `starts_with`
  - [ ] `ends_with`
  - [ ] `regex`
- [ ] Integrate with `extractFileData()`
- [ ] Add validation rules
- [ ] Update preview to show transaction type detection

**Estimated Effort**: 1-2 days

---

### Phase 2: Feature Enhancements (Priority: MEDIUM)

#### 2.1 Balance Builder
**Tasks**:
- [ ] Design balance calculation strategy
- [ ] Add balance fields to `TransactionRecord`
- [ ] Implement running balance calculation
- [ ] Support opening/closing balance validation
- [ ] Add balance reconciliation reports

**Estimated Effort**: 3-4 days

---

#### 2.2 Header-Based Mapping
**Tasks**:
- [ ] Add header row detection option
- [ ] Implement column name matching
- [ ] Support fuzzy matching (e.g., "Trans Date" → "tranDate")
- [ ] Add header mapping UI/API
- [ ] Auto-detect column positions

**Estimated Effort**: 2-3 days

---

#### 2.3 Export Functionality
**Tasks**:
- [ ] Add CSV export endpoint
- [ ] Add Excel export (Apache POI)
- [ ] Add PDF export (iText)
- [ ] Support filtered/sorted exports
- [ ] Add export history tracking

**Estimated Effort**: 2-3 days

---

#### 2.4 Advanced Amount Formats
**Tasks**:
- [ ] Implement signed amount format
- [ ] Support multi-currency calculations
- [ ] Add currency conversion logic
- [ ] Handle amount formatting (e.g., "1,000.50")

**Estimated Effort**: 1-2 days

---

### Phase 3: Optimization & UX (Priority: LOW)

#### 3.1 Performance
**Tasks**:
- [ ] Async file processing
- [ ] Parallel file reading
- [ ] Database query optimization
- [ ] Cache configuration in Redis
- [ ] Add file processing progress tracking

**Estimated Effort**: 3-4 days

---

#### 3.2 Validation & Error Handling
**Tasks**:
- [ ] Enhanced error messages
- [ ] Field-level validation errors
- [ ] Preview validation warnings
- [ ] Data quality reports

**Estimated Effort**: 2 days

---

#### 3.3 Monitoring & Logging
**Tasks**:
- [ ] Add processing metrics
- [ ] Performance monitoring
- [ ] Audit trail for config changes
- [ ] File processing history

**Estimated Effort**: 2 days

---

## 13. USAGE EXAMPLES

### Example 1: Create CSV Configuration

```java
GFRProductConfigRequest request = new GFRProductConfigRequest();
request.setConfigName("PAYPAL_THIRDPARTY_RECONCILIATION_CONFIG");
request.setReconType("PAYPAL");
request.setFileType("THIRDPARTY");
request.setMgtType("RECONCILIATION");
request.setDelimiter(",");
request.setTotalColumns(15);
request.setAmountFormat("split_columns");

List<GFRColumnConfigRequest> columns = new ArrayList<>();
columns.add(new GFRColumnConfigRequest(null, "accountNumber", 0, null, null, null, null, true, "string"));
columns.add(new GFRColumnConfigRequest(null, "tranDate", 1, null, null, null, "yyyy-MM-dd", true, "date"));
columns.add(new GFRColumnConfigRequest(null, "debitAmount", 5, null, null, null, null, false, "decimal"));
columns.add(new GFRColumnConfigRequest(null, "creditAmount", 6, null, null, null, null, false, "decimal"));
request.setColumns(columns);

GFRLineFilterRequest lineFilter = new GFRLineFilterRequest();
lineFilter.setLineIdentifierType("all");
lineFilter.setSkipHeaderLines(1);
lineFilter.setSkipFooterLines(0);
request.setLineFilter(lineFilter);

// POST to /api/v1/gfr/add
```

---

### Example 2: Preview File

```bash
curl -X POST "http://localhost:8080/api/v1/gfr/preview?reconDate=2025-12-08&page=0&size=25" \
  -H "Content-Type: application/json" \
  -d '{
    "configName": "PAYPAL_THIRDPARTY_RECONCILIATION_CONFIG",
    "reconType": "PAYPAL",
    "fileType": "THIRDPARTY",
    "delimiter": ",",
    "totalColumns": 15,
    "amountFormat": "split_columns",
    "columns": [...]
  }'
```

---

### Example 3: Search & Sort Preview

```bash
# First request - get previewId
curl "http://localhost:8080/api/v1/gfr/preview?reconDate=2025-12-08&page=0&size=25"

# Response includes: "previewId": "550e8400-..."

# Subsequent requests - use previewId for instant results
curl "http://localhost:8080/api/v1/gfr/preview?previewId=550e8400-...&page=1&size=25&sort=-amount&searchValue=PAYPAL"
```

---

## 14. TESTING CHECKLIST

### Unit Tests Required

- [ ] `GlobalFileTypeReaders`
  - [ ] CSV parsing with various delimiters
  - [ ] TXT delimited parsing
  - [ ] XLSX parsing with multiple sheets
  - [ ] Line filter types (all 6)
  - [ ] Amount extraction (split_columns, single_column)
  - [ ] Edge cases (empty files, malformed lines)

- [ ] `ReconTypeConfigProcessor`
  - [ ] Config loading from DB
  - [ ] Preview config mapping
  - [ ] Column validation
  - [ ] Date format validation

- [ ] `GFRService`
  - [ ] CRUD operations
  - [ ] Preview caching
  - [ ] Search functionality
  - [ ] Sorting logic
  - [ ] Pagination

- [ ] `PreviewCacheService`
  - [ ] TTL expiration
  - [ ] Eviction logic
  - [ ] Concurrent access

---

### Integration Tests Required

- [ ] End-to-end file processing
- [ ] Configuration create → process → preview flow
- [ ] Multi-file processing
- [ ] Large file handling (performance)
- [ ] Concurrent preview requests

---

## 15. KNOWN LIMITATIONS

1. **No Streaming**: Files loaded entirely into memory
2. **No Batch Processing**: Processes one file at a time
3. **Limited Error Recovery**: Fails on first error
4. **No Partial Parsing**: Cannot skip invalid rows
5. **Cache Eviction**: No LRU, only time-based
6. **No Versioning**: Config changes affect all historical data
7. **No Rollback**: Failed processing leaves no audit trail

---

## 16. DEPENDENCIES

### Maven Dependencies (Expected)

```xml
<!-- File Processing -->
<dependency>
    <groupId>com.opencsv</groupId>
    <artifactId>opencsv</artifactId>
</dependency>

<dependency>
    <groupId>org.apache.poi</groupId>
    <artifactId>poi-ooxml</artifactId>
</dependency>

<!-- JSON Processing -->
<dependency>
    <groupId>com.fasterxml.jackson.core</groupId>
    <artifactId>jackson-databind</artifactId>
</dependency>

<!-- Hibernate JSON Type -->
<dependency>
    <groupId>io.hypersistence</groupId>
    <artifactId>hypersistence-utils-hibernate-60</artifactId>
</dependency>

<!-- Spring Boot -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>
```

---

## SUMMARY

The **GlobalFileReader** package is a **robust, production-ready file parsing framework** with:

✅ **Strengths**:
- Dynamic configuration
- Multiple file format support
- Advanced filtering
- Preview with caching
- Extensible architecture
- RRN builder framework (models)

⚠️ **Critical Gaps**:
- Fixed-width parsing not implemented
- RRN builder execution missing
- Transaction type filter not fully utilized
- No balance builder

🚀 **Quick Wins**:
1. Implement fixed-width support (2-3 days)
2. Activate transaction type filters (1-2 days)
3. Build RRN execution engine (5-7 days)

**Total Estimated Effort for Complete Implementation**: ~15-20 days

---

**Document Version**: 1.0  
**Last Updated**: 2025-12-08  
**Author**: AI Assistant (Premium Model Analysis)  
**Scope**: Complete architecture analysis of GlobalFileReader package

