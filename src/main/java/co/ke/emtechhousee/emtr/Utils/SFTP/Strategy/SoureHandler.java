package co.ke.emtechhousee.emtr.Utils.SFTP.Strategy;

public interface SoureHandler {
    void process(SourceLocation location, String fileName);
}
