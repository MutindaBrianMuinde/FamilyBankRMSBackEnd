package co.ke.emtechhousee.emtr.Utils.SFTP.Strategy;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;

public interface SourceHandler {
    void process(SourceLocation location, String fileName);
}
