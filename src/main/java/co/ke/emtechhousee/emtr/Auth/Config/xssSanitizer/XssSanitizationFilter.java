//package co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer;
//
//import jakarta.servlet.FilterChain;
//import jakarta.servlet.ServletException;
//import jakarta.servlet.http.HttpServletRequest;
//import jakarta.servlet.http.HttpServletRequestWrapper;
//import jakarta.servlet.http.HttpServletResponse;
//import org.owasp.html.HtmlPolicyBuilder;
//import org.owasp.html.PolicyFactory;
//import org.springframework.stereotype.Component;
//import org.springframework.web.filter.OncePerRequestFilter;
//
//import java.io.IOException;
//import java.util.Arrays;
//
//@Component
//public class XssSanitizationFilter extends OncePerRequestFilter {
//
//    private static final PolicyFactory POLICY = new HtmlPolicyBuilder().toFactory();
//
//    @Override
//    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
//        // wrap the request
//        XssRequestWrapper wrapped = new XssRequestWrapper(request);
//        filterChain.doFilter(wrapped, response);
//    }
//
//    private static class XssRequestWrapper extends HttpServletRequestWrapper {
//        public XssRequestWrapper(HttpServletRequest request) {
//            super(request);
//        }
//
//        @Override
//        public String getParameter(String name) {
//            String raw = super.getParameter(name);
//            return sanitize(raw);
//        }
//
//        @Override
//        public String[] getParameterValues(String name) {
//            String[] rawValues = super.getParameterValues(name);
//            if (rawValues == null) return null;
//            return Arrays.stream(rawValues).map(this::sanitize).toArray(String[]::new);
//        }
//
//        private String sanitize(String raw) {
//            if (raw == null || raw.trim().isEmpty()) return raw;
//            return POLICY.sanitize(raw);
//        }
//    }
//}
