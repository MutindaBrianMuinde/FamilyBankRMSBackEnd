package co.ke.emtechhousee.emtr.Settlements.visa.readers;

import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * VssReportReader — reads VisaNet Settlement Service (VSS) report files.
 *
 * ── NO HARDCODED AMOUNTS OR ENTITY NAMES ─────────────────────────────────────
 * Every value is extracted dynamically via regex from whatever file is given.
 * Entity short-names (e.g. "SUMM 423932", "INTERNATIONAL B") are derived at
 * runtime from the REPORTING FOR header field — they are never written in code.
 *
 * ── ENTITY TIERS ─────────────────────────────────────────────────────────────
 * FUNDS XFER ENTITY (same on every block) = the bank's root settlement entity.
 *   ROOT  : REPORTING FOR == ROLLUP TO == root entity ID
 *   CHILD : ROLLUP TO == root entity ID,  REPORTING FOR != root entity ID
 *
 * ── WHAT IS EMITTED ──────────────────────────────────────────────────────────
 *
 * VSS-110 ROOT
 *   • FUNDS TRANSFER AMOUNT
 *   • REIMBURSEMENT FEES TOTAL ISSUER   (TOTAL AMOUNT col of the REIMB FEES section row)
 *   • TOTAL VISA CHARGES                (the VISA CHARGES section sub-total line)
 *
 * VSS-110 DIRECT CHILDREN  (one record per child entity, entity name appended to label)
 *   • INTERCHANGE VALUE TOTAL ISSUER  <entity>   when the child has issuer IV data
 *   • INTERCHANGE VALUE TOTAL ACQUIRER <entity>  when the child has acquirer IV data
 *   • NET SETTLEMENT AMOUNT <entity>             always emitted if non-zero
 *
 * VSS-120 ROOT  (one record per clearing currency page)
 *   • TOTAL ACQUIRER INTERCHANGE   (per clearing currency — label is the base label)
 *   • TOTAL ISSUER INTERCHANGE     (per clearing currency)
 *
 * VSS-120 DIRECT CHILDREN  (entity name appended)
 *   • TOTAL ACQUIRER INTERCHANGE <entity>
 *   • TOTAL ISSUER INTERCHANGE <entity>
 *
 * VSS-130 ROOT
 *   • TOTAL ACQUIRER REIMB FEES, NET ACQUIRER REIMB FEES
 *   • TOTAL ISSUER REIMB FEES,   NET ISSUER REIMB FEES
 *
 * VSS-130 DIRECT CHILDREN  (entity name appended)
 *   • NET ISSUER REIMB FEES <entity>
 *
 * VSS-140 ROOT
 *   • TOTAL ACQUIRER CHARGES, NET ACQUIRER CHARGES
 *   • TOTAL ISSUER CHARGES,   NET ISSUER CHARGES
 *
 * VSS-210 ROOT
 *   • TOTAL CURRENCY CONVERSION FEES  (settlement-currency column, index 1)
 *
 * ── AMOUNT COLUMN RULES ───────────────────────────────────────────────────────
 * VSS-110 data rows   : rightmost column = TOTAL AMOUNT
 * VSS-130 TOTAL lines : [CREDITS, DEBITS] → REIMB FEES use CREDITS (amts[0]),
 *                       CHARGES use DEBITS (amts[last])
 * VSS-130 NET lines   : single value = amts[last]
 * VSS-140 lines       : always amts[last] (DEBITS = charge amount)
 * VSS-210 next-line   : [interchange, conversion_fee, …] → use index 1
 *
 * ── ROOT FILTER FIX ───────────────────────────────────────────────────────────
 * Raw header lines have large leading whitespace before the entity ID, e.g.:
 *   " REPORTING FOR:      9000337451 FAMILY BANK LIM  …"
 * The old code did split("\\s{3,}")[0] on the raw string → "" (empty first token)
 * → every block appeared as root. Fix: .trim() BEFORE .split("\\s{3,}").
 *
 * ── CRLF ──────────────────────────────────────────────────────────────────────
 * Files use CRLF. Files.readAllLines strips LF but leaves \r → stripped here.
 */
@Slf4j
@Component
public class VssReportReader {

    // ── Patterns (no amounts, no entity names) ────────────────────────────────

    private static final Pattern REPORT_ID_RE =
            Pattern.compile("REPORT ID:\\s+(VSS-[\\w-]+)");

    /** Matches any monetary amount token, e.g. 1,234.56CR or 78.00DB */
    private static final Pattern AMT_RE =
            Pattern.compile("(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)");

    /** Matches the FUNDS TRANSFER AMOUNT preamble line */
    private static final Pattern FT_RE =
            Pattern.compile("FUNDS TRANSFER AMOUNT:\\s+([\\d,]+\\.\\d{2}(?:CR|DB)?)");

    /**
     * Matches a VSS-110 full-width data row.
     * Groups: (1) label text,  (2) optional count,  (3) TOTAL AMOUNT column value.
     */
    private static final Pattern ROW110_RE = Pattern.compile(
            "^(.*?)\\s{3,}(?:(\\d[\\d,]*)\\s+)?\\d[\\d,]*\\.\\d{2}(?:CR|DB)?\\s+"
                    + "\\d[\\d,]*\\.\\d{2}(?:CR|DB)?\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s*$");

    /**
     * Matches VSS-130/140 TOTAL and NET summary lines.
     * Allows 1–4 spaces to handle "NET   ACQUIRER REIMB FEES" (3 spaces in file).
     */
    private static final Pattern FEE_RE = Pattern.compile(
            "^((?:TOTAL|NET)\\s{1,4}(?:ACQUIRER|ISSUER)\\s+(?:REIMB FEES|CHARGES))\\b");

