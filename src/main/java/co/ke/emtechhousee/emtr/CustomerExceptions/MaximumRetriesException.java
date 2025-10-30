package co.ke.emtechhousee.emtr.CustomerExceptions;

public class MaximumRetriesException extends Exception {
    public MaximumRetriesException(){
        super("Maximum retries reached. Kindly retry again later");
    }
}
