package co.ke.emtechhousee.emtr.Settlements.visa.service;

import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * VisaSettlementReportService
 * ─────────────────────────────────────────────────────────────────────────────
 * Generates a two-sheet Excel workbook for a given Visa settlement date.
 *
 * Sheet 1 — "Settlement Summary"
 *   Executive-level reconciliation for management review. Sections:
 *     1. VSS EVENING  — international USD settlement (EVNG)
 *     2. VSS MORNING  — KES domestic settlement (MNG)
 *     3. ATM          — acquiring interchange fees breakdown (KES)
 *     4. EPIN         — issuer outflows, multi-currency, no conversion
 *     5. FBLK         — domestic cardholder purchases (KES)
 *     6. VCB          — Victoria Commercial Bank settlement (KES + USD)
 *     Reconciliation rows: ATM vs VSS, FBLK vs VSS
 *
 * Sheet 2 — "Posting Batch (IBOS)"
 *   FBLIVE.DETB_UPLOAD_DETAIL format, ready for IBOS/Finacle upload.
 *   Font: Times New Roman 12pt.  DR rows: red.  CR rows: green.
 *
 * Currency policy:
 *   No cross-currency conversion.  KES stays KES, USD stays USD.
 *   EPIN rows post in native (foreign) currency, amount = 1:1 (no fx applied here).
 *
 * GL Routing:
 *   ATM international fees (ATM NO AF, ATM TRAVEL…) → I03006019  CR
 *   ATM national commission (ATM NATL, BAL INQ NATL) → L50210053  CR
 *   EPIN (all types)                                 → L50210055  DR
 *   FBLK domestic purchases                          → A20020040  DR
 *   VSS EVNG net settlement                          → L50210026  D/C
 *   VSS EVNG issuer reimb fees                       → I03006033  CR
 *   VSS EVNG Visa charges                            → E11012008  DR
 *   VSS MNG  net settlement                          → L50210053  D/C
 *   VSS MNG  issuer reimb fees                       → I03006033  CR
 *   VCB KES  net settlement entries                  → 046000039723
 *   VCB USD  net settlement entries                  → 046000039724
 *
 * Required repository method:
 *   List<Settlements> findAllByModuleTypeIdAndSettlementDate(Long moduleTypeId, Date date);
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VisaSettlementReportService {

    private final SettlementRepository  settlementRepository;
    private final VisaSettlementService visaSettlementService;

    // ── Posting batch constants ───────────────────────────────────────────────
    private static final String SOURCE_CODE = "EXTSYS";
    private static final String BATCH_NO    = "0050";
    private static final String BRANCH_CODE = "000";
    private static final String UPLOAD_STAT = "O";
    private static final String TXN_CODE    = "ATA";
    private static final String FIN_CYCLE   = "FY2026";

    // ── File name tags (must match Settlements.fileName values) ───────────────
    private static final String FILE_ATM      = "ATM";
    private static final String FILE_EPIN     = "EPIN";
    private static final String FILE_FBLK     = "FBLK";
    private static final String FILE_VSS_EVNG = "VSS_EVNG";
    private static final String FILE_VSS_MNG  = "VSS_MNG";
    private static final String FILE_VCB      = "VSS_VCB";

    // ── GL accounts ───────────────────────────────────────────────────────────
    private static final String GL_ATM_INTL     = "I03006019";
    private static final String GL_ATM_NATL     = "L50210053";
    private static final String GL_ISSUER_REIMB = "I03006033";
    private static final String GL_EVNG_SETTLE  = "L50210026";
    private static final String GL_MNG_SETTLE   = "L50210053";
    private static final String GL_VISA_CHARGES = "E11012008";
    private static final String GL_EPIN         = "L50210055";
    private static final String GL_FBLK         = "A20020040";
    private static final String GL_VCB_KES      = "046000039723";
    private static final String GL_VCB_USD      = "046000039724";

    // ── ATM fee type routing ──────────────────────────────────────────────────
    private static final Set<String> ATM_INTL_TYPES = Set.of(
            "ATM NO AF","ATM TRAVEL","ATM BALANCE INQ",
            "CEMEA BAL INQ","CEMEA ISS DCLNE","ATM DECLINE","ISS DCLINE NATL");
    private static final Set<String> ATM_NATL_TYPES = Set.of(
            "ATM NATL","BAL INQ NATL");

    // ── Colours (6-char hex) ──────────────────────────────────────────────────
    private static final String C_NAV   = "1F3864";
    private static final String C_MID   = "2E75B6";
    private static final String C_LIGHT = "BDD7EE";
    private static final String C_TOTAL = "FFF2CC";
    private static final String C_OK    = "E2EFDA";
    private static final String C_WARN  = "FCE4D6";
    private static final String C_ZEBRA = "F2F7FB";
    private static final String C_WHITE = "FFFFFF";
    private static final String C_RECON = "305496";

    // ═════════════════════════════════════════════════════════════════════════
    // PUBLIC ENTRY POINT
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * @param moduleTypeId   must be VISASETTLEMENTS reconType
     * @param settlementDate yyyy-MM-dd
     * @param fxRateUsdKes   displayed in the title block only (no conversion applied)
     * @param batchNumber    IBOS batch number override (default "0050")
     * @return raw .xlsm bytes
     */
    public byte[] generateReport(Long moduleTypeId,
                                 String settlementDate,
                                 BigDecimal fxRateUsdKes,
                                 String batchNumber) throws Exception {

        visaSettlementService.resolveAndValidate(moduleTypeId);
        Date   date  = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
        String batch = (batchNumber != null && !batchNumber.isBlank()) ? batchNumber : BATCH_NO;

        log.info("[VisaSettlementReportService] module={} date={}", moduleTypeId, settlementDate);

        List<Settlements> all = settlementRepository
                .findAllByModuleTypeIdAndSettlementDate(moduleTypeId, date);
        if (all.isEmpty())
            throw new IllegalStateException("No settlement records found for " + settlementDate);

        Map<String, List<Settlements>> byFile = all.stream()
                .collect(Collectors.groupingBy(s -> s.getFileName() != null ? s.getFileName() : "UNKNOWN"));

        List<Settlements> atmList  = byFile.getOrDefault(FILE_ATM,      Collections.emptyList());
        List<Settlements> epinList = byFile.getOrDefault(FILE_EPIN,     Collections.emptyList());
        List<Settlements> fblkList = byFile.getOrDefault(FILE_FBLK,     Collections.emptyList());
        List<Settlements> evngList = byFile.getOrDefault(FILE_VSS_EVNG, Collections.emptyList());
        List<Settlements> mngList  = byFile.getOrDefault(FILE_VSS_MNG,  Collections.emptyList());
        List<Settlements> vcbList  = byFile.getOrDefault(FILE_VCB,      Collections.emptyList());

        try (XSSFWorkbook wb = new XSSFWorkbook(XSSFWorkbookType.XLSM);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            StyleKit sk = new StyleKit(wb);
            buildSummarySheet(wb, sk, settlementDate, fxRateUsdKes,
                    atmList, epinList, fblkList, evngList, mngList, vcbList);
            buildPostingSheet(wb, sk, settlementDate, batch,
                    atmList, epinList, fblkList, evngList, mngList, vcbList);

            wb.write(out);
            return out.toByteArray();
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // SHEET 1 — Settlement Summary
    // ═════════════════════════════════════════════════════════════════════════

    private void buildSummarySheet(XSSFWorkbook wb, StyleKit sk,
                                   String settlementDate, BigDecimal fxRate,
                                   List<Settlements> atm,  List<Settlements> epin,
                                   List<Settlements> fblk, List<Settlements> evng,
                                   List<Settlements> mng,  List<Settlements> vcb) {

        XSSFSheet sh = wb.createSheet("Settlement Summary");
        sh.setColumnWidth(0, 5  * 256);
        sh.setColumnWidth(1, 52 * 256);
        sh.setColumnWidth(2, 22 * 256);
        sh.setColumnWidth(3, 22 * 256);
        sh.setColumnWidth(4, 18 * 256);
        sh.setColumnWidth(5, 22 * 256);
        sh.setDefaultRowHeightInPoints(15f);
        sh.createFreezePane(0, 4);

        int r = 0;
        r = writeTitle(sh, sk, r, settlementDate, fxRate);
        r++; // blank row

        // ── 1. VSS EVNG ──────────────────────────────────────────────────────
        r = secHdr(sh, sk, r, "1. VSS EVENING — International Settlement (USD)", C_NAV);
        r = colHdr(sh, sk, r, new String[]{"","Description","KES Amount","USD Amount","Direction","Currency"});
        r = vssRow(sh, sk, r, "FUNDS TRANSFER AMOUNT",                     evng, "FUNDS TRANSFER AMOUNT",                      "USD", true);
        r = vssRow(sh, sk, r, "  Total Acquirer Interchange",               evng, "TOTAL ACQUIRER INTERCHANGE",                 "USD", false);
        r = vssRow(sh, sk, r, "    ACQ KES Total ATM Cash",                 evng, "ACQ KES TOTAL ATM CASH",                     "USD", false);
        r = vssRow(sh, sk, r, "    ACQ KES Total Purchase",                 evng, "ACQ KES TOTAL PURCHASE",                     "USD", false);
        r = vssRow(sh, sk, r, "    ACQ USD Total Purchase",                 evng, "ACQ USD TOTAL PURCHASE",                     "USD", false);
        r = vssRow(sh, sk, r, "    Other Interchange (FEE COLLECT)",        evng, "TOTAL OTHER INTERCHANGE",                    "USD", false);
        r = vssRow(sh, sk, r, "  Issuer Interchange — SUMM 423932",         evng, "TOTAL ISSUER INTERCHANGE SUMM 423932",       "USD", false);
        r = vssRow(sh, sk, r, "  Issuer Interchange — SUMM 423933",         evng, "TOTAL ISSUER INTERCHANGE SUMM 423933",       "USD", false);
        r = vssRow(sh, sk, r, "  Issuer Interchange — BIN 411556",          evng, "TOTAL ISSUER INTERCHANGE SUMM BIN 411556",   "USD", false);
        r = vssRow(sh, sk, r, "  ISS Dispute FIN",                          evng, "ISS KES DISPUTE FIN",                        "USD", false);
        r = vssRow(sh, sk, r, "  ISS Dispute Response FIN",                 evng, "ISS KES DISPUTE RESP FIN",                   "USD", false);
        r = vssRow(sh, sk, r, "  ACQ USD Dispute FIN",                      evng, "ACQ USD DISPUTE FIN",                        "USD", false);
        r = vssRow(sh, sk, r, "  Reimbursement Fees — Issuer",              evng, "REIMBURSEMENT FEES TOTAL ISSUER",            "USD", false);
        r = vssRow(sh, sk, r, "  Total Visa Charges",                       evng, "TOTAL VISA CHARGES",                         "USD", false);
        r = vssRow(sh, sk, r, "  Net Settlement — Family Bank LIM",         evng, "NET SETTLEMENT AMOUNT FAMILY BANK LIM",      "USD", false);
        r = vssRow(sh, sk, r, "  Net Settlement — International B",         evng, "NET SETTLEMENT AMOUNT INTERNATIONAL B",      "USD", false);
        r = vssRow(sh, sk, r, "  Net Settlement — BIN 411556",              evng, "NET SETTLEMENT AMOUNT SUMM BIN 411556",      "USD", false);
        r++;

        // ── 2. VSS MNG ───────────────────────────────────────────────────────
        r = secHdr(sh, sk, r, "2. VSS MORNING — Kenya National Net Settlement (KES)", C_NAV);
        r = colHdr(sh, sk, r, new String[]{"","Description","KES Amount","USD Amount","Direction","Currency"});
        r = vssRow(sh, sk, r, "FUNDS TRANSFER AMOUNT",               mng, "FUNDS TRANSFER AMOUNT",                       "KES", true);
        r = vssRow(sh, sk, r, "  ACQ ATM Cash (KES)",                mng, "ACQ KES TOTAL ATM CASH",                      "KES", false);
        r = vssRow(sh, sk, r, "  ACQ Total Purchase (KES)",          mng, "ACQ KES TOTAL PURCHASE",                      "KES", false);
        r = vssRow(sh, sk, r, "  Issuer Interchange — SUMM 423932",  mng, "INTERCHANGE VALUE TOTAL ISSUER SUMM 423932",  "KES", false);
        r = vssRow(sh, sk, r, "  Issuer Interchange — SUMM 423933",  mng, "INTERCHANGE VALUE TOTAL ISSUER SUMM 423933",  "KES", false);
        r = vssRow(sh, sk, r, "  ISS Dispute FIN",                   mng, "ISS KES DISPUTE FIN",                         "KES", false);
        r = vssRow(sh, sk, r, "  Reimbursement Fees — Issuer",       mng, "REIMBURSEMENT FEES TOTAL ISSUER",             "KES", false);
        r = vssRow(sh, sk, r, "  Net Issuer Reimb — SUMM 423932",    mng, "NET ISSUER REIMB FEES SUMM 423932",           "KES", false);
        r = vssRow(sh, sk, r, "  Net Issuer Reimb — SUMM 423933",    mng, "NET ISSUER REIMB FEES SUMM 423933",           "KES", false);
        r++;

        // ── 3. ATM ───────────────────────────────────────────────────────────
        r = secHdr(sh, sk, r, "3. ATM TRANSACTIONS — Acquiring Interchange (KES)", C_MID);
        r = colHdr(sh, sk, r, new String[]{"","Description","KES Amount","","Count","GL Account"});

        List<Settlements> atmIntl = atm.stream().filter(s -> ATM_INTL_TYPES.contains(feeType(s))).collect(Collectors.toList());
        List<Settlements> atmNatl = atm.stream().filter(s -> ATM_NATL_TYPES.contains(feeType(s))).collect(Collectors.toList());
        List<Settlements> atmRev  = atm.stream().filter(s -> "0420".equals(s.getTransactionType())).collect(Collectors.toList());

        BigDecimal intlAmt = sumAmt(atmIntl);
        BigDecimal natlAmt = sumAmt(atmNatl);
        BigDecimal revAmt  = sumAmt(atmRev);
        BigDecimal atmNet  = intlAmt.add(natlAmt).add(revAmt);

        // Local (KES) ATM net: commission == 35 or commission == -35 are considered local
        // Net = sum of CR amounts minus sum of DR amounts (using the amount field)
        BigDecimal atmLocalNet = atm.stream()
                .filter(s -> s.getCommission() != null
                        && (s.getCommission().compareTo(new BigDecimal("35")) == 0
                            || s.getCommission().compareTo(new BigDecimal("-35")) == 0)
                        && s.getSettlementAmount() != null
                        && s.getSettlementAmount().compareTo(BigDecimal.ZERO) != 0)
                .map(s -> {
                    BigDecimal a = s.getAmount() != null ? s.getAmount() : BigDecimal.ZERO;
                    return "DR".equals(s.getPartTranType()) ? a.negate() : a;
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // International (USD) ATM net: commission is neither 35 nor -35, AND settlementAmount != 0
        // Net = sum of CR amounts minus sum of DR amounts (using the amount field)
        BigDecimal atmIntlNet = atm.stream()
                .filter(s -> (s.getCommission() == null
                        || (s.getCommission().compareTo(new BigDecimal("35")) != 0
                            && s.getCommission().compareTo(new BigDecimal("-35")) != 0))
                        && s.getSettlementAmount() != null
                        && s.getSettlementAmount().compareTo(BigDecimal.ZERO) != 0)
                .map(s -> {
                    BigDecimal a = s.getAmount() != null ? s.getAmount() : BigDecimal.ZERO;
                    return "DR".equals(s.getPartTranType()) ? a.negate() : a;
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long intlCount = atmIntl.stream().filter(s -> s.getSettlementAmount() != null && s.getSettlementAmount().compareTo(BigDecimal.ZERO) != 0).count();
        long natlCount = atmNatl.stream().filter(s -> s.getSettlementAmount() != null && s.getSettlementAmount().compareTo(BigDecimal.ZERO) != 0).count();
        long revCount  = atmRev.stream().filter(s -> s.getSettlementAmount() != null && s.getSettlementAmount().compareTo(BigDecimal.ZERO) != 0).count();
        long atmCount  = atm.stream().filter(s -> s.getSettlementAmount() != null && s.getSettlementAmount().compareTo(BigDecimal.ZERO) != 0).count();

        r = dataRow(sh, sk, r, "International ATM Fees",  intlAmt, null, intlCount + " txns", GL_ATM_INTL + " CR", false, 0);
        r = dataRow(sh, sk, r, "National ATM Commission", natlAmt, null, natlCount + " txns", GL_ATM_NATL + " CR", false, 0);
        r = dataRow(sh, sk, r, "Reversals (0420)",        revAmt,  null, revCount  + " rev",  "netted against above", false, 0);
        r = dataRow(sh, sk, r, "NET ATM Fees",            atmNet,  null, atmCount  + " total","",                    true,  0);

        Map<String, BigDecimal> feeMap = new LinkedHashMap<>();
        for (Settlements s : atm) {
            if (s.getSettlementAmount() == null || s.getSettlementAmount().compareTo(BigDecimal.ZERO) == 0) continue;
            feeMap.merge(feeType(s), s.getAmount() != null ? s.getAmount() : BigDecimal.ZERO, BigDecimal::add);
        }
        List<Map.Entry<String, BigDecimal>> feeSorted = feeMap.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed()).collect(Collectors.toList());
        for (Map.Entry<String, BigDecimal> e : feeSorted)
            r = dataRow(sh, sk, r, e.getKey(), e.getValue(), null, "", "", false, 2);
        r++;

        r = secHdr(sh, sk, r, "  ATM Reconciliation vs VSS", C_RECON);
        r = colHdr(sh, sk, r, new String[]{"","Check","Actual (ATM File)","Expected (VSS)","Variance","Status"});
        r = reconRow(sh, sk, r, "ATM Net Fees vs MNG ACQ ATM CASH (KES)",
                atmLocalNet, vssAmt(mng, "ACQ KES TOTAL ATM CASH"), "KES vs KES (local only)");
        r = reconRow(sh, sk, r, "ATM Net Fees vs EVNG ACQ ATM CASH (USD clearing scale)",
                atmIntlNet, vssAmt(evng, "ACQ KES TOTAL ATM CASH"), "USD clearing");
        r++;

        // ── 4. EPIN ──────────────────────────────────────────────────────────
        r = secHdr(sh, sk, r, "4. EPIN / INTERNATIONAL ATM — Issuer Outflows (Multi-Currency, no conversion)", C_MID);
        r = colHdr(sh, sk, r, new String[]{"","Description","Settled Amount","","Count","Currency"});

        List<Settlements> epinAtm  = filterTx(epin, "ATM CASH");
        List<Settlements> epinPur  = filterTx(epin, "PURCHASE");
        List<Settlements> epinCred = filterTx(epin, "MERCHANDISE CREDIT");
        BigDecimal epinAtmAmt  = sumAll(epinAtm);
        BigDecimal epinPurAmt  = sumAll(epinPur);
        BigDecimal epinCredAmt = sumAll(epinCred);
        BigDecimal epinTotal   = epinAtmAmt.add(epinPurAmt).add(epinCredAmt);

        r = dataRow(sh, sk, r, "International ATM Cash Withdrawals",  epinAtmAmt,  null, epinAtm.size()  + " txns", "EPIN ATM CASH",    false, 0);
        r = dataRow(sh, sk, r, "International Purchase Transactions",  epinPurAmt,  null, epinPur.size()  + " txns", "EPIN PURCHASE",    false, 0);
        r = dataRow(sh, sk, r, "Merchandise Credits",                  epinCredAmt, null, epinCred.size() + " txns", "EPIN MERCH",       false, 0);
        r = dataRow(sh, sk, r, "Total EPIN Settlements",               epinTotal,   null, epin.size()     + " total","",                 true,  0);

        Map<String, BigDecimal> ccyMap = new LinkedHashMap<>();
        for (Settlements s : epin)
            ccyMap.merge(isoFromNumeric(s.getCurrency()),
                    s.getSettlementAmount() != null ? s.getSettlementAmount() : BigDecimal.ZERO, BigDecimal::add);
        List<Map.Entry<String, BigDecimal>> ccySorted = ccyMap.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed()).collect(Collectors.toList());
        for (Map.Entry<String, BigDecimal> e : ccySorted)
            r = dataRow(sh, sk, r, e.getKey() + " transactions", e.getValue(), null, "", "native " + e.getKey(), false, 2);
        r++;

        // ── 5. FBLK ──────────────────────────────────────────────────────────
        r = secHdr(sh, sk, r, "5. FBLK — Domestic Cardholder Purchases (KES)", C_MID);
        r = colHdr(sh, sk, r, new String[]{"","Description","KES Amount","","Count","GL Account"});
        BigDecimal fblkTotal = sumAll(fblk);
        r = dataRow(sh, sk, r, "Domestic Purchase Settlements", fblkTotal, null, fblk.size() + " txns", GL_FBLK + " DR", true, 0);
        r++;

        r = secHdr(sh, sk, r, "  FBLK Reconciliation vs VSS MNG", C_RECON);
        r = colHdr(sh, sk, r, new String[]{"","Check","Actual (FBLK File)","Expected (VSS)","Variance","Status"});
        r = reconRow(sh, sk, r, "FBLK Total vs MNG ACQ KES TOTAL PURCHASE",
                fblkTotal, vssAmt(mng, "ACQ KES TOTAL PURCHASE"), "KES vs KES");
        r++;

        // ── 6. VCB ───────────────────────────────────────────────────────────
        r = secHdr(sh, sk, r, "6. VCB — Victoria Commercial Bank Settlement (Single File, KES + USD)", C_NAV);
        r = colHdr(sh, sk, r, new String[]{"","Description","KES Amount","USD Amount","Direction","Currency"});
        r = vssRow(sh, sk, r, "REIMB FEES TOTAL ISSUER (KES)",             vcb, "REIMBURSEMENT FEES TOTAL ISSUER KES",     "KES", false);
        r = vssRow(sh, sk, r, "NET SETTLEMENT AMOUNT SUMM 45474004 (KES)", vcb, "NET SETTLEMENT AMOUNT SUMM 45474004",     "KES", true);
        r = vssRow(sh, sk, r, "NET SETTLEMENT AMOUNT SUMM 49506605 (KES)", vcb, "NET SETTLEMENT AMOUNT SUMM 49506605",     "KES", false);
        r = vssRow(sh, sk, r, "REIMB FEES TOTAL ISSUER (USD)",             vcb, "REIMBURSEMENT FEES TOTAL ISSUER USD",     "USD", false);
        r = vssRow(sh, sk, r, "NET SETTLEMENT AMOUNT SUMM 45474004 (USD)", vcb, "NET SETTLEMENT AMOUNT SUMM 45474004 USD", "USD", true);
        r++;

        // ── Footnote ─────────────────────────────────────────────────────────
        XSSFRow fn = sh.createRow(r);
        fn.setHeightInPoints(14f);
        XSSFCell fnC = fn.createCell(0);
        fnC.setCellValue("Generated by EMTECH VisaSettlementReportService  |  Settlement Date: "
                + settlementDate + "  |  FX Rate (USD/KES): "
                + (fxRate != null ? fxRate.toPlainString() : "N/A")
                + "  |  CONFIDENTIAL — For Internal Use Only");
        sh.addMergedRegion(new CellRangeAddress(r, r, 0, 5));
        fnC.setCellStyle(sk.footnote());
    }

    // ═════════════════════════════════════════════════════════════════════════
    // SHEET 2 — Posting Batch
    // ═════════════════════════════════════════════════════════════════════════

    private void buildPostingSheet(XSSFWorkbook wb, StyleKit sk,
                                   String settlementDate, String batchNo,
                                   List<Settlements> atm,  List<Settlements> epin,
                                   List<Settlements> fblk, List<Settlements> evng,
                                   List<Settlements> mng,  List<Settlements> vcb)
            throws Exception {

        XSSFSheet sh = wb.createSheet("Posting Batch (IBOS)");
        int[] cw = {14,10,14,9,13,10,14,10,18,18,18,12,18,14,10,7,18,90,20};
        for (int i = 0; i < cw.length; i++) sh.setColumnWidth(i, cw[i] * 256);
        sh.setDefaultRowHeightInPoints(15f);
        sh.createFreezePane(0, 2);

        java.util.Date sDate = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
        String period = new SimpleDateFormat("MMM", Locale.ENGLISH).format(sDate).toUpperCase();

        // Row 0: file marker
        XSSFRow mkr = sh.createRow(0);
        mkr.setHeightInPoints(16f);
        setC(mkr, 0, "FBLIVE.DETB_UPLOAD_DETAIL", sk.batchMarker());
        setC(mkr, 1, "~~END~~",                    sk.batchMarker());

        // Row 1: headers
        String[] headers = {
                "SOURCE_CODE","BATCH_NO","BRANCH_CODE","CURR_NO","UPLOAD_STAT",
                "FIN_CYCLE","PERIOD_CODE","CCY_CD","INITIATION_DATE","AMOUNT",
                "LCY_EQUIVALENT","EXCH_RATE","ACCOUNT","ACCOUNT_BRANCH","TXN_CODE",
                "DR_CR","VALUE_DATE","ADDL_TEXT","INSTRUMENT_NO"
        };
        XSSFRow hdr = sh.createRow(1);
        hdr.setHeightInPoints(16f);
        for (int i = 0; i < headers.length; i++) setC(hdr, i, headers[i], sk.batchHeader());
        sh.setAutoFilter(new CellRangeAddress(1, 1, 0, headers.length - 1));

        int row = 2, ln = 1;

        // ── ATM International → I03006019 (individual, CR) ───────────────────
        for (Settlements s : atm) {
            if (!ATM_INTL_TYPES.contains(feeType(s))) continue;
            ln = batchRow(sh, sk, row++, ln, batchNo, period, "KES", sDate,
                    abs(s.getSettlementAmount()), GL_ATM_INTL,
                    "DR".equals(s.getPartTranType()) ? "D" : "C", sDate,
                    atmNarrative(s, settlementDate, "Service Fee Intl Fbl ATM"),
                    s.getReferenceNumber());
        }

        // ── ATM National → L50210053 (individual, CR) ────────────────────────
        for (Settlements s : atm) {
            if (!ATM_NATL_TYPES.contains(feeType(s))) continue;
            ln = batchRow(sh, sk, row++, ln, batchNo, period, "KES", sDate,
                    abs(s.getSettlementAmount()), GL_ATM_NATL,
                    "DR".equals(s.getPartTranType()) ? "D" : "C", sDate,
                    atmNarrative(s, settlementDate, "Comm CAW CAW Fbl ATM"),
                    s.getReferenceNumber());
        }

        // ── EPIN → L50210055 (individual, native currency, DR) ───────────────
        for (Settlements s : epin) {
            ln = batchRow(sh, sk, row++, ln, batchNo, period,
                    isoFromNumeric(s.getCurrency()), sDate,
                    abs(s.getSettlementAmount()), GL_EPIN,
                    "DR".equals(s.getPartTranType()) ? "D" : "C", sDate,
                    epinNarrative(s, settlementDate),
                    s.getReferenceNumber());
        }

        // ── FBLK → A20020040 (individual, KES, DR) ───────────────────────────
        for (Settlements s : fblk) {
            ln = batchRow(sh, sk, row++, ln, batchNo, period, "KES", sDate,
                    abs(s.getSettlementAmount()), GL_FBLK,
                    "DR".equals(s.getPartTranType()) ? "D" : "C", sDate,
                    fblkNarrative(s, settlementDate),
                    s.getReferenceNumber());
        }

        // ── VSS EVNG consolidated ─────────────────────────────────────────────
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, evng,
                "FUNDS TRANSFER AMOUNT",          GL_EVNG_SETTLE, "USD",
                "Visa EVNG Net Settlement " + settlementDate + " USD FUNDS TRANSFER VSS-110",
                "VSS-EVNG-FT");
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, evng,
                "REIMBURSEMENT FEES TOTAL ISSUER", GL_ISSUER_REIMB, "USD",
                "Visa EVNG Issuer Reimb Fees " + settlementDate + " USD VSS-130",
                "VSS-EVNG-REIMB");
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, evng,
                "TOTAL VISA CHARGES",              GL_VISA_CHARGES, "USD",
                "Visa EVNG Visa Charges " + settlementDate + " USD VSS-110",
                "VSS-EVNG-VCHRG");

        // ── VSS MNG consolidated ──────────────────────────────────────────────
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, mng,
                "FUNDS TRANSFER AMOUNT",          GL_MNG_SETTLE, "KES",
                "Visa MNG Net Settlement " + settlementDate + " KES FUNDS TRANSFER VSS-110",
                "VSS-MNG-FT");
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, mng,
                "REIMBURSEMENT FEES TOTAL ISSUER", GL_ISSUER_REIMB, "KES",
                "Visa MNG Issuer Reimb Fees " + settlementDate + " KES VSS-130",
                "VSS-MNG-REIMB");

        // ── VCB consolidated (KES) ────────────────────────────────────────────
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, vcb,
                "NET SETTLEMENT AMOUNT SUMM 45474004", GL_VCB_KES, "KES",
                "VCB KES Net Settlement SUMM 45474004 " + settlementDate,
                "VCB-KES-45474004");
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, vcb,
                "NET SETTLEMENT AMOUNT SUMM 49506605", GL_VCB_KES, "KES",
                "VCB KES Net Settlement SUMM 49506605 " + settlementDate,
                "VCB-KES-49506605");
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, vcb,
                "REIMBURSEMENT FEES TOTAL ISSUER KES", GL_ISSUER_REIMB, "KES",
                "VCB KES Issuer Reimb Fees " + settlementDate,
                "VCB-KES-REIMB");

        // ── VCB consolidated (USD) ────────────────────────────────────────────
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, vcb,
                "NET SETTLEMENT AMOUNT SUMM 45474004 USD", GL_VCB_USD, "USD",
                "VCB USD Net Settlement SUMM 45474004 " + settlementDate,
                "VCB-USD-45474004");
        ln = consolidatedRow(sh, sk, row++, ln, batchNo, period, sDate, vcb,
                "REIMBURSEMENT FEES TOTAL ISSUER USD", GL_ISSUER_REIMB, "USD",
                "VCB USD Issuer Reimb Fees " + settlementDate,
                "VCB-USD-REIMB");

        // End marker
        setC(sh.createRow(row), 0, "~~END~~", sk.batchMarker());

        log.info("[VisaSettlementReportService] Posting batch: {} data rows", row - 2);
    }

    /** Write one consolidated VSS/VCB posting row; skip if amount is zero. Returns updated lineNo. */
    private int consolidatedRow(XSSFSheet sh, StyleKit sk,
                                int rowIdx, int lineNo, String batchNo, String period,
                                java.util.Date sDate, List<Settlements> list,
                                String refNo, String glAccount, String ccy,
                                String narrative, String instrNo) {
        BigDecimal amt = vssAmt(list, refNo);
        if (amt.compareTo(BigDecimal.ZERO) == 0) return lineNo;
        String drCr = "DR".equals(vssDir(list, refNo)) ? "D" : "C";
        return batchRow(sh, sk, rowIdx, lineNo, batchNo, period, ccy, sDate,
                amt, glAccount, drCr, sDate, trunc(narrative, 105), instrNo);
    }

    /** Write one posting data row and return lineNo + 1. */
    private int batchRow(XSSFSheet sh, StyleKit sk,
                         int rowIdx, int lineNo, String batchNo, String period,
                         String ccy, java.util.Date initDate,
                         BigDecimal amount, String account, String drCr,
                         java.util.Date valueDate, String addlText, String instrNo) {

        XSSFRow row = sh.createRow(rowIdx);
        row.setHeightInPoints(15f);

        XSSFCellStyle txt  = sk.batchTxt();
        XSSFCellStyle num  = sk.batchNum();
        XSSFCellStyle dt   = sk.batchDt();
        XSSFCellStyle ctr  = sk.batchCenter();
        XSSFCellStyle drcr = "D".equals(drCr) ? sk.batchDr() : sk.batchCr();

        setC (row, 0,  SOURCE_CODE, txt);
        setC (row, 1,  batchNo,     txt);
        setC (row, 2,  BRANCH_CODE, txt);
        setCN(row, 3,  lineNo,      ctr);
        setC (row, 4,  UPLOAD_STAT, txt);
        setC (row, 5,  FIN_CYCLE,   txt);
        setC (row, 6,  period,      txt);
        setC (row, 7,  ccy,         txt);
        setCDt(row, 8, initDate,    dt);
        setCBD(row, 9, amount,      num);
        setCBD(row,10, amount,      num);                    // LCY_EQUIVALENT same (no conversion)
        setCBD(row,11, BigDecimal.ONE, num);                 // EXCH_RATE = 1 (no conversion)
        setC (row,12, account,      txt);
        setC (row,13, BRANCH_CODE,  txt);
        setC (row,14, TXN_CODE,     txt);
        setC (row,15, drCr,         drcr);
        setCDt(row,16, valueDate,   dt);
        setC (row,17, addlText != null ? addlText : "", txt);
        setC (row,18, instrNo  != null ? instrNo  : "", txt);

        return lineNo + 1;
    }

    // ═════════════════════════════════════════════════════════════════════════
    // SUMMARY ROW WRITERS
    // ═════════════════════════════════════════════════════════════════════════

    private int writeTitle(XSSFSheet sh, StyleKit sk, int r, String date, BigDecimal rate) {
        XSSFRow t1 = sh.createRow(r++); t1.setHeightInPoints(30f);
        XSSFCell c1 = t1.createCell(0); c1.setCellValue("FAMILY BANK LIMITED");
        c1.setCellStyle(sk.bankName()); sh.addMergedRegion(new CellRangeAddress(r-1, r-1, 0, 5));

        XSSFRow t2 = sh.createRow(r++); t2.setHeightInPoints(22f);
        XSSFCell c2 = t2.createCell(0); c2.setCellValue("VISA SETTLEMENT RECONCILIATION REPORT");
        c2.setCellStyle(sk.reportTitle()); sh.addMergedRegion(new CellRangeAddress(r-1, r-1, 0, 5));

        XSSFRow t3 = sh.createRow(r++); t3.setHeightInPoints(16f);
        setC(t3, 0, "Settlement Date:", sk.metaLbl()); setC(t3, 1, date, sk.metaVal());
        setC(t3, 2, "FX Rate (USD/KES):", sk.metaLbl());
        XSSFCell rc = t3.createCell(3);
        if (rate != null) { rc.setCellValue(rate.doubleValue()); rc.setCellStyle(sk.metaNum()); }
        else { rc.setCellValue("N/A"); rc.setCellStyle(sk.metaVal()); }
        setC(t3, 4, "Generated:", sk.metaLbl());
        setC(t3, 5, LocalDate.now().format(DateTimeFormatter.ofPattern("dd-MMM-yyyy")), sk.metaVal());
        return r;
    }

    private int secHdr(XSSFSheet sh, StyleKit sk, int r, String title, String color) {
        XSSFRow row = sh.createRow(r); row.setHeightInPoints(20f);
        XSSFCell c = row.createCell(0); c.setCellValue(title);
        c.setCellStyle(sk.secHdr(color));
        sh.addMergedRegion(new CellRangeAddress(r, r, 0, 5));
        return r + 1;
    }

    private int colHdr(XSSFSheet sh, StyleKit sk, int r, String[] labels) {
        XSSFRow row = sh.createRow(r); row.setHeightInPoints(16f);
        for (int i = 0; i < labels.length; i++) {
            XSSFCell c = row.createCell(i); c.setCellValue(labels[i]);
            c.setCellStyle(sk.colHdr());
        }
        return r + 1;
    }

    private int vssRow(XSSFSheet sh, StyleKit sk, int r,
                       String label, List<Settlements> list, String refNo,
                       String ccy, boolean bold) {
        BigDecimal amt = vssAmt(list, refNo);
        String     dir = vssDir(list, refNo);
        XSSFRow    row = sh.createRow(r); row.setHeightInPoints(14f);
        String bg = bold ? C_TOTAL : (r % 2 == 0 ? C_ZEBRA : C_WHITE);

        row.createCell(0).setCellStyle(sk.plain(bg));

        XSSFCell lbl = row.createCell(1);
        lbl.setCellValue(label);
        lbl.setCellStyle(bold ? sk.boldCell(bg) : sk.normalCell(bg));

        boolean hasAmt = amt.compareTo(BigDecimal.ZERO) != 0;
        for (int col = 2; col <= 3; col++) {
            boolean mine = (col == 2 && "KES".equals(ccy)) || (col == 3 && "USD".equals(ccy));
            XSSFCell c = row.createCell(col);
            if (mine && hasAmt) {
                c.setCellValue(amt.doubleValue());
                c.setCellStyle(bold ? sk.numBold(bg) : sk.num(bg));
            } else {
                c.setCellValue("-");
                c.setCellStyle(sk.dimCell(bg));
            }
        }

        XSSFCell dc = row.createCell(4); dc.setCellValue(dir);
        dc.setCellStyle("DR".equals(dir) ? sk.dirDr(bg) : sk.dirCr(bg));

        XSSFCell cc = row.createCell(5); cc.setCellValue(ccy);
        cc.setCellStyle(sk.dimCell(bg));

        return r + 1;
    }

    private int dataRow(XSSFSheet sh, StyleKit sk, int r,
                        String label, BigDecimal kesAmt, BigDecimal usdAmt,
                        String count, String remark, boolean bold, int indent) {
        XSSFRow row = sh.createRow(r); row.setHeightInPoints(14f);
        String bg = bold ? C_TOTAL : (r % 2 == 0 ? C_ZEBRA : C_WHITE);

        row.createCell(0).setCellStyle(sk.plain(bg));

        XSSFCell lbl = row.createCell(1);
        lbl.setCellValue("  ".repeat(indent) + label);
        lbl.setCellStyle(indent > 0 ? sk.dimCell(bg) : bold ? sk.boldCell(bg) : sk.normalCell(bg));

        for (int col = 2; col <= 3; col++) {
            BigDecimal v = (col == 2) ? kesAmt : usdAmt;
            XSSFCell c = row.createCell(col);
            if (v != null) { c.setCellValue(v.doubleValue()); c.setCellStyle(bold ? sk.numBold(bg) : sk.num(bg)); }
            else           { c.setCellValue("-");              c.setCellStyle(sk.dimCell(bg)); }
        }

        row.createCell(4).setCellValue(count);    row.getCell(4).setCellStyle(sk.dimCell(bg));
        row.createCell(5).setCellValue(remark);   row.getCell(5).setCellStyle(sk.dimCell(bg));
        return r + 1;
    }

    private int reconRow(XSSFSheet sh, StyleKit sk, int r,
                         String label, BigDecimal actual, BigDecimal expected, String note) {
        BigDecimal variance = actual.subtract(expected).abs();
        boolean    ok       = variance.compareTo(BigDecimal.ONE) <= 0;
        String     bg       = ok ? C_OK : C_WARN;
        XSSFRow    row      = sh.createRow(r); row.setHeightInPoints(16f);

        XSSFCell mk = row.createCell(0); mk.setCellValue("▶"); mk.setCellStyle(sk.reconMarker());
        XSSFCell lb = row.createCell(1); lb.setCellValue(label); lb.setCellStyle(sk.boldCell(bg));

        XSSFCell ac = row.createCell(2); ac.setCellValue(actual.doubleValue());   ac.setCellStyle(sk.num(bg));
        XSSFCell ex = row.createCell(3); ex.setCellValue(expected.doubleValue()); ex.setCellStyle(sk.num(bg));

        XSSFCell vc = row.createCell(4); vc.setCellValue(variance.doubleValue());
        vc.setCellStyle(ok ? sk.varOk() : sk.varBad());

        XSSFCell st = row.createCell(5);
        st.setCellValue(ok ? "✓ OK — " + note : "⚠ VARIANCE — " + note);
        st.setCellStyle(ok ? sk.statusOk() : sk.statusWarn());
        return r + 1;
    }

    // ═════════════════════════════════════════════════════════════════════════
    // NARRATIVE BUILDERS
    // ═════════════════════════════════════════════════════════════════════════

    private static final Pattern ATM_AMT_RE = Pattern.compile("AMT\\s+([\\d.]+)");
    private static final Pattern EPIN_RE    = Pattern.compile(
            "0500\\s+(\\d+)\\s+\\S+\\s+AMT:([\\d.]+)\\s+TID:(.+)");

    private String atmNarrative(Settlements s, String date, String prefix) {
        String card = nvl(s.getCardNumber());
        String ref  = nvl(s.getReferenceNumber());
        String time = nvl(s.getSettlementTimeStamp());
        String tid  = nvl(s.getTerminalNumber());
        Matcher m   = ATM_AMT_RE.matcher(nvl(s.getTransParticular()));
        String wamt = m.find() ? m.group(1) : "0";
        return trunc(prefix + " " + ddMon(date) + " " + time
                + " " + card + " RRN " + ref + " AMNT " + wamt
                + " TID " + tid + " Visa REF " + ref, 105);
    }

    private String epinNarrative(Settlements s, String date) {
        String tp  = nvl(s.getTransParticular()).trim();
        String ref = nvl(s.getReferenceNumber());
        String ccy = isoFromNumeric(s.getCurrency());
        String tx  = nvl(s.getTransactionType());
        Matcher m  = EPIN_RE.matcher(tp);
        if (m.find())
            return trunc("Intl " + tx + " " + date + " Card " + m.group(1)
                    + " REF " + ref + " AMT " + m.group(2) + " " + ccy
                    + " TID " + m.group(3).trim(), 105);
        return trunc("Intl " + tx + " " + date + " REF " + ref, 105);
    }

    private String fblkNarrative(Settlements s, String date) {
        String tp = nvl(s.getTransParticular());
        String[] p = tp.split("\\|");
        if (p.length >= 2) {
            BigDecimal a = s.getSettlementAmount();
            return trunc("Visa POS " + date + " " + p[0].trim()
                    + " " + p[1].trim() + " Amount " + (a != null ? a.longValue() : ""), 105);
        }
        return trunc("Visa POS " + date + " " + tp, 105);
    }

    // ═════════════════════════════════════════════════════════════════════════
    // HELPERS
    // ═════════════════════════════════════════════════════════════════════════

    private BigDecimal vssAmt(List<Settlements> list, String refNo) {
        return list.stream()
                .filter(s -> refNo.equalsIgnoreCase(s.getReferenceNumber()))
                .map(s -> s.getSettlementAmount() != null ? s.getSettlementAmount() : BigDecimal.ZERO)
                .findFirst().orElse(BigDecimal.ZERO);
    }

    private String vssDir(List<Settlements> list, String refNo) {
        return list.stream()
                .filter(s -> refNo.equalsIgnoreCase(s.getReferenceNumber()))
                .map(Settlements::getPartTranType)
                .findFirst().orElse("DR");
    }

    private BigDecimal sumAll(List<Settlements> list) {
        return list.stream()
                .map(s -> s.getSettlementAmount() != null ? s.getSettlementAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Sums the {@code amount} field (used for ATM calculations). Only includes records where settlementAmount != 0. */
    private BigDecimal sumAmt(List<Settlements> list) {
        return list.stream()
                .filter(s -> s.getSettlementAmount() != null
                        && s.getSettlementAmount().compareTo(BigDecimal.ZERO) != 0)
                .map(s -> s.getAmount() != null ? s.getAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<Settlements> filterTx(List<Settlements> list, String txType) {
        return list.stream().filter(s -> txType.equalsIgnoreCase(s.getTransactionType()))
                .collect(Collectors.toList());
    }

    private String feeType(Settlements s) {
        if (s.getTransParticular() == null) return "OTHER";
        int i = s.getTransParticular().indexOf("FEE:");
        return i >= 0 ? s.getTransParticular().substring(i + 4).trim() : "OTHER";
    }

    private BigDecimal abs(BigDecimal v) { return v != null ? v.abs() : BigDecimal.ZERO; }
    private String nvl(String s)         { return s != null ? s : ""; }
    private String trunc(String s, int n){ return s != null && s.length() > n ? s.substring(0, n) : s; }

    private String ddMon(String date) {
        if (date == null || date.length() < 10) return "";
        try {
            return new SimpleDateFormat("ddMMM", Locale.ENGLISH)
                    .format(new SimpleDateFormat("yyyy-MM-dd").parse(date)).toUpperCase();
        } catch (Exception e) { return date.substring(8, 10); }
    }

    private String isoFromNumeric(String n) {
        if (n == null) return "KES";
        return switch (n.trim()) {
            case "404" -> "KES"; case "840" -> "USD"; case "978" -> "EUR";
            case "826" -> "GBP"; case "784" -> "AED"; case "036" -> "AUD";
            case "124" -> "CAD"; case "634" -> "QAR"; case "710" -> "ZAR";
            case "764" -> "THB"; case "682" -> "SAR"; case "458" -> "MYR";
            case "756" -> "CHF"; case "356" -> "INR"; case "156" -> "CNY";
            case "512" -> "OMR"; case "414" -> "KWD"; case "834" -> "TZS";
            case "048" -> "BHD"; case "949" -> "TRY"; case "973" -> "AOA";
            case "936" -> "GHS"; default    -> n;
        };
    }

    // Cell helpers
    private void setC  (XSSFRow r, int c, String v, XSSFCellStyle s) { XSSFCell x=r.createCell(c); x.setCellValue(v!=null?v:""); x.setCellStyle(s); }
    private void setCN (XSSFRow r, int c, double v, XSSFCellStyle s) { XSSFCell x=r.createCell(c); x.setCellValue(v); x.setCellStyle(s); }
    private void setCBD(XSSFRow r, int c, BigDecimal v, XSSFCellStyle s) { XSSFCell x=r.createCell(c); x.setCellValue(v!=null?v.doubleValue():0); x.setCellStyle(s); }
    private void setCDt(XSSFRow r, int c, java.util.Date v, XSSFCellStyle s) { XSSFCell x=r.createCell(c); if(v!=null) x.setCellValue(v); x.setCellStyle(s); }

    // ═════════════════════════════════════════════════════════════════════════
    // STYLE KIT
    // ═════════════════════════════════════════════════════════════════════════

    private static final class StyleKit {
        private final XSSFWorkbook wb;
        private final XSSFDataFormat fmt;
        private final Map<String, XSSFCellStyle> cache = new HashMap<>();

        // Summary fonts (Arial)
        private final XSSFFont fTitle, fH11, fBold, fNorm, fDim, fFoot;
        // Posting fonts (Times New Roman 12)
        private final XSSFFont fBatch, fBatchBold, fDR, fCR;

        private static final String AMT = "#,##0.00;(#,##0.00);\"-\"";
        private static final String DTF = "DD-MMM-YYYY";

        StyleKit(XSSFWorkbook wb) {
            this.wb  = wb;
            this.fmt = wb.createDataFormat();
            fTitle    = f("Arial", 16, true,  "FFFFFF");
            fH11      = f("Arial", 11, true,  "FFFFFF");
            fBold     = f("Arial", 10, true,  "000000");
            fNorm     = f("Arial", 10, false, "000000");
            fDim      = f("Arial",  9, false, "888888");
            fFoot     = fi("Arial", 8, false, "888888");
            fBatch    = f("Times New Roman", 12, false, "000000");
            fBatchBold= f("Times New Roman", 12, true,  "000000");
            fDR       = f("Times New Roman", 12, true,  "CC0000");
            fCR       = f("Times New Roman", 12, true,  "006600");
        }

        private XSSFFont f(String name, int sz, boolean bold, String hex) {
            XSSFFont fn = wb.createFont(); fn.setFontName(name); fn.setFontHeightInPoints((short)sz);
            fn.setBold(bold); fn.setColor(new XSSFColor(hx(hex), null)); return fn;
        }
        private XSSFFont fi(String name, int sz, boolean bold, String hex) {
            XSSFFont fn = f(name, sz, bold, hex); fn.setItalic(true); return fn;
        }
        private XSSFCellStyle mk(String key, java.util.function.Consumer<XSSFCellStyle> c) {
            return cache.computeIfAbsent(key, k -> { XSSFCellStyle s=wb.createCellStyle(); c.accept(s); return s; });
        }
        private void bg(XSSFCellStyle s, String hex) {
            s.setFillForegroundColor(new XSSFColor(hx(hex), null));
            s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        private void bdr(XSSFCellStyle s, String hex) {
            XSSFColor c = new XSSFColor(hx(hex), null);
            s.setBorderTop(BorderStyle.THIN);    s.setTopBorderColor(c.getIndex());
            s.setBorderBottom(BorderStyle.THIN); s.setBottomBorderColor(c.getIndex());
            s.setBorderLeft(BorderStyle.THIN);   s.setLeftBorderColor(c.getIndex());
            s.setBorderRight(BorderStyle.THIN);  s.setRightBorderColor(c.getIndex());
        }
        private static byte[] hx(String h) {
            return new byte[]{(byte)Integer.parseInt(h,0,2,16),(byte)Integer.parseInt(h,2,4,16),(byte)Integer.parseInt(h,4,6,16)};
        }

        // ── Summary styles ────────────────────────────────────────────────────
        XSSFCellStyle bankName()   { return mk("bkN", s -> { s.setFont(fTitle); bg(s,C_NAV); s.setAlignment(HorizontalAlignment.CENTER); s.setVerticalAlignment(VerticalAlignment.CENTER); }); }
        XSSFCellStyle reportTitle(){ return mk("rpT", s -> { s.setFont(fH11);   bg(s,C_MID); s.setAlignment(HorizontalAlignment.CENTER); s.setVerticalAlignment(VerticalAlignment.CENTER); }); }
        XSSFCellStyle metaLbl()    { return mk("mLb", s -> { s.setFont(fBold);  s.setAlignment(HorizontalAlignment.LEFT); }); }
        XSSFCellStyle metaVal()    { return mk("mVl", s -> { s.setFont(fNorm);  s.setAlignment(HorizontalAlignment.LEFT); }); }
        XSSFCellStyle metaNum()    { return mk("mNm", s -> { s.setFont(fNorm);  s.setDataFormat(fmt.getFormat("#,##0.00")); s.setAlignment(HorizontalAlignment.RIGHT); }); }
        XSSFCellStyle footnote()   { return mk("fnt", s -> { s.setFont(fFoot);  s.setAlignment(HorizontalAlignment.LEFT); }); }
        XSSFCellStyle reconMarker(){ return mk("rcM", s -> { s.setFont(f("Arial",10,true,"305496")); s.setAlignment(HorizontalAlignment.CENTER); }); }

        XSSFCellStyle secHdr(String bg) { return mk("sh"+bg, s -> { s.setFont(fH11); bg(s,bg); bdr(s,"AAAAAA"); s.setAlignment(HorizontalAlignment.LEFT); s.setVerticalAlignment(VerticalAlignment.CENTER); }); }
        XSSFCellStyle colHdr()          { return mk("cH",    s -> { s.setFont(fBold); bg(s,C_LIGHT); bdr(s,"AAAAAA"); s.setAlignment(HorizontalAlignment.CENTER); s.setVerticalAlignment(VerticalAlignment.CENTER); }); }
        XSSFCellStyle plain(String b)   { return mk("pl"+b,  s -> { bg(s,b); bdr(s,"DDDDDD"); }); }
        XSSFCellStyle boldCell(String b){ return mk("bc"+b,  s -> { s.setFont(fBold); bg(s,b); bdr(s,"DDDDDD"); s.setAlignment(HorizontalAlignment.LEFT); }); }
        XSSFCellStyle normalCell(String b){return mk("nc"+b, s -> { s.setFont(fNorm); bg(s,b); bdr(s,"DDDDDD"); s.setAlignment(HorizontalAlignment.LEFT); }); }
        XSSFCellStyle dimCell(String b) { return mk("dc"+b,  s -> { s.setFont(fDim);  bg(s,b); bdr(s,"EEEEEE"); s.setAlignment(HorizontalAlignment.CENTER); }); }
        XSSFCellStyle num(String b)     { return mk("nm"+b,  s -> { s.setFont(fNorm); bg(s,b); bdr(s,"DDDDDD"); s.setDataFormat(fmt.getFormat(AMT)); s.setAlignment(HorizontalAlignment.RIGHT); }); }
        XSSFCellStyle numBold(String b) { return mk("nb"+b,  s -> { s.setFont(fBold); bg(s,b); bdr(s,"DDDDDD"); s.setDataFormat(fmt.getFormat(AMT)); s.setAlignment(HorizontalAlignment.RIGHT); }); }
        XSSFCellStyle dirDr(String b)   { return mk("dd"+b,  s -> { s.setFont(f("Arial",10,true,"CC0000")); bg(s,b); bdr(s,"DDDDDD"); s.setAlignment(HorizontalAlignment.CENTER); }); }
        XSSFCellStyle dirCr(String b)   { return mk("dc2"+b, s -> { s.setFont(f("Arial",10,true,"006600")); bg(s,b); bdr(s,"DDDDDD"); s.setAlignment(HorizontalAlignment.CENTER); }); }
        XSSFCellStyle varOk()  { return mk("vOk", s -> { s.setFont(f("Arial",10,true,"006600")); bg(s,C_OK);   bdr(s,"AAAAAA"); s.setDataFormat(fmt.getFormat(AMT)); s.setAlignment(HorizontalAlignment.RIGHT); }); }
        XSSFCellStyle varBad() { return mk("vBd", s -> { s.setFont(f("Arial",10,true,"CC0000")); bg(s,C_WARN); bdr(s,"AAAAAA"); s.setDataFormat(fmt.getFormat(AMT)); s.setAlignment(HorizontalAlignment.RIGHT); }); }
        XSSFCellStyle statusOk()  { return mk("sOk", s -> { s.setFont(f("Arial",10,true,"006600")); bg(s,C_OK);   bdr(s,"AAAAAA"); s.setAlignment(HorizontalAlignment.LEFT); }); }
        XSSFCellStyle statusWarn(){ return mk("sWn", s -> { s.setFont(f("Arial",10,true,"CC0000")); bg(s,C_WARN); bdr(s,"AAAAAA"); s.setAlignment(HorizontalAlignment.LEFT); }); }

        // ── Posting sheet styles (Times New Roman 12) ─────────────────────────
        XSSFCellStyle batchMarker()  { return mk("bMk", s -> { s.setFont(fBatchBold); bg(s,C_NAV); bdr(s,"CCCCCC"); }); }
        XSSFCellStyle batchHeader()  { return mk("bHd", s -> { s.setFont(f("Times New Roman",12,true,"FFFFFF")); bg(s,C_MID); bdr(s,"CCCCCC"); s.setAlignment(HorizontalAlignment.CENTER); s.setVerticalAlignment(VerticalAlignment.CENTER); }); }
        XSSFCellStyle batchTxt()     { return mk("bTx", s -> { s.setFont(fBatch);     bdr(s,"CCCCCC"); s.setAlignment(HorizontalAlignment.LEFT); }); }
        XSSFCellStyle batchNum()     { return mk("bNm", s -> { s.setFont(fBatch);     bdr(s,"CCCCCC"); s.setDataFormat(fmt.getFormat("#,##0.00")); s.setAlignment(HorizontalAlignment.RIGHT); }); }
        XSSFCellStyle batchDt()      { return mk("bDt", s -> { s.setFont(fBatch);     bdr(s,"CCCCCC"); s.setDataFormat(fmt.getFormat(DTF)); s.setAlignment(HorizontalAlignment.CENTER); }); }
        XSSFCellStyle batchCenter()  { return mk("bCt", s -> { s.setFont(fBatch);     bdr(s,"CCCCCC"); s.setAlignment(HorizontalAlignment.CENTER); }); }
        XSSFCellStyle batchDr()      { return mk("bDR", s -> { s.setFont(fDR); bg(s,"FFDCE1"); bdr(s,"CCCCCC"); s.setAlignment(HorizontalAlignment.CENTER); }); }
        XSSFCellStyle batchCr()      { return mk("bCR", s -> { s.setFont(fCR); bg(s,"DAFBE1"); bdr(s,"CCCCCC"); s.setAlignment(HorizontalAlignment.CENTER); }); }

        private static final String C_NAV="1F3864",C_MID="2E75B6",C_LIGHT="BDD7EE",
                C_TOTAL="FFF2CC",C_OK="E2EFDA",C_WARN="FCE4D6",C_ZEBRA="F2F7FB",
                C_WHITE="FFFFFF",C_RECON="305496";
    }
}