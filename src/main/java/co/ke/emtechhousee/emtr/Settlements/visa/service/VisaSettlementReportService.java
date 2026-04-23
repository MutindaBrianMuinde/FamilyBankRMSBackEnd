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
import java.math.RoundingMode;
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
 *   Executive-level reconciliation for management review.
 *
 * Sheet 2 — "Posting Batch (IBOS)"
 *   FBLIVE.DETB_UPLOAD_DETAIL format, ready for IBOS/Finacle upload.
 *   Font: Times New Roman 12pt.  DR rows: red.  CR rows: green.
 *
 * ─────────────────────────────────────────────────────────────────────────────
 * BUG FIXES APPLIED (vs. previous version)
 * ─────────────────────────────────────────────────────────────────────────────
 *   Bug 1. ATM postings now emit 2–3 legs per transaction (matching Visa
 *          clearing pattern) instead of 1:
 *            ATM NO AF / ATM TRAVEL      → 3 legs  (Comm + principal + Surcharge 400)
 *            ATM NATL                    → 2 legs  (principal + Comm 35)
 *            ATM DECLINE / BAL INQ INTL  → 1 leg   (Service Fee Intl 38.70)
 *            BAL INQ NATL / ISS DCL NATL → 1 leg   (Service Fee Fbl 5)
 *          Interchange commission for "CAW Intl Comm" is estimated from
 *          Settlements.commission × fxRate since the clearing file's exact
 *          per-transaction KES amount isn't propagated through our parser.
 *
 *   Bug 2. EPIN MERCHANDISE CREDIT rows now post to the cardholder account
 *          (s.accountNumber) as a CR, not to L50210055. Falls back to
 *          suspense account "000000000239" when accountNumber is null.
 *
 *   Bug 3. VCB net settlements now post to L50210026 (NOT 046000039723/724,
 *          which were fabricated). Constants GL_VCB_KES / GL_VCB_USD removed.
 *
 *   Bug 4. VSS EVNG / MNG / VCB net-settlement consolidation extended:
 *            - all three NET SETTLEMENT lines (FAMILY BANK LIM,
 *              INTERNATIONAL B, SUMM BIN 411556) now flow into L50210026
 *            - VSS MNG FUNDS TRANSFER also routes to L50210026 (not
 *              L50210053 as before)
 *            - VCB KES + VCB USD net settlements flow into L50210026
 *          Standard narratives: "Visa local settlements dd <date>",
 *          "VCB KES/USD Visa Settlements dd <date>", etc.
 *
 *   Bug 5. Issuer reimbursement fees (I03006033) now emit as ONE consolidated
 *          KES row summing VSS EVNG + VSS MNG + VCB reimb fees (with EVNG USD
 *          reimb converted at fxRate). Matches target format
 *          "Credit card issuer reimbursement fees dd <date>".
 *
 * Currency policy (for non-ATM postings):
 *   No cross-currency conversion except where noted (USD issuer reimb → KES
 *   when consolidating to I03006033).  KES stays KES, USD stays USD.
 *   EPIN rows post in native currency.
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
    private static final String GL_NET_SETTLE   = "L50210026";   // unified for EVNG/MNG/VCB
    private static final String GL_VISA_CHARGES = "E11012008";
    private static final String GL_EPIN         = "L50210055";
    private static final String GL_FBLK         = "A20020040";
    private static final String GL_CREDIT_SUSPENSE = "000000000239"; // fallback for unmapped MERCH CREDIT

    // ── ATM fee-type classification ───────────────────────────────────────────
    /** 3-leg pattern: Comm + principal (AMNT-400) + Surcharge 400. */
    private static final Set<String> ATM_CAW_INTL_TYPES = Set.of("ATM NO AF", "ATM TRAVEL");
    /** 2-leg pattern: principal + flat 35 commission. */
    private static final Set<String> ATM_CAW_NATL_TYPES = Set.of("ATM NATL");
    /** 1-leg pattern: Service Fee Intl 38.70. */
    private static final Set<String> ATM_SVCFEE_INTL_TYPES = Set.of(
            "ATM DECLINE", "ATM BALANCE INQ", "CEMEA BAL INQ", "CEMEA ISS DCLNE");
    /** 1-leg pattern: Service Fee Fbl 5. */
    private static final Set<String> ATM_SVCFEE_FBL_TYPES = Set.of(
            "BAL INQ NATL", "ISS DCLINE NATL");

    // Flat ATM fee constants (KES)
    private static final BigDecimal FEE_SVC_INTL  = new BigDecimal("38.70");
    private static final BigDecimal FEE_SVC_FBL   = new BigDecimal("5");
    private static final BigDecimal FEE_SURCHARGE = new BigDecimal("400");
    private static final BigDecimal FEE_COMM_NATL = new BigDecimal("35");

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

    public byte[] generateReport(Long moduleTypeId,
                                 String settlementDate,
                                 BigDecimal fxRateUsdKes,
                                 String batchNumber) throws Exception {

        visaSettlementService.resolveAndValidate(moduleTypeId);
        Date   date  = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
        String batch = (batchNumber != null && !batchNumber.isBlank()) ? batchNumber : BATCH_NO;
        BigDecimal fx = (fxRateUsdKes != null && fxRateUsdKes.compareTo(BigDecimal.ZERO) > 0)
                ? fxRateUsdKes : BigDecimal.ONE;

        log.info("[VisaSettlementReportService] module={} date={} fx={}", moduleTypeId, settlementDate, fx);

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
            buildSummarySheet(wb, sk, settlementDate, fx,
                    atmList, epinList, fblkList, evngList, mngList, vcbList);
            buildPostingSheet(wb, sk, settlementDate, batch, fx,
                    atmList, epinList, fblkList, evngList, mngList, vcbList);

            wb.write(out);
            return out.toByteArray();
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // SHEET 1 — Settlement Summary   (unchanged from original)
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
        r++;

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

        long atmCount   = atm.stream()
                .filter(s -> s.getSettlementAmount() != null && s.getSettlementAmount().compareTo(BigDecimal.ZERO) != 0)
                .count();
        long cawIntl    = atm.stream().filter(s -> ATM_CAW_INTL_TYPES.contains(feeType(s))).count();
        long cawNatl    = atm.stream().filter(s -> ATM_CAW_NATL_TYPES.contains(feeType(s))).count();
        long svcIntl    = atm.stream().filter(s -> ATM_SVCFEE_INTL_TYPES.contains(feeType(s))).count();
        long svcFbl     = atm.stream().filter(s -> ATM_SVCFEE_FBL_TYPES.contains(feeType(s))).count();

        r = dataRow(sh, sk, r, "CAW Intl (ATM NO AF / ATM TRAVEL) — 3 legs each",  null, null, cawIntl + " txns", "I03006019 + L50210053 CR", false, 0);
        r = dataRow(sh, sk, r, "CAW Natl (ATM NATL) — 2 legs each",                null, null, cawNatl + " txns", "L50210053 CR",             false, 0);
        r = dataRow(sh, sk, r, "Service Fee Intl (decline/bal inq intl) — 1 leg", null, null, svcIntl + " txns", "I03006019 CR 38.70",       false, 0);
        r = dataRow(sh, sk, r, "Service Fee Fbl (bal inq natl / dcl natl) — 1 leg", null, null, svcFbl + " txns", "I03006019 CR 5",           false, 0);
        r = dataRow(sh, sk, r, "TOTAL ATM postings produced",
                null, null, (3*cawIntl + 2*cawNatl + svcIntl + svcFbl) + " rows", "", true, 0);

        Map<String, BigDecimal> feeMap = new LinkedHashMap<>();
        for (Settlements s : atm) {
            if (s.getSettlementAmount() == null || s.getSettlementAmount().compareTo(BigDecimal.ZERO) == 0) continue;
            feeMap.merge(feeType(s), s.getAmount() != null ? s.getAmount() : BigDecimal.ZERO, BigDecimal::add);
        }
        feeMap.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .collect(Collectors.toList());
        for (Map.Entry<String, BigDecimal> e : feeMap.entrySet())
            r = dataRow(sh, sk, r, e.getKey(), e.getValue(), null, "", "", false, 2);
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

        r = dataRow(sh, sk, r, "International ATM Cash Withdrawals",  epinAtmAmt,  null, epinAtm.size()  + " txns", "→ L50210055 DR",    false, 0);
        r = dataRow(sh, sk, r, "International Purchase Transactions",  epinPurAmt,  null, epinPur.size()  + " txns", "→ L50210055 DR",    false, 0);
        r = dataRow(sh, sk, r, "Merchandise Credits",                  epinCredAmt, null, epinCred.size() + " txns", "→ cardholder CR",   false, 0);
        r = dataRow(sh, sk, r, "Total EPIN Settlements",               epinTotal,   null, epin.size()     + " total","",                 true,  0);
        r++;

        // ── 5. FBLK ──────────────────────────────────────────────────────────
        r = secHdr(sh, sk, r, "5. FBLK — Domestic Cardholder Purchases (KES)", C_MID);
        r = colHdr(sh, sk, r, new String[]{"","Description","KES Amount","","Count","GL Account"});
        BigDecimal fblkTotal = sumAll(fblk);
        r = dataRow(sh, sk, r, "Domestic Purchase Settlements", fblkTotal, null, fblk.size() + " txns", GL_FBLK + " DR", true, 0);
        r++;

        // ── 6. VCB ───────────────────────────────────────────────────────────
        r = secHdr(sh, sk, r, "6. VCB — Victoria Commercial Bank Settlement (KES + USD)", C_NAV);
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
    // SHEET 2 — Posting Batch   (rewritten for bugs 1–5)
    // ═════════════════════════════════════════════════════════════════════════

    private void buildPostingSheet(XSSFWorkbook wb, StyleKit sk,
                                   String settlementDate, String batchNo, BigDecimal fx,
                                   List<Settlements> atm,  List<Settlements> epin,
                                   List<Settlements> fblk, List<Settlements> evng,
                                   List<Settlements> mng,  List<Settlements> vcb)
            throws Exception {

        XSSFSheet sh = wb.createSheet("Posting Batch (IBOS)");
        int[] cw = {14,10,14,9,13,10,14,10,18,18,18,12,18,14,10,14,7,18,90,20};
        for (int i = 0; i < cw.length; i++) sh.setColumnWidth(i, cw[i] * 256);
        sh.setDefaultRowHeightInPoints(15f);
        sh.createFreezePane(0, 2);

        java.util.Date sDate = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
        String period = new SimpleDateFormat("MMM", Locale.ENGLISH).format(sDate).toUpperCase();
        String ddMon  = new SimpleDateFormat("ddMMM", Locale.ENGLISH).format(sDate).toUpperCase();
        String ddMMyyyy = new SimpleDateFormat("dd.MM.yyyy", Locale.ENGLISH).format(sDate);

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
                "SOURCE","DR_CR","VALUE_DATE","ADDL_TEXT","INSTRUMENT_NO"
        };
        XSSFRow hdr = sh.createRow(1);
        hdr.setHeightInPoints(16f);
        for (int i = 0; i < headers.length; i++) setC(hdr, i, headers[i], sk.batchHeader());
        sh.setAutoFilter(new CellRangeAddress(1, 1, 0, headers.length - 1));

        int[] rowRef = {2};   // mutable row counter
        int[] lnRef  = {1};   // mutable line counter

        // ─────────────────────────────────────────────────────────────────────
        // ATM POSTINGS — Bug 1 fix
        // ─────────────────────────────────────────────────────────────────────
        for (Settlements s : atm) {
            String fee = feeType(s);
            AtmCtx ctx = buildAtmCtx(s, ddMon);
            String drCr = "DR".equals(s.getPartTranType()) ? "D" : "C";

            if (ATM_CAW_INTL_TYPES.contains(fee)) {
                // Leg 1: CAW Intl Comm (interchange fee) — I03006019
                // Estimated as commission (USD) × fxRate.  Exact value lives in clearing file.
                BigDecimal commKes = s.getCommission() != null
                        ? s.getCommission().multiply(fx).setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO;
                if (commKes.compareTo(BigDecimal.ZERO) > 0) {
                    writeAtmLeg(sh, sk, rowRef, lnRef, batchNo, period, sDate,
                            commKes, GL_ATM_INTL, drCr,
                            "CAW Intl Comm CAW Intl Fbl ATM " + ctx.tail,
                            ctx.instrument);
                }
                // Leg 2: CAW Intl Fbl (principal = AMNT - 400) — L50210053
                BigDecimal principal = abs(s.getAmount()).subtract(FEE_SURCHARGE);
                if (principal.compareTo(BigDecimal.ZERO) > 0) {
                    writeAtmLeg(sh, sk, rowRef, lnRef, batchNo, period, sDate,
                            principal, GL_ATM_NATL, drCr,
                            "CAW Intl Fbl ATM " + ctx.tail,
                            ctx.instrument);
                }
                // Leg 3: CAW Int Surcharge 400 — I03006019
                writeAtmLeg(sh, sk, rowRef, lnRef, batchNo, period, sDate,
                        FEE_SURCHARGE, GL_ATM_INTL, drCr,
                        "CAW Int Surcharge CAW Intl Comm CAW Intl Fbl ATM " + ctx.tail,
                        ctx.instrument);

            } else if (ATM_CAW_NATL_TYPES.contains(fee)) {
                // Leg 1: CAW Fbl (principal = AMNT) — L50210053
                BigDecimal principal = abs(s.getAmount());
                if (principal.compareTo(BigDecimal.ZERO) > 0) {
                    writeAtmLeg(sh, sk, rowRef, lnRef, batchNo, period, sDate,
                            principal, GL_ATM_NATL, drCr,
                            "CAW Fbl ATM " + ctx.tail,
                            ctx.instrument);
                }
                // Leg 2: Comm CAW — flat 35 — L50210053
                writeAtmLeg(sh, sk, rowRef, lnRef, batchNo, period, sDate,
                        FEE_COMM_NATL, GL_ATM_NATL, drCr,
                        "Comm CAW CAW Fbl ATM " + ctx.tail,
                        ctx.instrument);

            } else if (ATM_SVCFEE_INTL_TYPES.contains(fee)) {
                // Single-leg: Service Fee Intl — flat 38.70 — I03006019
                writeAtmLeg(sh, sk, rowRef, lnRef, batchNo, period, sDate,
                        FEE_SVC_INTL, GL_ATM_INTL, drCr,
                        "Service Fee Intl Fbl ATM " + ctx.tail,
                        ctx.instrument);

            } else if (ATM_SVCFEE_FBL_TYPES.contains(fee)) {
                // Single-leg: Service Fee Fbl — flat 5 — I03006019
                writeAtmLeg(sh, sk, rowRef, lnRef, batchNo, period, sDate,
                        FEE_SVC_FBL, GL_ATM_INTL, drCr,
                        "Service Fee Fbl ATM " + ctx.tail,
                        ctx.instrument);

            } else {
                // Unknown fee type — fall back to single-row as before
                if (s.getSettlementAmount() != null && s.getSettlementAmount().compareTo(BigDecimal.ZERO) != 0) {
                    writeAtmLeg(sh, sk, rowRef, lnRef, batchNo, period, sDate,
                            abs(s.getSettlementAmount()), GL_ATM_INTL, drCr,
                            trunc(nvl(s.getTransParticular()), 105),
                            ctx.instrument);
                }
            }
        }

        // ─────────────────────────────────────────────────────────────────────
        // EPIN POSTINGS — Bug 2 fix (split MERCHANDISE CREDIT)
        // ─────────────────────────────────────────────────────────────────────
        for (Settlements s : epin) {
            boolean isCredit = "MERCHANDISE CREDIT".equalsIgnoreCase(s.getTransactionType());
            String ccy = isCredit ? "KES" : isoFromNumeric(s.getCurrency());
            String account;
            String drCr;
            String narrative;

            if (isCredit) {
                // Merchandise credit → post to cardholder account (CR)
                account  = (s.getAccountNumber() != null && !s.getAccountNumber().isBlank())
                        ? s.getAccountNumber() : GL_CREDIT_SUSPENSE;
                drCr     = "C";   // always CR to cardholder
                narrative = buildCreditVoucherNarrative(s, ddMMyyyy);
            } else {
                // Regular purchase / ATM cash → L50210055
                account  = GL_EPIN;
                drCr     = "DR".equals(s.getPartTranType()) ? "D" : "C";
                narrative = nvl(s.getTransParticular());
            }

            lnRef[0] = batchRow(sh, sk, rowRef[0]++, lnRef[0], batchNo, period, ccy, sDate,
                    abs(s.getSettlementAmount()), account, isCredit ? "IBOS" : "EPIN",
                    drCr, sDate, trunc(narrative, 105), s.getReferenceNumber());
        }

        // ─────────────────────────────────────────────────────────────────────
        // FBLK POSTINGS (unchanged)
        // ─────────────────────────────────────────────────────────────────────
        for (Settlements s : fblk) {
            lnRef[0] = batchRow(sh, sk, rowRef[0]++, lnRef[0], batchNo, period, "KES", sDate,
                    abs(s.getSettlementAmount()), GL_FBLK,
                    "IBOS",
                    "DR".equals(s.getPartTranType()) ? "D" : "C", sDate,
                    nvl(s.getTransParticular()),
                    s.getReferenceNumber());
        }

        // ─────────────────────────────────────────────────────────────────────
        // NET SETTLEMENT CONSOLIDATION — Bugs 3 & 4 fix
        // All net-settlement rows route to L50210026 (GL_NET_SETTLE).
        //
        // Direction rule: for VSS FUNDS TRANSFER AMOUNT rows, the source marks
        // the entry from Visa's perspective (DR = money leaving Visa toward the
        // bank). The bank-side posting is the inverse (bank receives ⇒ CR on
        // the asset-side nostro account). VCB settlement rows are already from
        // the bank's perspective and keep their direction.
        //
        // Aggregation rule (derived from target file):
        //   Row 1: VSS MNG FUNDS TRANSFER      (KES)   ← direction flipped
        //   Row 2: VSS EVNG FUNDS TRANSFER     (USD)   ← direction flipped
        //   Row 3: VCB KES 45474004 + 49506605 (KES)   ← summed into one row
        //   Row 4: VCB USD 45474004            (USD)
        // (The target's 5th row — "IBOS Visa Net Settlements" — is an
        //  externally computed figure not present in our source. Omitted.)
        // ─────────────────────────────────────────────────────────────────────

        // Row 1: VSS MNG local settlement (KES) — flip direction
        writeNetSettlementFlipped(sh, sk, rowRef, lnRef, batchNo, period, sDate, mng,
                "FUNDS TRANSFER AMOUNT", "KES", "VSS Morning",
                "Visa local settlements dd " + ddMMyyyy,
                "VSS-MNG-FT");

        // Row 2: VSS EVNG international settlement (USD) — flip direction
        writeNetSettlementFlipped(sh, sk, rowRef, lnRef, batchNo, period, sDate, evng,
                "FUNDS TRANSFER AMOUNT", "USD", "VSS EV",
                "Visa International USD VISA SETTLEMENTS dd " + ddMMyyyy,
                "VSS-EVNG-FT");

        // VSS EVNG — Visa Charges (USD) → E11012008
        writeNetSettlement(sh, sk, rowRef, lnRef, batchNo, period, sDate, evng,
                "TOTAL VISA CHARGES", GL_VISA_CHARGES, "USD", "VSS EV",
                "Visa Charges dd " + ddMMyyyy,
                "VSS-EVNG-VCHRG");

        // Row 3: VCB KES net settlement (45474004 + 49506605 summed)
        BigDecimal vcbKes = vssAmt(vcb, "NET SETTLEMENT AMOUNT SUMM 45474004")
                .add(vssAmt(vcb, "NET SETTLEMENT AMOUNT SUMM 49506605"));
        if (vcbKes.compareTo(BigDecimal.ZERO) > 0) {
            String drCr = "DR".equals(vssDir(vcb, "NET SETTLEMENT AMOUNT SUMM 45474004")) ? "D" : "C";
            lnRef[0] = batchRow(sh, sk, rowRef[0]++, lnRef[0], batchNo, period, "KES", sDate,
                    vcbKes, GL_NET_SETTLE, "VCB", drCr, sDate,
                    trunc("VCB KES Visa Settlements dd " + ddMMyyyy, 105),
                    "VCB-KES-" + ddMMyyyy);
        }

        // Row 4: VCB USD net settlement
        writeNetSettlement(sh, sk, rowRef, lnRef, batchNo, period, sDate, vcb,
                "NET SETTLEMENT AMOUNT SUMM 45474004 USD", "USD", "VCB",
                "VCB USD Visa Settlements dd " + ddMMyyyy,
                "VCB-USD-" + ddMMyyyy);

        // ─────────────────────────────────────────────────────────────────────
        // CONSOLIDATED ISSUER REIMB FEES — Bug 5 fix
        // Sum VSS EVNG (USD→KES at fx) + VSS MNG (KES) + VCB (KES+USD→KES) into ONE KES row
        // ─────────────────────────────────────────────────────────────────────
        BigDecimal issuerReimbKes = BigDecimal.ZERO;
        // VSS EVNG reimb — USD, convert to KES
        BigDecimal evngUsd = vssAmt(evng, "REIMBURSEMENT FEES TOTAL ISSUER");
        if (evngUsd.compareTo(BigDecimal.ZERO) > 0) {
            issuerReimbKes = issuerReimbKes.add(evngUsd.multiply(fx).setScale(2, RoundingMode.HALF_UP));
        }
        // VSS MNG reimb — KES
        issuerReimbKes = issuerReimbKes.add(vssAmt(mng, "REIMBURSEMENT FEES TOTAL ISSUER"));
        // VCB KES reimb
        issuerReimbKes = issuerReimbKes.add(vssAmt(vcb, "REIMBURSEMENT FEES TOTAL ISSUER KES"));
        // VCB USD reimb — convert to KES
        BigDecimal vcbUsd = vssAmt(vcb, "REIMBURSEMENT FEES TOTAL ISSUER USD");
        if (vcbUsd.compareTo(BigDecimal.ZERO) > 0) {
            issuerReimbKes = issuerReimbKes.add(vcbUsd.multiply(fx).setScale(2, RoundingMode.HALF_UP));
        }
        if (issuerReimbKes.compareTo(BigDecimal.ZERO) > 0) {
            lnRef[0] = batchRow(sh, sk, rowRef[0]++, lnRef[0], batchNo, period, "KES", sDate,
                    issuerReimbKes, GL_ISSUER_REIMB,
                    "IBOS", "C", sDate,
                    "Credit card issuer reimbursement fees dd " + ddMMyyyy,
                    "REIMB-" + ddMMyyyy);
        }

        // End marker
        setC(sh.createRow(rowRef[0]), 0, "~~END~~", sk.batchMarker());

        log.info("[VisaSettlementReportService] Posting batch produced {} data rows", rowRef[0] - 2);
    }

    /** Write one net-settlement consolidated row routing to GL_NET_SETTLE (L50210026). */
    private void writeNetSettlement(XSSFSheet sh, StyleKit sk, int[] rowRef, int[] lnRef,
                                    String batchNo, String period, java.util.Date sDate,
                                    List<Settlements> list, String refNo, String ccy,
                                    String source, String narrative, String instrNo) {
        writeNetSettlement(sh, sk, rowRef, lnRef, batchNo, period, sDate, list,
                refNo, GL_NET_SETTLE, ccy, source, narrative, instrNo);
    }

    /**
     * Like {@link #writeNetSettlement} but flips the direction — used for VSS FUNDS
     * TRANSFER AMOUNT rows where the source entry is from Visa's perspective
     * (DR = funds leaving Visa) and the bank books the inverse (CR = funds received).
     */
    private void writeNetSettlementFlipped(XSSFSheet sh, StyleKit sk, int[] rowRef, int[] lnRef,
                                           String batchNo, String period, java.util.Date sDate,
                                           List<Settlements> list, String refNo, String ccy,
                                           String source, String narrative, String instrNo) {
        BigDecimal amt = vssAmt(list, refNo);
        if (amt.compareTo(BigDecimal.ZERO) == 0) return;
        // Flip: source DR ⇒ post CR, source CR ⇒ post DR
        String drCr = "DR".equals(vssDir(list, refNo)) ? "C" : "D";
        lnRef[0] = batchRow(sh, sk, rowRef[0]++, lnRef[0], batchNo, period, ccy, sDate,
                amt, GL_NET_SETTLE, source, drCr, sDate, trunc(narrative, 105), instrNo);
    }

    /** Overload allowing explicit account (used for Visa Charges → E11012008). */
    private void writeNetSettlement(XSSFSheet sh, StyleKit sk, int[] rowRef, int[] lnRef,
                                    String batchNo, String period, java.util.Date sDate,
                                    List<Settlements> list, String refNo, String glAccount,
                                    String ccy, String source, String narrative, String instrNo) {
        BigDecimal amt = vssAmt(list, refNo);
        if (amt.compareTo(BigDecimal.ZERO) == 0) return;
        String drCr = "DR".equals(vssDir(list, refNo)) ? "D" : "C";
        lnRef[0] = batchRow(sh, sk, rowRef[0]++, lnRef[0], batchNo, period, ccy, sDate,
                amt, glAccount, source, drCr, sDate, trunc(narrative, 105), instrNo);
    }

    /** Write one ATM posting leg via mutable row/line counters. */
    private void writeAtmLeg(XSSFSheet sh, StyleKit sk, int[] rowRef, int[] lnRef,
                             String batchNo, String period, java.util.Date sDate,
                             BigDecimal amount, String account, String drCr,
                             String narrative, String instrumentNo) {
        lnRef[0] = batchRow(sh, sk, rowRef[0]++, lnRef[0], batchNo, period, "KES", sDate,
                amount, account, "SMS", drCr, sDate, trunc(narrative, 105), instrumentNo);
    }

    /** Write one posting data row and return lineNo + 1. */
    private int batchRow(XSSFSheet sh, StyleKit sk,
                         int rowIdx, int lineNo, String batchNo, String period,
                         String ccy, java.util.Date initDate,
                         BigDecimal amount, String account, String source, String drCr,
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
        setCBD(row,10, amount,      num);
        setCBD(row,11, BigDecimal.ONE, num);
        setC (row,12, account,      txt);
        setC (row,13, BRANCH_CODE,  txt);
        setC (row,14, TXN_CODE,     txt);
        setC (row,15, source != null ? source : "", txt);
        setC (row,16, drCr,         drcr);
        setCDt(row,17, valueDate,   dt);
        setC (row,18, addlText != null ? addlText : "", txt);
        setC (row,19, instrNo  != null ? instrNo  : "", txt);

        return lineNo + 1;
    }

    // ═════════════════════════════════════════════════════════════════════════
    // SUMMARY ROW WRITERS (unchanged)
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

    // ═════════════════════════════════════════════════════════════════════════
    // NARRATIVE BUILDERS
    // ═════════════════════════════════════════════════════════════════════════

    private static final Pattern ATM_AMT_RE = Pattern.compile("AMT\\s+([\\d.]+)");

    /** Build the shared ATM narrative tail and instrument (RRN if available else Visa REF). */
    private AtmCtx buildAtmCtx(Settlements s, String ddMon) {
        String tp   = nvl(s.getTransParticular()).trim();
        String card = nvl(s.getCardNumber());
        String ref  = nvl(s.getReferenceNumber());
        String time = nvl(s.getSettlementTimeStamp());
        String tid  = nvl(s.getTerminalNumber());
        Matcher m   = ATM_AMT_RE.matcher(tp);
        String wamt = m.find() ? m.group(1) : "0";
        // Format: "<DDMON> <HH:MM:SS> <CARD>    RRN 000<REF> AMNT <wamt> TID <TID> Visa REF <REF>"
        String tail = ddMon + " " + time + " " + card + "    RRN 000" + ref
                + " AMNT " + wamt + " TID " + tid + " Visa REF " + ref;
        // INSTRUMENT_NO: in the target file this is the bank's ARN (9-digit). We don't have it
        // in the source; Visa REF is the closest unique identifier available.
        return new AtmCtx(tail, ref);
    }

    /** Build "Credit Voucher" narrative matching target file format. */
    private String buildCreditVoucherNarrative(Settlements s, String ddMMyyyy) {
        String card = nvl(s.getCardNumber());
        String acct = nvl(s.getAccountNumber());
        String amt  = s.getSettlementAmount() != null ? s.getSettlementAmount().toPlainString() : "0";
        String tp   = nvl(s.getTransParticular());
        // Extract the TID / merchant from trans_particular
        String tidPart = "";
        int tidIdx = tp.indexOf("TID:");
        if (tidIdx >= 0) tidPart = " MID: " + tp.substring(tidIdx + 4).trim();
        String arn = nvl(s.getReferenceNumber());
        // Format: "Credit Voucher <DD/MM/YYYY> <CARD> <ACCT> AMNT <AMT> ARN: <ARN> <MID>"
        String acctOrCard = acct.isBlank() ? card : acct;
        return "Credit Voucher " + ddMMyyyy.replace('.', '/') + " " + card + " " + acctOrCard
                + " AMNT " + amt + " ARN: " + arn + tidPart;
    }

    /** Holder for ATM narrative context. */
    private static final class AtmCtx {
        final String tail;
        final String instrument;
        AtmCtx(String tail, String instrument) { this.tail = tail; this.instrument = instrument; }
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
    // STYLE KIT (unchanged)
    // ═════════════════════════════════════════════════════════════════════════

    private static final class StyleKit {
        private final XSSFWorkbook wb;
        private final XSSFDataFormat fmt;
        private final Map<String, XSSFCellStyle> cache = new HashMap<>();

        private final XSSFFont fTitle, fH11, fBold, fNorm, fDim, fFoot;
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

        XSSFCellStyle bankName()   { return mk("bkN", s -> { s.setFont(fTitle); bg(s,C_NAV); s.setAlignment(HorizontalAlignment.CENTER); s.setVerticalAlignment(VerticalAlignment.CENTER); }); }
        XSSFCellStyle reportTitle(){ return mk("rpT", s -> { s.setFont(fH11);   bg(s,C_MID); s.setAlignment(HorizontalAlignment.CENTER); s.setVerticalAlignment(VerticalAlignment.CENTER); }); }
        XSSFCellStyle metaLbl()    { return mk("mLb", s -> { s.setFont(fBold);  s.setAlignment(HorizontalAlignment.LEFT); }); }
        XSSFCellStyle metaVal()    { return mk("mVl", s -> { s.setFont(fNorm);  s.setAlignment(HorizontalAlignment.LEFT); }); }
        XSSFCellStyle metaNum()    { return mk("mNm", s -> { s.setFont(fNorm);  s.setDataFormat(fmt.getFormat("#,##0.00")); s.setAlignment(HorizontalAlignment.RIGHT); }); }
        XSSFCellStyle footnote()   { return mk("fnt", s -> { s.setFont(fFoot);  s.setAlignment(HorizontalAlignment.LEFT); }); }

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