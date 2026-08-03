package co.ke.emtechhousee.emtr.Utils;

public class StringHelper {
    public static String appendFileNameToPath(String path, String fileName) {
        path = path.trim();
        fileName = fileName.trim();
        path = path.endsWith("/") || path.endsWith("\\") ? path: path+"/";
        fileName = fileName.startsWith("/") || fileName.startsWith("\\") ? fileName.substring(1): fileName;

        return path+fileName;
    }
}
