package co.ke.emtechhousee.emtr.CustomerExceptions;

public class InvalidFileException extends Exception{
    public InvalidFileException(String message){
        super(message + "'s data is corrupted");
    }
}
