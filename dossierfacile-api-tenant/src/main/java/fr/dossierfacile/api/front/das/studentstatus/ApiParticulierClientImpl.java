package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import fr.dossierfacile.common.model.das.DasStudentStatusData.Admission;
import fr.dossierfacile.common.model.das.DasStudentStatusData.Identity;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * HTTP client for the API Particulier "statut étudiant" endpoint, FranceConnect mode.
 * Modelled on {@code AdemeApiServiceImpl}: Java HttpClient + Jackson, package-private constructor for tests.
 */
@Slf4j
@Service
public class ApiParticulierClientImpl implements ApiParticulierClient {

    static final String STUDENT_STATUS_PATH = "/v3/mesri/statut_etudiant/france_connect";
    // The only 404 that means the MESR does not know the student
    static final String STUDENT_NOT_FOUND_CODE = "25003";

    @Value("${api-particulier.base-url:}")
    private String baseUrl;
    @Value("${api-particulier.recipient-siret:}")
    private String recipientSiret;
    @Value("${api-particulier.timeout-seconds:15}")
    private long timeoutSeconds;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    ApiParticulierClientImpl(String baseUrl, String recipientSiret, long timeoutSeconds, HttpClient httpClient, ObjectMapper objectMapper) {
        this.baseUrl = baseUrl;
        this.recipientSiret = recipientSiret;
        this.timeoutSeconds = timeoutSeconds;
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    @Autowired
    ApiParticulierClientImpl(HttpClient httpClient, ObjectMapper objectMapper) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public ApiParticulierAnswer fetchDasStudentStatus(String franceConnectAccessToken) {
        if (StringUtils.isBlank(baseUrl) || StringUtils.isBlank(recipientSiret)) {
            throw new ApiParticulierException("API Particulier is not configured (api-particulier.base-url / recipient-siret)");
        }
        String sourceUrl = baseUrl + STUDENT_STATUS_PATH;
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(sourceUrl + "?recipient=" + recipientSiret))
                .header("Authorization", "Bearer " + franceConnectAccessToken)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .GET()
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            log.warn("API Particulier did not answer within {} s", timeoutSeconds);
            throw new DasStudentStatusTimeoutException("API Particulier did not answer within " + timeoutSeconds + " s");
        } catch (IOException e) {
            log.error("API Particulier network error: {}", e.getMessage());
            throw new ApiParticulierException("API Particulier unreachable: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiParticulierException("Interrupted while calling API Particulier");
        }

        int status = response.statusCode();
        String body = response.body();
        String contentType = response.headers().firstValue("Content-Type").orElse(null);
        if (status == 200) {
            return parse(body, sourceUrl, contentType);
        }
        // The caller logs this message with the tenant id, so each failed call gives one ELK line
        String message = "API Particulier error " + ApiParticulierErrorDescriber.describe(status, contentType, body, objectMapper);
        switch (status) {
            case 401 -> throw new FranceConnectTokenUnavailableException(message);
            // Any other 404, such as a wrong base URL or a gateway page, is a technical failure
            case 404 -> throw hasErrorCode(body, STUDENT_NOT_FOUND_CODE)
                    ? new StudentUnknownToMesrException(message)
                    : new ApiParticulierException(message);
            // API Particulier answers 504 when the MESR itself does not answer in time
            case 504 -> throw new DasStudentStatusTimeoutException(message);
            default -> throw new ApiParticulierException(message);
        }
    }

    // Every 200 answer gets a log-safe description. A success carries it in the response, a failure in the exception message.
    private ApiParticulierAnswer parse(String body, String sourceUrl, String contentType) {
        JsonNode root = readJson(body);
        if (root == null) {
            throw new ApiParticulierException(ApiParticulierAnswerDescriber.describeUnreadable(contentType, body));
        }
        String answer = ApiParticulierAnswerDescriber.describe(root);
        List<Admission> admissions = parseAdmissions(root);
        if (admissions.isEmpty()) {
            throw new NoAdmissionException("No admission in " + answer);
        }
        return new ApiParticulierAnswer(sourceUrl, recipientSiret, new DasStudentStatusData(parseIdentity(root), admissions), root, answer);
    }

    private boolean hasErrorCode(String body, String code) {
        JsonNode root = readJson(body);
        if (root == null) {
            return false;
        }
        for (JsonNode error : root.path("errors")) {
            if (code.equals(error.path("code").asText(null))) {
                return true;
            }
        }
        return false;
    }

    private JsonNode readJson(String body) {
        if (StringUtils.isBlank(body)) {
            return null;
        }
        try {
            return objectMapper.readTree(body);
        } catch (IOException e) {
            return null;
        }
    }

    static List<Admission> parseAdmissions(JsonNode root) {
        List<Admission> result = new ArrayList<>();
        for (JsonNode node : root.path("data").path("admissions")) {
            result.add(new Admission(
                    node.path("date_debut").asText(null),
                    node.path("date_fin").asText(null),
                    node.hasNonNull("est_inscrit") ? node.get("est_inscrit").asBoolean() : null,
                    node.path("regime_formation").path("code").asText(null),
                    node.path("regime_formation").path("libelle").asText(null),
                    node.path("code_cog_insee_commune").asText(null),
                    node.path("etablissement_etudes").path("uai").asText(null),
                    node.path("etablissement_etudes").path("nom").asText(null)));
        }
        return result;
    }

    /** {@code data.identite} is only served with the {@code mesri_identite} scope, never by the sandbox FC cases. */
    static Identity parseIdentity(JsonNode root) {
        JsonNode node = root.path("data").path("identite");
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        return new Identity(node.path("nom_naissance").asText(null), node.path("prenom").asText(null),
                node.path("date_naissance").asText(null));
    }
}
