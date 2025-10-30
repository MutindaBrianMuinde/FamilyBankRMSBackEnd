package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.FilePropertyLists;

import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.FileConfig;

import java.util.HashMap;

public class B2CFileConfigs {
    public static HashMap<String, FileConfig> getFiles() {
        HashMap<String, FileConfig> files = new HashMap<>();

        //B2C
        files.put("B2C_UGANDA_MTN_FINACLE", new FileConfig("B2C_MTN_FINACLE_MTECH_" ,"B2C_UGANDA_MTN", "FINACLE", ".txt", "yyyyMMdd","/app/CoronaTargetFiles/UG/B2C_MTN/", "resources/B2C-UG/"));
        return files;
    }
}