    /** Matches VSS-130 child NET ISSUER REIMB FEES line */
    private static final Pattern NET_ISSUER_REIMB_RE =
            Pattern.compile("^NET\\s+ISSUER\\s+REIMB\\s+FEES");

    /**
     * Matches VSS-120 ROOT detail transaction-type total lines.
     * These are sub-totals within ACQUIRER/ISSUER sections, e.g.
     * "TOTAL PURCHASE", "TOTAL ATM CASH", "DISPUTE FIN", "DISPUTE RESP FIN".
     * Their clearing amount (first amount token) is what we capture.
     *
     * NOTE: DISPUTE FIN must be matched at end-of-token (so "DISPUTE FIN RVRSL"
     * is NOT matched here — it has its own dedicated pattern below). We use
     * "(?!\\s+RVRSL)" lookahead to exclude the RVRSL variant from this regex.
     */
    private static final Pattern VSS120_DETAIL_RE = Pattern.compile(
            "^\\s*(TOTAL PURCHASE|TOTAL ATM CASH|DISPUTE FIN(?!\\s+RVRSL)|DISPUTE RESP FIN)\\b");

    /**
     * Matches the VSS-120 "DISPUTE FIN RVRSL" detail line (reversal of dispute).
     * Labelled as "<SECTION> <CCY> DISPUTE REV FIN" — e.g. "ISS KES DISPUTE REV FIN".
     * Example file line:  "DISPUTE FIN          RVRSL           A1291   2   2,200.00DB ..."
     */
    private static final Pattern VSS120_DISPUTE_RVRSL_RE = Pattern.compile(
            "^\\s*DISPUTE\\s+FIN\\s+RVRSL\\b");

    /**
     * Matches VSS-130 ROOT NET transaction-type lines within ACQUIRER section.
     * e.g. "NET   PURCHASE", "NET   ATM CASH"
     * Their reimb fee debits value (last numeric token) is what we capture.
     */
    private static final Pattern VSS130_NET_DETAIL_RE = Pattern.compile(
            "^\\s*NET\\s+(PURCHASE|ATM CASH|ATM BALANCE INQUIRY|ATM DECLINE)\\b");

    private static final Set<String> VSS110_SECTIONS = Set.of(
            "INTERCHANGE VALUE", "REIMBURSEMENT FEES", "VISA CHARGES", "TOTAL");

    private static final Set<String> PAGE_HDR_PREFIXES = Set.of(
            "ROLLUP", "FUNDS XFER", "REPORT DATE", "SETTLEMENT CURRENCY",
            "CLEARING CURRENCY", "COUNT", "CREDIT", "DEBIT", "AMOUNT",
            "PAGE", "---", "*",
            // NOTE: ACQUIRER/ISSUER/OTHER TRANSACTIONS intentionally excluded from this set
            // so that drainHdr() returns them to the caller. do120 needs them to set `section`.
            // They are handled explicitly in do110's skip list and do120's main loop.
            "REPORTING FOR", "FUNDS TRANSFER AMOUNT", "PROC DATE");

    // ─────────────────────────────────────────────────────────────────────────

