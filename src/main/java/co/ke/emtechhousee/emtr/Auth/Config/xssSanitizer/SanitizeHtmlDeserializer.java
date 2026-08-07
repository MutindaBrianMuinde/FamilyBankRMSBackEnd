package co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

import java.io.IOException;

public class SanitizeHtmlDeserializer extends JsonDeserializer<String> {
    private static final PolicyFactory POLICY = new HtmlPolicyBuilder().toFactory();

    @Override
    public String deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        String raw = p.getValueAsString();
        if (raw == null || raw.trim().isEmpty()) return raw;
        return POLICY.sanitize(raw);
    }
}
