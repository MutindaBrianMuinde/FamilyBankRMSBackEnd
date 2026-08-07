package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.interfaces;

import java.util.Date;

public interface GFRConfig {
    Long getGpcId();

    Date getCreatedAt();

    String getCreatedBy();

    String getMgtType();

    String getReconType();

    String getAmountFormat();

    String getDelimiter();

    String getFileType();

    int getSheetIndex();

    int getSkipLines();

    int getTotalColumns();

    String getGlConfig();

    String getFileName();

    String getFileExtension();

    String getSourceType();
}
