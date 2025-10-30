package co.ke.emtechhousee.emtr.CustomerExceptions;

public class InvalidDateException extends Exception{
    public InvalidDateException(){
        super("Invalid date encountered. Please ensure the file is valid.");
    }
}
