package co.ke.emtechhousee.emtr.Utils.SFTP.strategy;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class SourceHandlerFactory {
    private final Map<String, SourceHandler> handlers;

    public SourceHandlerFactory(Map<String, SourceHandler> handlers) {
        this.handlers = handlers;
    }

    public SourceHandler getHandler(String type) {
        if (!handlers.containsKey(type)) {
            throw new IllegalArgumentException("Unsupported source type: " + type);
        }
        return handlers.get(type);
    }
}
