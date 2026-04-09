package co.ke.emtechhousee.emtr;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SmsRegexTest {

    private static final Pattern TX_LINE_PATTERN = Pattern.compile(
            "^\\s{1,4}(\\d{2})\\s+(\\d{2}\\w{3})\\s+(\\d{2}:\\d{2}:\\d{2})\\s+" +
            "([\\d]+)\\s+" +
            "(\\d{12})\\s+" +
            "(\\d+)\\s+" +
            "(\\d+)\\s+" +
            "(\\d{4})\\s+(\\d{6})\\s+(\\d{3})\\s+" +
            "(\\d{2})\\s+(\\d{2})\\s+" +
            "([\\d,]+\\.\\d{2})\\s+(\\w{3})\\s+" +
            "([\\d,]+\\.\\d{2}(?:CR|DB)?)\\s*$"
    );

    public static void main(String[] args) {
        String[] testLines = {
            "  01 03MAR 11:21:21 4840709723643856    606211000660 000660 484070      0200 300000 051      00  00          0.00 KES         0.00   ",
            "  02 03MAR 11:38:49 4621810001848483    606211000966 000966 462181      0200 010000 051      02  00     21,400.00 KES       165.83CR ",
            "  01 03MAR 11:13:05 4875125000077368364 606211002527 002527 487512      0200 012000 051      02  00     10,400.00 KES        80.59CR ",
            "  04 03MAR 12:49:41 4342562408865051    606212000528 000528 770062      0200 010000 901      02  00     40,400.00 KES       313.06CR "
        };

        for (String line : testLines) {
            Matcher m = TX_LINE_PATTERN.matcher(line);
            if (m.find()) {
                System.out.println("MATCH: batch=" + m.group(1) + " card=" + m.group(4) +
                        " ref=" + m.group(5) + " tran=" + m.group(8) +
                        " proc=" + m.group(9) + " ent=" + m.group(10) +
                        " cn=" + m.group(11) + " stp=" + m.group(12) +
                        " txAmt=" + m.group(13) + " cur=" + m.group(14) +
                        " settlAmt=" + m.group(15));
            } else {
                System.out.println("NO MATCH: [" + line + "]");
            }
        }
    }
}