    public List<Settlements> read(String filePath, String fileName,
                                  ModuleType mt, GlMaintenance gl) throws IOException {

        // Strip \r from CRLF lines
        List<String> lines = new ArrayList<>();
        for (String l : Files.readAllLines(Paths.get(filePath)))
            lines.add(l.endsWith("\r") ? l.substring(0, l.length() - 1) : l);

        log.info("[VssReportReader] '{}' — {} lines", fileName, lines.size());

        // Determine root entity ID from FUNDS XFER ENTITY (constant across all blocks)
        String rootId = findRootId(lines);
        if (rootId == null) {
            log.error("[VssReportReader] No root entity found in '{}'", filePath);
            return Collections.emptyList();
        }
        log.info("[VssReportReader] Root entity = '{}'", rootId);

        List<Settlements> out = new ArrayList<>();
        ListIterator<String> it = lines.listIterator();
        int blockNum = 0;

        while (it.hasNext()) {
            String line = next(it);
            if (line == null || !line.contains("REPORT ID:")) continue;

            blockNum++;
            String rep = repId(line);
            if (rep == null) continue;

            boolean is110 = rep.contains("110"), is120 = rep.contains("120"),
                    is130 = rep.contains("130"), is140 = rep.contains("140"),
                    is210 = rep.contains("210");
            if (!is110 && !is120 && !is130 && !is140 && !is210) { skipEnd(it); continue; }

            // Parse block header (with trim-first fix for leading spaces)
            Hdr h = readHdr(it);

            boolean isRoot  = h.rfId.equals(rootId) && h.rtId.equals(rootId);
            boolean isChild = h.rtId.equals(rootId)  && !h.rfId.equals(rootId);

            log.info("[VssReportReader] #{} [{}] rf='{}' rt='{}' → {}",
                    blockNum, rep, h.rfId, h.rtId,
                    isRoot ? "ROOT" : isChild ? "CHILD" : "SKIP");

            if (!isRoot && !isChild) { skipEnd(it); continue; }

            // Scan preamble for currency lines and FUNDS TRANSFER AMOUNT
            String sc = null, cc = null, ft = null;
            boolean started = false;
            while (it.hasNext()) {
                line = next(it);
                if (line == null) continue;
                if (startBlk(line)) { prev(it); started = true; break; }
                if (endBlk(line))   { started = true; break; }
                String t = line.trim();
                if (t.startsWith("SETTLEMENT CURRENCY:")) sc = af(t, "SETTLEMENT CURRENCY:").trim();
                else if (t.startsWith("CLEARING CURRENCY:")) cc = af(t, "CLEARING CURRENCY:").trim();
                else { Matcher fm = FT_RE.matcher(t); if (fm.find()) ft = fm.group(1).trim(); }
                if ((t.contains("COUNT") && t.contains("AMOUNT"))
                        || (t.contains("CREDITS") && t.contains("DEBITS"))
                        || (t.contains("INTERCHANGE") && (t.contains("FEE") || t.contains("AMOUNT")))) {
                    started = true; break;
                }
            }
            if (!started) continue;

            String ccy = sc != null ? sc : (cc != null ? cc : "USD");
            // Entity short name = everything after the entity ID in REPORTING FOR
            String entityShort = isRoot ? "" : shortName(h.rfFull);

            int before = out.size();

            if (is110) {
                // Emit FUNDS TRANSFER AMOUNT from preamble (root only)
                if (isRoot && ft != null) {
                    boolean db = ft.endsWith("DB");
                    emit(out, fileName, rep, "FUNDS TRANSFER AMOUNT",
                            parseAmt(ft), db ? "DR" : "CR", ccy, ft, null, mt, gl, h);
                }
                do110(it, fileName, rep, ccy, mt, gl, h, out, isRoot, entityShort, blockNum);

            } else if (is120) {
                do120(it, fileName, rep, sc, cc, mt, gl, h, out, isRoot, entityShort, blockNum);

            } else if (is130) {
                do130(it, fileName, rep, ccy, mt, gl, h, out, isRoot, entityShort, blockNum);

            } else if (is140) {
                if (isRoot) do140(it, fileName, rep, ccy, mt, gl, h, out, blockNum);
                else        skipEnd(it);

            } else { // 210
                if (isRoot) do210(it, fileName, rep, ccy, mt, gl, h, out, blockNum);
                else        skipEnd(it);
            }

            log.info("[VssReportReader] #{} [{}]: {} record(s) emitted",
                    blockNum, rep, out.size() - before);
        }

        log.info("[VssReportReader] '{}' done — {} records total", fileName, out.size());
        return out;
    }

    // ── VSS-110 ───────────────────────────────────────────────────────────────

    private void do110(ListIterator<String> it, String fn, String rep, String ccy,
                       ModuleType mt, GlMaintenance gl, Hdr h, List<Settlements> out,
                       boolean isRoot, String entityShort, int bn) {
        String sec = null;

        while (it.hasNext()) {
            String line = next(it);
            if (line == null) continue;
            if (startBlk(line)) { prev(it); break; }
            if (endBlk(line))   break;

            String t = line.trim();
            if (t.isEmpty() || isPgHdr(t)) continue;
            if (VSS110_SECTIONS.contains(t)) { sec = t; continue; }

            boolean isNet  = t.startsWith("NET SETTLEMENT AMOUNT");
            boolean isVcSub = t.startsWith("TOTAL VISA CHARGES") && isRoot;

            // Skip aggregation rows — but keep TOTAL OTHER in INTERCHANGE VALUE section
            // (TOTAL OTHER carries FEE COLLECT etc. that appear on some dates)
            if (!isVcSub && (t.startsWith("TOTAL INTERCHANGE VALUE")
                    || t.startsWith("TOTAL REIMBURSEMENT FEES")
                    || t.startsWith("TOTAL VISA CHARGES"))) continue;
            // Skip TOTAL OTHER only outside INTERCHANGE VALUE (where it's just a sub-total noise)
            if (!isVcSub && t.startsWith("TOTAL OTHER")
                    && !"INTERCHANGE VALUE".equals(sec)) continue;

            // TOTAL VISA CHARGES sub-total line (root only)
            if (isVcSub) {
                List<String> amts = allAmts(t);
                if (!amts.isEmpty()) {
                    String raw = amts.get(amts.size() - 1);
                    BigDecimal av = parseAmt(raw);
                    if (av.compareTo(BigDecimal.ZERO) != 0) {
                        boolean db = raw.endsWith("DB");
                        log.info("[VssReportReader] #{} [{}][110] TOTAL VISA CHARGES = {} {}",
                                bn, rep, av, db ? "DR" : "CR");
                        emit(out, fn, rep, "TOTAL VISA CHARGES", av, db ? "DR" : "CR",
                                ccy, raw, null, mt, gl, h);
                    }
                }
                continue;
            }

            if (sec == null && !isNet) continue;

            Matcher m = ROW110_RE.matcher(t);
            if (!m.matches()) continue;

            String rawLbl = m.group(1).trim();
            String rawTot = m.group(3).trim();
            String cntRaw = m.group(2);
            if (rawLbl.isEmpty()) continue;

            BigDecimal av = parseAmt(rawTot);
            if (av.compareTo(BigDecimal.ZERO) == 0) continue;

            if (isRoot) {
                // Root: only REIMBURSEMENT FEES section → TOTAL ISSUER row
                if (!"REIMBURSEMENT FEES".equals(sec)) continue;
                if (!rawLbl.equalsIgnoreCase("TOTAL ISSUER")) continue;
                boolean db = rawTot.endsWith("DB");
                String label = "REIMBURSEMENT FEES TOTAL ISSUER";
                log.info("[VssReportReader] #{} [{}][110] ROOT '{}' = {} {}",
                        bn, rep, label, av, db ? "DR" : "CR");
                emit(out, fn, rep, label, av, db ? "DR" : "CR", ccy, rawTot,
                        cntRaw != null ? parseLong(cntRaw) : null, mt, gl, h);

            } else {
                // Child: INTERCHANGE VALUE TOTAL ISSUER/ACQUIRER + NET SETTLEMENT AMOUNT
                boolean wantIV = "INTERCHANGE VALUE".equals(sec)
                        && (rawLbl.equalsIgnoreCase("TOTAL ISSUER")
                        || rawLbl.equalsIgnoreCase("TOTAL ACQUIRER"));
                if (!wantIV && !isNet) continue;

                // Build label: base label + entity short name (derived from file, not hardcoded)
                String base  = isNet ? rawLbl : sec + " " + rawLbl;
                String label = (base + " " + entityShort).trim();
                boolean db = rawTot.endsWith("DB");
                log.info("[VssReportReader] #{} [{}][110] CHILD '{}' = {} {}",
                        bn, rep, label, av, db ? "DR" : "CR");
                emit(out, fn, rep, label, av, db ? "DR" : "CR", ccy, rawTot,
                        cntRaw != null ? parseLong(cntRaw) : null, mt, gl, h);
            }
        }
    }

