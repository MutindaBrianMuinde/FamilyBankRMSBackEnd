package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.nostro;

import java.math.BigDecimal;

public record NostroStmtFileReaderResult(boolean isLastFile,
                                         boolean isFirstFile,
                                         Long glId,
                                         BigDecimal opBal,
                                         BigDecimal clBal) {
}
