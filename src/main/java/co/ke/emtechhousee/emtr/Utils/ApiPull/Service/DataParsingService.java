package co.ke.emtechhousee.emtr.Utils.ApiPull.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;

@Service
@Slf4j
public class DataParsingService {
    private final ObjectMapper objectMapper = new ObjectMapper();

    // Placeholder for full parsing. For now, it just counts records.
    public int countRecords(byte[] data, String configuredExtension) {
        if (data == null || data.length == 0) return 0;

        try {
            String lowerExtension = configuredExtension.toLowerCase();
            switch (lowerExtension) {
                case "json":
                    JsonNode rootNode = objectMapper.readTree(data);
                    if (rootNode.isArray()) return rootNode.size();
                    if (rootNode.has("data") && rootNode.get("data").isArray()) return rootNode.get("data").size();
                    return rootNode.isObject() && !rootNode.isEmpty() ? 1 : 0;
                case "csv":
                    String content = new String(data, StandardCharsets.UTF_8);
                    String[] lines = content.split("\r\n|\n");
                    int nonEmptyLines = 0;
                    for (String line : lines) {
                        if (!line.trim().isEmpty()) nonEmptyLines++;
                    }
                    return Math.max(0, nonEmptyLines - 1); // Exclude header
                case "xml":
                    String xmlContent = new String(data, StandardCharsets.UTF_8);
                    return (xmlContent.split("<transaction>", -1).length - 1);
                default:
                    log.warn("Unable to count records for unrecognized extension: {}", configuredExtension);
                    return 0;
            }
        } catch (Exception e) {
            log.error("Failed to parse data with configured extension '{}': {}", configuredExtension, e.getMessage());
            return 0;
        }
    }
}