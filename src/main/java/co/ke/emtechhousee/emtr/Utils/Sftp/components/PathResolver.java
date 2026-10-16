package co.ke.emtechhousee.emtr.Utils.Sftp.components;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


@Slf4j
@Component
public class PathResolver {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\{([^}]+)}");

    public String resolve(String pathTemplate, Date date, FileConfig fileConfig) {
        if (pathTemplate == null || pathTemplate.isBlank()) {
            return pathTemplate;
        }

        Matcher matcher = TOKEN_PATTERN.matcher(pathTemplate);
        StringBuffer sb = new StringBuffer();

        while (matcher.find()) {
            String token = matcher.group(1); // content inside { }
            String replacement = resolveToken(token, date, fileConfig);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }

        matcher.appendTail(sb);
        String resolved = sb.toString();

        log.debug("Resolved path: [{}] → [{}]", pathTemplate, resolved);
        return resolved;
    }

    public boolean hasPlaceholders(String pathTemplate) {
        if (pathTemplate == null) return false;
        return TOKEN_PATTERN.matcher(pathTemplate).find();
    }
    
    public String staticPrefix(String pathTemplate) {
        if (pathTemplate == null) return null;
        int firstBrace = pathTemplate.indexOf('{');
        if (firstBrace == -1) return pathTemplate; // no placeholders at all
        String prefix = pathTemplate.substring(0, firstBrace);
        // trim trailing separator so we get a valid directory path
        return prefix.replaceAll("[/\\\\]+$", "");
    }


    private String resolveToken(String token, Date date, FileConfig fileConfig) {
        String[] parts = token.split(":", 3);

        if (parts.length == 0) {
            log.warn("Empty token encountered, leaving as-is: {{}}", token);
            return "{" + token + "}";
        }

        String type = parts[0].trim().toLowerCase();

        switch (type) {
            case "date": {
                String format = parts.length > 1 ? parts[1].trim() : "yyyyMMdd";
                String formatted = formatDate(date, format);

                if (parts.length == 3) {
                    formatted += resolveSessionSuffix(parts[2], fileConfig);
                }
                return formatted;
            }

            case "month": {
                String format = parts.length > 1 ? parts[1].trim() : "MMMM";
                return formatDate(date, format);
            }

            case "year": {
                String format = parts.length > 1 ? parts[1].trim() : "yyyy";
                return formatDate(date, format);
            }

            default: {
                log.warn("Unknown placeholder type '{}', leaving token as-is", type);
                return "{" + token + "}";
            }
        }
    }

    private String resolveSessionSuffix(String sessionSegment, FileConfig fileConfig) {
        String upper = sessionSegment.toUpperCase();
        int idx = upper.indexOf("SESSION");

        if (idx == -1) {
            log.warn("Third segment '{}' does not contain SESSION keyword, treating as literal", sessionSegment);
            return sessionSegment;
        }

        String separator = sessionSegment.substring(0, idx); // e.g. "_" or ""
        String sessionName = resolveSessionName(fileConfig);
        return separator + sessionName;
    }

    private String resolveSessionName(FileConfig fileConfig) {
        if (fileConfig == null) {
            log.warn("FileConfig is null while resolving SESSION placeholder");
            return "UNKNOWN_SESSION";
        }
        ModuleSession session = fileConfig.getSession();
        if (session == null) {
            log.warn("FileConfig id={} has no linked ModuleSession but path requires SESSION", fileConfig.getId());
            return "UNKNOWN_SESSION";
        }
        String name = session.getSessionName();
        if (name == null || name.isBlank()) {
            log.warn("ModuleSession id={} has a blank sessionName", session.getId());
            return "UNKNOWN_SESSION";
        }
        return name;
    }

    private String formatDate(Date date, String format) {
        if (date == null) {
            log.warn("Date is null while resolving placeholder with format '{}'", format);
            return "";
        }
        try {
            return new SimpleDateFormat(format).format(date);
        } catch (IllegalArgumentException e) {
            log.error("Invalid date format pattern '{}': {}", format, e.getMessage());
            return "";
        }
    }
}