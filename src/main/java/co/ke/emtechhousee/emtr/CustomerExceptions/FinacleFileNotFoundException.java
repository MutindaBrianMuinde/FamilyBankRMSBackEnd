package co.ke.emtechhousee.emtr.CustomerExceptions;

public class FinacleFileNotFoundException extends Exception{
    public FinacleFileNotFoundException(){
        super("No finacle file found for the selected date");
    }
}
