package co.ke.emtechhousee.emtr.Utils;

import org.apache.catalina.connector.Connector;
import org.apache.coyote.ProtocolHandler;
import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
        configurer
                .favorParameter(false)
                .ignoreAcceptHeader(false)
                .defaultContentType(MediaType.APPLICATION_JSON)
                .mediaType("json", MediaType.APPLICATION_JSON)
                .mediaType("xml", MediaType.APPLICATION_XML);
    }

    /**
     * Customize Tomcat to allow more file parts in multipart uploads.
     * Tomcat 10.1.25+ introduced a fileCountMax limit (default=1) for security.
     * We increase it to allow bulk document uploads.
     */
    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> multipartTomcatCustomizer() {
        return factory -> factory.addConnectorCustomizers(connector -> {
            ProtocolHandler handler = connector.getProtocolHandler();
            if (handler instanceof AbstractHttp11Protocol<?> protocol) {
                // Set max parts to 200 (100 files + 100 form fields for docTypes)
                // This is accessed via reflection since it's a newer Tomcat property
                try {
                    var method = protocol.getClass().getMethod("setMaxPartCount", int.class);
                    method.invoke(protocol, 200);
                } catch (NoSuchMethodException e) {
                    // Older Tomcat version, try alternative
                    try {
                        connector.setProperty("maxPartCount", "200");
                    } catch (Exception ignored) {}
                } catch (Exception e) {
                    // Log and continue - bulk uploads may fail
                    System.err.println("Could not set Tomcat maxPartCount: " + e.getMessage());
                }
            }
        });
    }
}