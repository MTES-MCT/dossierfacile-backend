package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Turns an API Particulier error answer into one log-safe line, such as
 * {@code status=404 code=25003 title="..." detail="..." source="..."}.
 * <p>
 * Only listed fields are written, never the body itself. From the error envelope
 * {@code {"errors":[{"code","title","detail","source"}]}} it keeps code, title, detail and the source parameter or
 * pointer. Free text goes through {@link #mask(String)}. A JSON body without that envelope is reduced to its
 * top-level keys. A body that is not JSON (a gateway HTML page) is reduced to its content type, its length and a
 * masked excerpt, because the request carries no personal data a gateway could echo.
 */
final class ApiParticulierErrorDescriber {

    static final int EXCERPT_LENGTH = 200;
    private static final int MAX_ERRORS = 5;
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]*[\\w-]");
    private static final Pattern LONG_NUMBER = Pattern.compile("\\d{5,}");
    private static final Pattern ERROR_CODE = Pattern.compile("[\\w-]{1,20}");

    private ApiParticulierErrorDescriber() {}

    static String describe(int status, String contentType, String body, ObjectMapper objectMapper) {
        StringBuilder line = new StringBuilder("status=").append(status);
        JsonNode root = readJson(body, objectMapper);
        if (root == null) {
            appendQuoted(line, "contentType", contentType);
            line.append(" length=").append(body == null ? 0 : body.length());
            appendQuoted(line, "excerpt", StringUtils.abbreviate(body, EXCERPT_LENGTH));
            return line.toString();
        }
        JsonNode errors = root.path("errors");
        if (!errors.isArray() || errors.isEmpty()) {
            List<String> keys = new ArrayList<>();
            root.fieldNames().forEachRemaining(keys::add);
            line.append(" keys=").append(keys);
            return line.toString();
        }
        line.append(" errorCount=").append(errors.size());
        for (int i = 0; i < Math.min(errors.size(), MAX_ERRORS); i++) {
            JsonNode error = errors.get(i);
            String code = error.path("code").asText(null);
            // A code is a short identifier (25003). Anything else goes through mask() like free text.
            if (code != null && ERROR_CODE.matcher(code).matches()) {
                line.append(" code=").append(code);
            } else {
                appendQuoted(line, "code", code);
            }
            appendQuoted(line, "title", error.path("title").asText(null));
            appendQuoted(line, "detail", error.path("detail").asText(null));
            JsonNode source = error.path("source");
            appendQuoted(line, "source", source.path("parameter").asText(source.path("pointer").asText(null)));
        }
        return line.toString();
    }

    /** Hides email addresses and runs of five digits or more, which could be identifiers. */
    static String mask(String text) {
        String masked = EMAIL.matcher(text).replaceAll("[email]");
        return LONG_NUMBER.matcher(masked).replaceAll("[number]");
    }

    private static JsonNode readJson(String body, ObjectMapper objectMapper) {
        if (StringUtils.isBlank(body)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            return root != null && root.isObject() ? root : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static void appendQuoted(StringBuilder line, String name, String value) {
        if (StringUtils.isEmpty(value)) {
            return;
        }
        // One log line per failure. Line breaks are flattened and double quotes stay the value delimiters.
        String flat = mask(value).replaceAll("[\\r\\n\\t]+", " ").replace('"', '\'');
        line.append(' ').append(name).append("=\"").append(flat).append('"');
    }
}
