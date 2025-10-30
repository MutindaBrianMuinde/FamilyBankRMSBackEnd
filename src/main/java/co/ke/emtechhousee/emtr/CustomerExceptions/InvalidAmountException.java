package co.ke.emtechhousee.emtr.CustomerExceptions;

public class InvalidAmountException extends Exception{
    public InvalidAmountException(){
        super("Invalid amount encountered. Ensure the file is valid.");
    }
}
