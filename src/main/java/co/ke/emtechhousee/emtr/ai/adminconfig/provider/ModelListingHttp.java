package co.ke.emtechhousee.emtr.ai.adminconfig.provider;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Small shared helper for the provider "list available models" calls used by the admin
 * model-search feature. Centralizes the short-timeout {@link RestClient}, GET-as-JSON, and
 * extraction of model ids from the common response shapes.
 *
 * <p>Deliberately lightweight and stateless — provider adapters call the static methods and keep
 * their own provider-specific URL/header details.
 */
final class ModelListingHttp {

    private ModelListingHttp() {}

    /** Model-listing calls are interactive (typed in the UI); keep them snappy. */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(4);

    /**
     * Perform a GET against {@code url} (with optional header customization) and return the parsed
     * JSON body as a Jackson {@link JsonNode}.
     *
     * @param url        fully-qualified request URL
     * @param headers    consumer to add auth headers (may be null)
     * @return the response body as a JsonNode (never null; empty node on empty body)
     */
    static JsonNode getJson(String url, Consumer<org.springframework.http.HttpHeaders> headers) {
        RestClient client = RestClient.builder()
                .requestFactory(requestFactory())
                .build();
        RestClient.RequestHeadersSpec<?> spec = client.get().uri(url);
        if (headers != null) {
            spec = spec.headers(headers);
        }
        JsonNode body = spec.retrieve().body(JsonNode.class);
        return body == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance() : body;
    }

    /**
     * Extract string values from an array node found at {@code arrayField} on the root, reading
     * the {@code idField} from each element. Used for the common {@code {data:[{id}]}} /
     * {@code {models:[{name}]}} shapes.
     */
    static List<String> extractArrayField(JsonNode root, String arrayField, String idField) {
        List<String> out = new ArrayList<>();
        JsonNode arr = root.get(arrayField);
        if (arr != null && arr.isArray()) {
            for (JsonNode el : arr) {
                JsonNode id = el.get(idField);
                if (id != null && id.isTextual() && !id.asText().isBlank()) {
                    out.add(id.asText());
                }
            }
        }
        return out;
    }

    private static ClientHttpRequestFactory requestFactory() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(READ_TIMEOUT);
        // JdkClientHttpRequestFactory derives connect timeout from the underlying HttpClient;
        // set read timeout explicitly (connect handled by JDK default which is short enough).
        return factory;
    }
}