    // ── VSS-120 ───────────────────────────────────────────────────────────────

    private void do120(ListIterator<String> it, String fn, String rep,
                       String initSc, String initCc,
                       ModuleType mt, GlMaintenance gl, Hdr h, List<Settlements> out,
                       boolean isRoot, String entityShort, int bn) {
        String sc = initSc, cc = initCc != null ? initCc : initSc;
        String section = ""; // "ACQ" or "ISS" — tracks current transaction section

        while (it.hasNext()) {
            String line = next(it);
            if (line == null) continue;
            if (startBlk(line)) {
                String nr = repId(line);
                if (nr == null || !nr.equals(rep)) { prev(it); break; }
                String rfL = it.hasNext() ? next(it) : null;
                String rtL = it.hasNext() ? next(it) : null;
                String xfL = it.hasNext() ? next(it) : null;
                if (rfL == null || rtL == null) break;
                // trim() before firstToken — same root filter fix
                if (!firstTok(af(rfL, "REPORTING FOR:").trim()).equals(h.rfId)
                        || !firstTok(af(rtL, "ROLLUP TO:").trim()).equals(h.rtId)) {
                    if (xfL != null) prev(it);
                    prev(it); prev(it); prev(it); break;
                }
                // NOTE: No drainHdr() — main loop handles CLEARING CURRENCY correctly
                continue;
            }
            if (endBlk(line)) break;

            String t = line.trim();
            if (t.isEmpty()) continue;
            if (t.startsWith("SETTLEMENT CURRENCY:")) {
                String v = af(t, "SETTLEMENT CURRENCY:").trim(); if (!v.isEmpty()) sc = v; continue;
            }
            if (t.startsWith("CLEARING CURRENCY:")) {
                String v = af(t, "CLEARING CURRENCY:").trim(); if (!v.isEmpty()) cc = v; continue;
            }
            // Track which transaction section we are in (for detail line labelling)
            if (t.equals("ACQUIRER TRANSACTIONS")) { section = "ACQ"; continue; }
            if (t.equals("ISSUER TRANSACTIONS"))   { section = "ISS"; continue; }

            // ROOT only: capture transaction-type detail lines (TOTAL PURCHASE, DISPUTE FIN, etc.)
            // These carry the clearing amount in their first amount token.
            if (isRoot) {
                // ── DISPUTE FIN RVRSL — must be checked BEFORE VSS120_DETAIL_RE ──────
                // The reversal line carries a DB amount; label it as DISPUTE REV FIN
                // so it's distinct from the regular DISPUTE FIN line.
                Matcher rvm = VSS120_DISPUTE_RVRSL_RE.matcher(t);
                if (rvm.find()) {
                    List<String> ramts = allAmts(t);
                    if (!ramts.isEmpty()) {
                        String rraw = ramts.get(0); // clearing amount = first token
                        BigDecimal rav = parseAmt(rraw);
                        if (rav.compareTo(BigDecimal.ZERO) != 0) {
                            String useCc2 = cc != null ? cc : (sc != null ? sc : "USD");
                            String rlbl = section + " " + useCc2 + " DISPUTE REV FIN";
                            boolean rdb = rraw.endsWith("DB");
                            log.info("[VssReportReader] #{} [{}][120] detail '{}' = {} {}",
                                    bn, rep, rlbl, rav, rdb ? "DR" : "CR");
                            emit(out, fn, rep, rlbl, rav, rdb ? "DR" : "CR",
                                    sc != null ? sc : useCc2, rraw, extractCountBeforeAmount(t), mt, gl, h);
                        }
                    }
                    continue;
                }

                Matcher dm = VSS120_DETAIL_RE.matcher(t);
                if (dm.find()) {
                    List<String> damts = allAmts(t);
                    if (!damts.isEmpty()) {
                        String draw = damts.get(0); // clearing amount = first token
                        BigDecimal dav = parseAmt(draw);
                        if (dav.compareTo(BigDecimal.ZERO) != 0) {
                            // Label: "<SECTION> <CLEARING_CURRENCY> <TX TYPE>"
                            // e.g. "ACQ KES TOTAL PURCHASE", "ISS KES DISPUTE FIN"
                            String useCc2 = cc != null ? cc : (sc != null ? sc : "USD");
                            String dlbl = section + " " + useCc2 + " " + dm.group(1).trim();
                            boolean ddb = draw.endsWith("DB");
                            log.info("[VssReportReader] #{} [{}][120] detail '{}' = {} {}",
                                    bn, rep, dlbl, dav, ddb ? "DR" : "CR");
                            emit(out, fn, rep, dlbl, dav, ddb ? "DR" : "CR",
                                    sc != null ? sc : useCc2, draw, extractCountBeforeAmount(t), mt, gl, h);
                        }
                    }
                    continue;
                }
            }

            if (!t.startsWith("TOTAL ACQUIRER INTERCHANGE")
                    && !t.startsWith("TOTAL ISSUER INTERCHANGE")
                    && !t.startsWith("TOTAL OTHER INTERCHANGE")) continue;

            List<String> amts = allAmts(t);
            if (amts.isEmpty()) continue;
            String raw = amts.get(0);
            BigDecimal av = parseAmt(raw);
            if (av.compareTo(BigDecimal.ZERO) == 0) continue;

            String base = t.split("\\s{2,}")[0].trim();
            // Root: use base label; Child: append entity short name from file header
            String label = isRoot ? base : (base + " " + entityShort).trim();
            String useCc = cc != null ? cc : (sc != null ? sc : "USD");
            boolean db = raw.endsWith("DB");

            log.info("[VssReportReader] #{} [{}][120] '{}' ({}) = {} {}",
                    bn, rep, label, useCc, av, db ? "DR" : "CR");
            emit(out, fn, rep, label, av, db ? "DR" : "CR",
                    sc != null ? sc : useCc, raw, extractCount120(t), mt, gl, h);
        }
    }

