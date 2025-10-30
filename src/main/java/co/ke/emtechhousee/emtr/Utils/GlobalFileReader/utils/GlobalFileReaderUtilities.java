package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;


import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileDateFormatException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;

@Slf4j
@Service
@RequiredArgsConstructor
public class GlobalFileReaderUtilities {

    /**
     * Format Transaction File date Value and transaction Dates, format yyyy-MM-dd
     *
     * @return Date
     */
    public Date formatTransactionDate(String dateStr, String dateFormat) {
        SimpleDateFormat inputSdf = new SimpleDateFormat(dateFormat);
        SimpleDateFormat outputSdf = new SimpleDateFormat("yyyy-MM-dd");

        Date date = null;
        try {
            date = inputSdf.parse(dateStr);
            String formatedDateString = outputSdf.format(date);
            return outputSdf.parse(formatedDateString);
        } catch (ParseException ex) {
            log.error("Corrupted or Invalid transaction date {}", dateStr);
            throw new FileDateFormatException("Corrupted or Invalid transaction date ");
        }
    }

    /**
     * Change array size i.e. number of columns. Maintain that they are equal throughout
     *
     * @return String[] size
     */
    public String[] resizeArray(String[] oldArray, int newArraySize) {
        if (oldArray.length < newArraySize) {
            String[] newValues = new String[newArraySize];
            System.arraycopy(oldArray, 0, newValues, 0, oldArray.length);
            oldArray = newValues;
        }
        for (int i = 0; i < oldArray.length; i++) {
            if (oldArray[i] == null) {
                oldArray[i] = "";
            }
        }
        return oldArray;
    }
}
