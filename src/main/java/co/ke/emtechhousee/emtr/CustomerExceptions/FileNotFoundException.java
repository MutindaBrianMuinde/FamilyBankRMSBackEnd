package co.ke.emtechhousee.emtr.CustomerExceptions;

public class FileNotFoundException extends Exception{
    public FileNotFoundException(String filename){
        super(filename + " file for the specified date is missing or incorrectly named.");
    }
}
