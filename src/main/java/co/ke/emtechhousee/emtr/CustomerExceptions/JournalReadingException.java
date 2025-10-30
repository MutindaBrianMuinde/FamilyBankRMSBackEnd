package co.ke.emtechhousee.emtr.CustomerExceptions;

public class JournalReadingException extends Exception{
    public JournalReadingException(){
        super("Failed to read journals for the selected date");
    }
}