    // ── VSS-130 ───────────────────────────────────────────────────────────────

    private void do130(ListIterator<String> it, String fn, String rep, String ccy,
                       ModuleType mt, GlMaintenance gl, Hdr h, List<Settlements> out,
                       boolean isRoot, String entityShort, int bn) {

        // For root: collect TOTAL/NET ACQUIRER/ISSUER REIMB FEES
        // For children: collect only NET ISSUER REIMB FEES (with entity name appended)
        Map<String, String[]> staged = new LinkedHashMap<>();
        String section130 = "ACQ"; // tracks ACQ vs ISS within VSS-130
        // Column positions determined from the CREDITS/DEBITS header line.
        // Bare amounts are assigned CR or DR based on proximity to these headers.
        int creditsCol = -1, debitsCol = -1;

        while (it.hasNext()) {
            String line = next(it);
            if (line == null) continue;
            if (startBlk(line)) {
                String nr = repId(line);
                if (nr == null || !nr.equals(rep)) { prev(it); break; }
                String rfL = it.hasNext() ? next(it) : null;
                String rtL = it.hasNext() ? next(it) : null;
                String xfL = it.hasNext() ? next(it) : null;
                if (rfL == null || rtL == null) break;
                if (!firstTok(af(rfL, "REPORTING FOR:").trim()).equals(h.rfId)
                        || !firstTok(af(rtL, "ROLLUP TO:").trim()).equals(h.rtId)) {
                    if (xfL != null) prev(it);
                    prev(it); prev(it); prev(it); break;
                }
                drainHdr(it); continue;
            }
            if (endBlk(line)) break;

            String t = line.trim();
            if (t.isEmpty() || t.startsWith("---") || t.startsWith("PAGE")) continue;

            // Detect CREDITS/DEBITS column header to know positions for direction resolution
            if (creditsCol < 0 && line.contains("CREDITS") && line.contains("DEBITS")) {
                creditsCol = line.indexOf("CREDITS");
                debitsCol  = line.indexOf("DEBITS");
                continue;
            }

            if (!isRoot) {
                // Child: only NET ISSUER REIMB FEES
                if (NET_ISSUER_REIMB_RE.matcher(t).find()) {
                    List<String> amts = allAmts(t);
                    if (!amts.isEmpty()) {
                        String raw = amts.get(amts.size() - 1);
                        BigDecimal av = parseAmt(raw);
                        if (av.compareTo(BigDecimal.ZERO) != 0) {
                            // Label includes entity short name derived from file header
                            String label = ("NET ISSUER REIMB FEES " + entityShort).trim();
                            boolean db = raw.endsWith("DB");
                            log.info("[VssReportReader] #{} [{}][130child] '{}' = {} {}",
                                    bn, rep, label, av, db ? "DR" : "CR");
                            emit(out, fn, rep, label, av, db ? "DR" : "CR",
                                    ccy, raw, null, mt, gl, h);
                        }
                    }
                }
                continue;
            }

            // Track section for net detail lines
            if (t.equals("ACQUIRER TRANSACTIONS")) { /* section already tracked */ }

            // Root: capture NET PURCHASE / NET ATM CASH (per-transaction-type reimb fees).
            // VSS-130 column layout: COUNT | INTERCHANGE AMOUNT | REIMB FEE CREDITS | REIMB FEE DEBITS
            //
            // NET lines (e.g. "NET   PURCHASE   1,531.51"):
            //   The single bare value is in REIMB FEE CREDITS column -> direction always CR.
            //   These bare numbers have no CR/DB suffix but represent credit amounts.
            //
            // We explicitly enforce direction=CR from the column name, not from a CR/DB suffix.
            Matcher ndm = VSS130_NET_DETAIL_RE.matcher(t);
            if (ndm.find() && isRoot) {
                List<String> namts = allAmts(t);
                if (!namts.isEmpty()) {
                    String nraw = namts.get(namts.size() - 1);
                    BigDecimal nav = parseAmt(nraw);
                    if (nav.compareTo(BigDecimal.ZERO) != 0) {
                        String nsec = staged.isEmpty() ? "ACQ" :
                                staged.containsKey("TOTAL ACQUIRER REIMB FEES") ? "ISS" : "ACQ";
                        String nlbl = nsec + " NET " + ndm.group(1).trim();
                        // Use character position vs column headers to determine CR or DR.
                        // Bare numbers (no CR/DB suffix) sit in either REIMB FEE CREDITS or
                        // REIMB FEE DEBITS column — the column name determines the direction.
                        String dir;
                        // Search for the amount WITH commas as it appears in the raw line
                        int amtPos = line.lastIndexOf(nraw.replaceAll("(CR|DB)$", ""));
                        if (creditsCol >= 0 && debitsCol >= 0 && amtPos >= 0) {
                            dir = Math.abs(amtPos - creditsCol) <= Math.abs(amtPos - debitsCol)
                                    ? "CR" : "DR";
                        } else {
                            // Fallback: CR/DB suffix if present, else CR
                            dir = nraw.endsWith("DB") ? "DR" : "CR";
                        }
                        log.info("[VssReportReader] #{} [{}][130root] detail '{}' = {} {} (col-pos)",
                                bn, rep, nlbl, nav, dir);
                        emit(out, fn, rep, nlbl, nav, dir, ccy, nraw, null, mt, gl, h);
                    }
                }
                continue;
            }

            // Root: TOTAL/NET ACQUIRER/ISSUER REIMB FEES
            Matcher sm = FEE_RE.matcher(t);
            if (!sm.find()) continue;
            String lbl = sm.group(1).trim().replaceAll("\\s+", " ");
            List<String> amts = allAmts(t);
            if (amts.isEmpty()) continue;

            // REIMB FEES TOTAL lines: [CREDITS, DEBITS] → use CREDITS (amts[0])
            // REIMB FEES NET lines:   single value → amts[last]
            boolean isTotal = lbl.toUpperCase().startsWith("TOTAL");
            String raw = (isTotal && lbl.toUpperCase().contains("REIMB FEES"))
                    ? amts.get(0) : amts.get(amts.size() - 1);

            staged.put(lbl.toUpperCase(), new String[]{raw, lbl});
            log.info("[VssReportReader] #{} [{}][130root] staged '{}' = '{}'", bn, rep, lbl, raw);
        }

        for (String[] v : staged.values()) {
            String raw = v[0], lbl = v[1];
            BigDecimal av = parseAmt(raw);
            if (av.compareTo(BigDecimal.ZERO) == 0) continue;
            String dr = raw.endsWith("DB") ? "DR"
                    : raw.endsWith("CR") ? "CR"
                      : lbl.toUpperCase().contains("CHARGES") ? "DR" : "CR";
            log.info("[VssReportReader] #{} [{}][130root] emit '{}' = {} {}", bn, rep, lbl, av, dr);
            emit(out, fn, rep, lbl, av, dr, ccy, raw, null, mt, gl, h);
        }
    }

