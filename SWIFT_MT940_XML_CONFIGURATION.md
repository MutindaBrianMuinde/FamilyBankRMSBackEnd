# SWIFT MT940 XML Column Configuration

## Problem Diagnosis

The code is **finding the `<Ntry>` elements successfully** (91 records found), but all values are returning `null` because **the `xmlPath` column configurations are not set in the database**.

## Required Column Configurations

Based on your SWIFT MT940 XML structure, configure these `xmlPath` values for product ID `1000004328_4`:

### XML Structure Reference
```xml
<Ntry>
    <Amt Ccy="UGX">146080000.</Amt>
    <CdtDbtInd>CRDT</CdtDbtInd>
    <Sts>
        <Cd>BOOK</Cd>
    </Sts>
    <ValDt>
        <Dt>2025-05-05</Dt>
    </ValDt>
    <BkTxCd>
        <Prtry>
            <Cd>202</Cd>
        </Prtry>
    </BkTxCd>
    <NtryDtls>
        <TxDtls>
            <Refs>
                <MsgId>0082407354</MsgId>
                <InstrId>0082407354</InstrId>
                <EndToEndId>3348375-4</EndToEndId>
                <UETR>099e0ec8-aa41-43f3-80e5-f2e0a9530e55</UETR>
            </Refs>
            <Amt Ccy="UGX">146080000.</Amt>
            <CdtDbtInd>CRDT</CdtDbtInd>
            <BkTxCd>
                <Prtry>
                    <Cd>202</Cd>
                </Prtry>
            </BkTxCd>
            <RltdPties>
                <Dbtr>
                    <Agt>
                        <FinInstnId>
                            <BICFI>CBKEKENX</BICFI>
                        </FinInstnId>
                    </Agt>
                </Dbtr>
            </RltdPties>
        </TxDtls>
    </NtryDtls>
</Ntry>
```

## Database Configuration Table

| colName | xmlPath | extractionType | defaultValue | Notes |
|---------|---------|----------------|--------------|-------|
| **amount** | `Amt` | element | - | Direct child of `<Ntry>` |
| **tranType** | `CdtDbtInd` | element | - | "CRDT" or "DBIT" |
| **tranDate** | `ValDt.Dt` | element | - | Nested: ValDt → Dt |
| **tranId** | `NtryDtls.TxDtls.Refs.UETR` | element | - | Transaction ID (UUID format) |
| **tranParticulars** | `NtryDtls.TxDtls.Refs.MsgId` | element | - | Message ID |
| **tranRef** | `NtryDtls.TxDtls.Refs.InstrId` | element | - | Instruction ID |
| **chequeNumber** | `NtryDtls.TxDtls.Refs.EndToEndId` | element | - | End-to-End ID |
| **currency** | `Amt@Ccy` | attribute | UGX | Currency attribute |
| **statusCode** | `Sts.Cd` | element | - | Status code (e.g., "BOOK") |
| **bankTransactionCode** | `BkTxCd.Prtry.Cd` | element | - | Bank transaction code |

## Account Number Configuration

The account number is in the parent `<Stmt>` element, not in each `<Ntry>`:

```xml
<Stmt>
    <Acct>
        <Id>
            <Othr>
                <Id>1000137258</Id>
            </Othr>
        </Id>
    </Acct>
    <Ntry>...</Ntry>
    <Ntry>...</Ntry>
</Stmt>
```

**Special handling needed**: The account is extracted separately from the statement level, not from each entry.

## SQL Update Example

```sql
-- Update column configurations for SWIFT MT940 XML (product 1000004328_4)
UPDATE gfr_file_column_config 
SET xml_path = 'Amt', extraction_type = 'element'
WHERE product_config_id = (SELECT id FROM gfr_product_config WHERE product_id = '1000004328_4')
  AND col_name = 'amount';

UPDATE gfr_file_column_config 
SET xml_path = 'CdtDbtInd', extraction_type = 'element'
WHERE product_config_id = (SELECT id FROM gfr_product_config WHERE product_id = '1000004328_4')
  AND col_name = 'tranType';

UPDATE gfr_file_column_config 
SET xml_path = 'ValDt.Dt', extraction_type = 'element'
WHERE product_config_id = (SELECT id FROM gfr_product_config WHERE product_id = '1000004328_4')
  AND col_name = 'tranDate';

UPDATE gfr_file_column_config 
SET xml_path = 'NtryDtls.TxDtls.Refs.UETR', extraction_type = 'element'
WHERE product_config_id = (SELECT id FROM gfr_product_config WHERE product_id = '1000004328_4')
  AND col_name = 'tranId';

UPDATE gfr_file_column_config 
SET xml_path = 'NtryDtls.TxDtls.Refs.MsgId', extraction_type = 'element'
WHERE product_config_id = (SELECT id FROM gfr_product_config WHERE product_id = '1000004328_4')
  AND col_name = 'tranParticulars';

UPDATE gfr_file_column_config 
SET xml_path = 'Amt@Ccy', extraction_type = 'attribute'
WHERE product_config_id = (SELECT id FROM gfr_product_config WHERE product_id = '1000004328_4')
  AND col_name = 'currency';
```

## Testing After Configuration

After updating the database:

1. **Restart the application** to reload configurations
2. **Upload the same XML file**
3. **Expected logs**:
```
DEBUG: Extracted value for tranId: '099e0ec8-aa41-43f3-80e5-f2e0a9530e55' from path: NtryDtls.TxDtls.Refs.UETR
DEBUG: Extracted value for amount: '146080000.' from path: Amt
DEBUG: Extracted value for tranType: 'CRDT' from path: CdtDbtInd
INFO: Captured 91 transactions with values
```

4. **Verify response** contains actual data, not null values

## Path Syntax Guide

### Element Paths
- **Direct child**: `Amt` (finds `<Amt>` as direct child)
- **Nested element**: `ValDt.Dt` (navigates ValDt → Dt)
- **Deep nesting**: `NtryDtls.TxDtls.Refs.UETR` (4 levels deep)

### Attribute Paths
- **Element attribute**: `Amt@Ccy` (gets Ccy attribute of Amt element)
- **Current element**: `@Ccy` (gets Ccy attribute of current element)

### Extraction Types
- **element**: Extract text content of element
- **attribute**: Extract attribute value (requires @ in path)
- **mixed**: Try element first, fallback to attribute

---

**Action Required**: Update your database configuration with the `xmlPath` values shown above!
