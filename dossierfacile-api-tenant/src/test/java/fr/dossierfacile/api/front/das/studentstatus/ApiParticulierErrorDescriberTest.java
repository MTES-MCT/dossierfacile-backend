package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ApiParticulierErrorDescriberTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String describe(int status, String contentType, String body) {
        return ApiParticulierErrorDescriber.describe(status, contentType, body, objectMapper);
    }

    @Test
    void keepsOnlyTheListedEnvelopeFields() {
        String line = describe(401, "application/json", """
                {"errors":[{"code":"51502","title":"Accès non autorisé","detail":"Le jeton est expiré.",
                "source":{"pointer":"/headers/Authorization"},"meta":{"token":"secret-token"}}],"trace":"secret-trace"}""");

        assertThat(line).isEqualTo("status=401 errorCount=1 code=51502 title=\"Accès non autorisé\" "
                + "detail=\"Le jeton est expiré.\" source=\"/headers/Authorization\"");
    }

    @Test
    void masksEmailsAndLongNumbersInFreeText() {
        String line = describe(422, "application/json", """
                {"errors":[{"code":"25001","title":"Erreur","detail":"Compte jean.martin@example.org, INE 123456789AB, né en 2004"}]}""");

        assertThat(line).contains("code=25001")
                .contains("detail=\"Compte [email], INE [number]AB, né en 2004\"")
                .doesNotContain("jean.martin").doesNotContain("123456789");
    }

    @Test
    void codeThatIsNotAnIdentifierIsTreatedAsFreeText() {
        assertThat(describe(400, null, "{\"errors\":[{\"code\":\"see jean@example.org\"}]}"))
                .isEqualTo("status=400 errorCount=1 code=\"see [email]\"");
    }

    @Test
    void jsonWithoutTheEnvelopeIsReducedToItsKeys() {
        assertThat(describe(500, "application/json", "{\"message\":\"Jean Martin\",\"data\":{\"nom\":\"Martin\"}}"))
                .isEqualTo("status=500 keys=[message, data]");
    }

    @Test
    void nonJsonBodyGivesTypeLengthAndAFlatExcerpt() {
        String body = "<html>\n<body>Bad \"gateway\"</body>\n</html>" + "x".repeat(300);

        String line = describe(502, "text/html", body);

        assertThat(line).startsWith("status=502 contentType=\"text/html\" length=" + body.length() + " excerpt=\"<html> <body>Bad 'gateway'")
                .doesNotContain("\n");
        assertThat(line.substring(line.indexOf("excerpt="))).hasSizeLessThan(ApiParticulierErrorDescriber.EXCERPT_LENGTH + 15);
    }

    @Test
    void emptyBody() {
        assertThat(describe(503, null, "")).isEqualTo("status=503 length=0");
    }

    @Test
    void keepsAtMostFiveErrors() {
        String body = "{\"errors\":[" + "{\"code\":\"1\"},".repeat(6) + "{\"code\":\"2\"}]}";

        String line = describe(400, "application/json", body);

        assertThat(line).startsWith("status=400 errorCount=7");
        assertThat(line.split(" code=")).hasSize(6);
    }
}
