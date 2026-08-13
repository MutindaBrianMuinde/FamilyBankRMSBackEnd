package co.ke.emtechhousee.emtr.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai")
@Getter
@Setter
public class AiProperties {

    private Embedding embedding = new Embedding();
    private Chat chat = new Chat();

    @Getter
    @Setter
    public static class Embedding {
        private String provider;
        private String model;
        private int dimension;
    }

    @Getter
    @Setter
    public static class Chat {
        private String provider;
        private String model;
    }
}
