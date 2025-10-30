package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig;


import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.FilePropertyLists.*;

import java.util.HashMap;

public class AllFileConfigs {
    public static HashMap<String, FileConfig> getAllFileConfigs() {
        HashMap<String, FileConfig> allFileConfigs = new HashMap<>();
        allFileConfigs.putAll(B2CFileConfigs.getFiles());
        return allFileConfigs;
    }
}