    // ── VSS-140 ROOT ──────────────────────────────────────────────────────────

    private void do140(ListIterator<String> it, String fn, String rep, String ccy,
                       ModuleType mt, GlMaintenance gl, Hdr h, List<Settlements> out, int bn) {
        Map<String, String[]> staged = new LinkedHashMap<>();
        while (it.hasNext()) {
            String line = next(it);
            if (line == null) continue;
            if (startBlk(line)) {
                String nr = repId(line);
                if (nr == null || !nr.equals(rep)) { prev(it); break; }
                String rfL = it.hasNext() ? next(it) : null;
                String rtL = it.hasNext() ? next(it) : null;
                String xfL = it.hasNext() ? next(it) : null;
                if (rfL == null || rtL == null) break;
                if (!firstTok(af(rfL, "REPORTING FOR:").trim()).equals(h.rfId)
                        || !firstTok(af(rtL, "ROLLUP TO:").trim()).equals(h.rtId)) {
                    if (xfL != null) prev(it);
                    prev(it); prev(it); prev(it); break;
                }
                drainHdr(it); continue;
            }
            if (endBlk(line)) break;
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("---") || t.startsWith("PAGE")) continue;
            Matcher sm = FEE_RE.matcher(t);
            if (!sm.find()) continue;
            String lbl = sm.group(1).trim().replaceAll("\\s+", " ");
            List<String> amts = allAmts(t);
            if (amts.isEmpty()) continue;
            // CHARGES: always use DEBITS column (last amount)
            staged.put(lbl.toUpperCase(), new String[]{amts.get(amts.size() - 1), lbl});
        }
        for (String[] v : staged.values()) {
            String raw = v[0], lbl = v[1];
            BigDecimal av = parseAmt(raw);
            if (av.compareTo(BigDecimal.ZERO) == 0) continue;
            boolean db = raw.endsWith("DB");
            emit(out, fn, rep, lbl, av, db ? "DR" : "CR", ccy, raw, null, mt, gl, h);
        }
    }

    // ── VSS-210 ROOT ──────────────────────────────────────────────────────────

    private void do210(ListIterator<String> it, String fn, String rep, String ccy,
                       ModuleType mt, GlMaintenance gl, Hdr h, List<Settlements> out, int bn) {
        Map<String, String> byCurr = new LinkedHashMap<>();
        String clearCurr = ccy;
        while (it.hasNext()) {
            String line = next(it);
            if (line == null) continue;
            if (startBlk(line)) {
                String nr = repId(line);
                if (nr == null || !nr.equals(rep)) { prev(it); break; }
                String rfL = it.hasNext() ? next(it) : null;
                String rtL = it.hasNext() ? next(it) : null;
                String xfL = it.hasNext() ? next(it) : null;
                if (rfL == null || rtL == null) break;
                if (!firstTok(af(rfL, "REPORTING FOR:").trim()).equals(h.rfId)
                        || !firstTok(af(rtL, "ROLLUP TO:").trim()).equals(h.rtId)) {
                    if (xfL != null) prev(it);
                    prev(it); prev(it); prev(it); break;
                }
                drainHdr(it); continue;
            }
            if (endBlk(line)) break;
            String t = line.trim();
            if (t.startsWith("CLEARING CURRENCY:")) {
                String v = af(t, "CLEARING CURRENCY:").trim();
                if (!v.isEmpty()) clearCurr = v;
                continue;
            }
            if (!t.startsWith("TOTAL CURRENCY CONVERSION FEES")) continue;
            List<String> amts = allAmts(t);
            if (amts.isEmpty()) {
                if (!it.hasNext()) continue;
                String nx = next(it);
                if (nx == null) continue;
                amts = allAmts(nx.trim());
                if (amts.isEmpty()) { prev(it); continue; }
            }
            // Amounts on next line: [interchange(settle), conversion_fee(settle), ...]
            // Use index 1 = settlement-currency conversion fee
            String raw = amts.size() >= 2 ? amts.get(1) : amts.get(0);
            byCurr.put(clearCurr, raw);
        }
        for (Map.Entry<String, String> e : byCurr.entrySet()) {
            String raw = e.getValue();
            BigDecimal av = parseAmt(raw);
            boolean db = raw.endsWith("DB");
            emit(out, fn, rep, "TOTAL CURRENCY CONVERSION FEES",
                    av, db ? "DR" : "CR", e.getKey(), raw, null, mt, gl, h);
        }
    }

    // ── Header ────────────────────────────────────────────────────────────────

    private static class Hdr {
        String rfId = "-", rfFull = "-";
        String rtId = "-", rtFull = "-";
        String xfer = "-", proc = "-", rpt = "-";
    }

    private Hdr readHdr(ListIterator<String> it) {
        Hdr h = new Hdr();
        for (int a = 0; a < 6 && it.hasNext(); a++) {
            String l = next(it);
            if (l == null) continue;
            if (startBlk(l) || endBlk(l)) { prev(it); break; }

            if (l.contains("REPORTING FOR:") && h.rfId.equals("-")) {
                // KEY FIX: .trim() BEFORE .split() to avoid empty-string first token
                // caused by leading spaces in VSS file lines.
                String v = af(l, "REPORTING FOR:").trim().split("\\s{3,}")[0].trim();
                h.rfFull = v;
                h.rfId   = firstTok(v);
                h.proc   = inlineDate(l, "PROC DATE:");

            } else if (l.contains("ROLLUP TO:") && h.rtId.equals("-")) {
                String v = af(l, "ROLLUP TO:").trim().split("\\s{3,}")[0].trim();
                h.rtFull = v;
                h.rtId   = firstTok(v);
                h.rpt    = inlineDate(l, "REPORT DATE:");

            } else if (l.contains("FUNDS XFER ENTITY:") && h.xfer.equals("-")) {
                String v = af(l, "FUNDS XFER ENTITY:").trim().split("\\s{3,}")[0].trim();
                h.xfer = v;
            }

            if (!h.rfId.equals("-") && !h.rtId.equals("-") && !h.xfer.equals("-")) break;
        }
        log.debug("[VssReportReader] hdr rf='{}' rt='{}'", h.rfId, h.rtId);
        return h;
    }

    private void drainHdr(ListIterator<String> it) {
        while (it.hasNext()) {
            String line = next(it);
            if (line == null) continue;
            if (endBlk(line))  { prev(it); return; }
            if (startBlk(line)){ prev(it); return; }
            String t = line.trim();
            if (t.isEmpty()) continue;
            boolean pg = PAGE_HDR_PREFIXES.stream().anyMatch(t::startsWith)
                    || t.startsWith("---") || t.startsWith("FEE")
                    || t.startsWith("CREDITS") || t.startsWith("DEBITS")
                    || t.startsWith("VALUE") || t.startsWith("TABLE")
                    || t.startsWith("RATE") || t.startsWith("ID")
                    || t.startsWith("INTERCHANGE") || t.startsWith("VISA CHARGES")
                    || t.startsWith("REIMBURSEMENT") || t.startsWith("FUNDS XFER");
            // NOTE: ACQUIRER/ISSUER/OTHER TRANSACTIONS are intentionally NOT skipped here.
            // They must be returned to the caller (do120) so the section variable is
            // set correctly on continuation pages. Without this, labels like
            // "ISS KES DISPUTE FIN" would incorrectly become "ACQ KES DISPUTE FIN".
            if (pg) continue;
            prev(it);
            return;
        }
    }

    // ── Record builder ────────────────────────────────────────────────────────

    private void emit(List<Settlements> out, String fn, String rep, String label,
                      BigDecimal amount, String dr, String ccy, String raw, Long cnt,
                      ModuleType mt, GlMaintenance gl, Hdr h) {
        out.add(Settlements.builder()
                .fileName(fn).transactionType(rep).referenceNumber(label)
                .settlementAmount(amount).partTranType(dr).currency(ccy)
                .transParticular(rep + " | " + label + " | " + raw)
                .terminalNumber(fn).transactionCount(cnt)
                .moduleType(mt).glMaintenance(gl)
                .reportingFor(h.rfFull).rollupTo(h.rtFull).fundsXferEntity(h.xfer)
                .procDate(h.proc).reportDate(h.rpt)
                .settlementDate(parseDate(h.proc))
                .build());
    }

    // ── Utilities ─────────────────────────────────────────────────────────────

    /** Scans file for the FUNDS XFER ENTITY ID — the root settlement entity. */
    private String findRootId(List<String> lines) {
        for (String l : lines) {
            if (l.contains("FUNDS XFER ENTITY:")) {
                String v = af(l, "FUNDS XFER ENTITY:").trim().split("\\s{3,}")[0].trim();
                String id = firstTok(v);
                if (!id.equals("-") && !id.isEmpty()) return id;
            }
        }
        return null;
    }

    /** Returns everything after the entity ID in REPORTING FOR — the entity's human-readable name. */
    private String shortName(String full) {
        if (full == null || full.isBlank()) return "";
        String[] p = full.trim().split("\\s+", 2);
        return p.length > 1 ? p[1].trim() : p[0].trim();
    }

    private boolean isPgHdr(String t) {
        return PAGE_HDR_PREFIXES.stream().anyMatch(t::startsWith)
                || t.startsWith("INTERCHANGE AMOUNT")
                || t.startsWith("REIMBURSEMENT FEE CREDITS")
                || t.startsWith("REIMBURSEMENT FEE DEBITS");
    }

    private String next(ListIterator<String> it) { return it.hasNext() ? it.next() : null; }
    private String prev(ListIterator<String> it) { return it.hasPrevious() ? it.previous() : null; }
    private boolean startBlk(String l) { return l.contains("REPORT ID:"); }
    private boolean endBlk(String l)   {
        return l.contains("*** END OF") || l.contains("***  END OF") || l.contains("*** NO DATA");
    }
    private void skipEnd(ListIterator<String> it) {
        while (it.hasNext()) {
            String l = next(it);
            if (l == null) continue;
            if (endBlk(l))  break;
            if (startBlk(l)) { prev(it); break; }
        }
    }
    private String repId(String l) {
        Matcher m = REPORT_ID_RE.matcher(l); return m.find() ? m.group(1).trim() : null;
    }
    private String af(String l, String mk) {
        int i = l.indexOf(mk); return i < 0 ? "" : l.substring(i + mk.length());
    }
    private String inlineDate(String l, String mk) {
        int i = l.indexOf(mk); if (i < 0) return "-";
        String[] t = l.substring(i + mk.length()).trim().split("\\s+");
        return t.length > 0 ? t[0].trim() : "-";
    }
    private String firstTok(String s) {
        if (s == null || s.isBlank()) return "-";
        return s.trim().split("\\s+")[0];
    }
    private List<String> allAmts(String tx) {
        List<String> r = new ArrayList<>();
        Matcher m = AMT_RE.matcher(tx);
        while (m.find()) r.add(m.group(1));
        return r;
    }
    private Long extractCount120(String l) {
        String[] p = l.trim().split("\\s{2,}");
        if (p.length >= 2) try { return Long.parseLong(p[1].trim().replace(",", "")); }
        catch (NumberFormatException ignored) {}
        return null;
    }

    /**
     * Robust count extractor for VSS-120 detail lines that may have a
     * rate-table-id (e.g. "A1291") between the label and the count.
     *
     * Strategy: locate the first decimal amount on the line, then scan the text
     * before it for the LAST bare integer (no decimal point). Integers may
     * include thousands-separator commas, e.g. "1,686".
     *
     * Examples:
     *   "TOTAL PURCHASE                       9            11,226.58DB"     → 9
     *   "TOTAL PURCHASE                   1,686            3,859,459.41DB"  → 1686
     *   "DISPUTE FIN              A1291      4              508.10CR"      → 4
     *   "DISPUTE FIN  RVRSL       A1291      2            2,200.00DB"      → 2
     *
     * Returns null if no integer can be found before the first decimal amount.
     */
    private Long extractCountBeforeAmount(String l) {
        if (l == null) return null;
        // First decimal amount marks the start of the numeric columns
        Matcher am = AMT_RE.matcher(l);
        if (!am.find()) return null;
        String head = l.substring(0, am.start());
        // Match all integer tokens (digits + optional commas) NOT followed by a decimal point
        Matcher im = Pattern.compile("(?<![\\d.,])(\\d[\\d,]*)(?![\\d,]*\\.)").matcher(head);
        Long last = null;
        while (im.find()) {
            try { last = Long.parseLong(im.group(1).replace(",", "")); }
            catch (NumberFormatException ignored) {}
        }
        return last;
    }
    private BigDecimal parseAmt(String r) {
        if (r == null || r.isBlank()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(r.trim().replace(",","").replace("CR","").replace("DB",""));
        } catch (NumberFormatException e) {
            log.warn("[VssReportReader] Cannot parse amount '{}'", r);
            return BigDecimal.ZERO;
        }
    }
    private Long parseLong(String r) {
        if (r == null || r.isBlank()) return null;
        try { return Long.parseLong(r.trim().replace(",", "")); }
        catch (NumberFormatException e) { return null; }
    }
    private Date parseDate(String r) {
        if (r == null || r.isBlank() || r.equals("-")) return null;
        try { return new SimpleDateFormat("ddMMMyy", Locale.ENGLISH).parse(r.trim()); }
        catch (Exception e) { log.warn("[VssReportReader] Cannot parse date '{}'", r); return null; }
    }
}