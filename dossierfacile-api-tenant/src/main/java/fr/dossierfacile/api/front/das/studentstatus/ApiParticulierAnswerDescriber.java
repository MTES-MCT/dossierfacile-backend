package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Describes every HTTP 200 answer of API Particulier in one log-safe line, to spot unusual answers in ELK:
 * {@code API Particulier answer status=200 shapeHash=... shape=[...] sizes=[...] admissions=[...]}.
 * <p>
 * The shape lists the field paths and their JSON types, never their values. Array items share the path suffix
 * {@code []}. Field names go through {@link ApiParticulierErrorDescriber#mask(String)} in case a key carries an
 * identifier. {@code shapeHash} hashes the paths and types only, so grouping by it in Kibana puts answers of the same
 * form together, whatever the values and the number of admissions. Rare hashes are the edge cases.
 * <p>
 * Only the admission dates and the regime code are written as values. The identity, the establishment and the commune
 * never are.
 */
final class ApiParticulierAnswerDescriber {

    static final String PREFIX = "API Particulier answer status=200";
    static final int MAX_PATHS = 50;
    static final int MAX_ADMISSIONS = 10;
    // Dates and codes in any format are kept, so a format change shows. Anything longer or with other characters is not.
    private static final Pattern PLAIN_VALUE = Pattern.compile("[0-9A-Za-z:.+/ -]{1,32}");

    private ApiParticulierAnswerDescriber() {}

    static String describe(JsonNode root) {
        Map<String, TreeSet<String>> types = new LinkedHashMap<>();
        Map<String, List<Integer>> sizes = new LinkedHashMap<>();
        collect(root, "", types, sizes);

        List<String> shape = new ArrayList<>();
        types.forEach((path, pathTypes) -> shape.add(path + ":" + String.join("|", pathTypes)));

        StringBuilder line = new StringBuilder(PREFIX)
                .append(" shapeHash=").append(hash(String.join(",", shape)))
                .append(" shape=").append(shape.subList(0, Math.min(shape.size(), MAX_PATHS)));
        if (shape.size() > MAX_PATHS) {
            line.append(" truncatedPaths=").append(shape.size() - MAX_PATHS);
        }
        List<String> sizeEntries = new ArrayList<>();
        sizes.forEach((path, pathSizes) -> sizeEntries.add(path + ":" + StringUtils.join(pathSizes, "/")));
        line.append(" sizes=").append(sizeEntries.subList(0, Math.min(sizeEntries.size(), MAX_PATHS)));
        line.append(" admissions=").append(admissionValues(root));
        return line.toString();
    }

    /** A 200 body that is not JSON. No excerpt, because it may be a JSON answer cut in the middle of the tenant's data. */
    static String describeUnreadable(String contentType, String body) {
        StringBuilder line = new StringBuilder(PREFIX).append(" unreadable=true");
        if (StringUtils.isNotEmpty(contentType)) {
            line.append(" contentType=\"").append(ApiParticulierErrorDescriber.mask(contentType)).append('"');
        }
        return line.append(" length=").append(body == null ? 0 : body.length()).toString();
    }

    private static void collect(JsonNode node, String path, Map<String, TreeSet<String>> types, Map<String, List<Integer>> sizes) {
        String key = path.isEmpty() ? "$" : path;
        if (!path.isEmpty() || !node.isObject()) {
            types.computeIfAbsent(key, k -> new TreeSet<>()).add(node.getNodeType().name().toLowerCase());
        }
        if (node.isObject()) {
            node.fieldNames().forEachRemaining(name -> {
                String childPath = (path.isEmpty() ? "" : path + ".") + ApiParticulierErrorDescriber.mask(name);
                collect(node.get(name), childPath, types, sizes);
            });
        } else if (node.isArray()) {
            sizes.computeIfAbsent(key, k -> new ArrayList<>()).add(node.size());
            for (JsonNode item : node) {
                collect(item, path + "[]", types, sizes);
            }
        }
    }

    private static List<String> admissionValues(JsonNode root) {
        List<String> values = new ArrayList<>();
        for (JsonNode admission : root.path("data").path("admissions")) {
            if (values.size() == MAX_ADMISSIONS) {
                break;
            }
            values.add("{start=" + plain(admission.path("date_debut"))
                    + " end=" + plain(admission.path("date_fin"))
                    + " regime=" + plain(admission.path("regime_formation").path("code")) + "}");
        }
        return values;
    }

    private static String plain(JsonNode value) {
        if (value.isMissingNode()) {
            return "-";
        }
        if (value.isNull()) {
            return "null";
        }
        String text = value.isValueNode() ? value.asText() : value.getNodeType().name().toLowerCase();
        return PLAIN_VALUE.matcher(text).matches() ? text : "[masked]";
    }

    private static String hash(String shape) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(shape.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 4);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
