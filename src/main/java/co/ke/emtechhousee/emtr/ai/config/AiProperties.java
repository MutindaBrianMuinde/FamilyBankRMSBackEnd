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
    private Kb kb = new Kb();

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

    /**
     * Knowledge-base file storage. {@code storageDir} is an absolute path on a persistent
     * volume <em>outside</em> the repo/deployment artifact, where uploaded source documents
     * are kept so the corpus can be re-ingested without user re-upload.
     */
    @Getter
    @Setter
    public static class Kb {
        private String storageDir;
    }
}
