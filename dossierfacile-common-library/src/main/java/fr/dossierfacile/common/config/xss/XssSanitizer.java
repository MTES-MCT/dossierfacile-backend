package fr.dossierfacile.common.config.xss;

import org.jsoup.Jsoup;
import org.jsoup.parser.Parser;
import org.jsoup.safety.Safelist;

import java.util.stream.Collectors;

public class XssSanitizer {

    private XssSanitizer() {
        // Private constructor for utility class
    }

    private static final Safelist HTML_SAFELIST = new Safelist()
            .addTags("b", "i", "em", "strong", "a", "p", "ul", "li", "br", "span", "hr")
            .addAttributes(":all", "class", "style")
            .addAttributes("a", "href", "target", "rel")
            .addProtocols("a", "href", "ftp", "http", "https", "mailto")
            .preserveRelativeLinks(true);

    public static String sanitize(String value) {
        if (value == null) {
            return null;
        }
        String unescaped = Parser.unescapeEntities(value, false);
        String clean = Jsoup.clean(unescaped, Safelist.none());
        return clean.replace("&amp;", "&")
                .replace("&#39;", "'")
                .replace("&quot;", "\"")
                .replace("&apos;", "'");
    }

    // Same cleaning as sanitize, line by line: Jsoup would otherwise turn every line break into a space
    public static String sanitizeKeepingLineBreaks(String value) {
        if (value == null) {
            return null;
        }
        return value.lines().map(XssSanitizer::sanitize).collect(Collectors.joining("\n")).strip();
    }

    public static String cleanHtml(String value) {
        if (value == null) {
            return null;
        }
        return Jsoup.clean(value, HTML_SAFELIST);
    }
}
