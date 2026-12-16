package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApiParticulierClientImplTest {

    /** Payload of the DINUM sandbox test case fake_france_connect_mesri.yml. */
    static final String SANDBOX_BODY = """
            {"data":{"admissions":[{"date_debut":"2020-07-01","date_fin":"2021-08-31","est_inscrit":true,
            "regime_formation":{"libelle":"formation initiale","code":"RF1"},"code_cog_insee_commune":"33063",
            "etablissement_etudes":{"uai":"0330023W","nom":"LYCEE GENERAL ET TECHNOLOGIQUE CAMILLE JULLIAN"}}]},
            "links":{},"meta":{}}""";

    private HttpClient httpClient;
    private ApiParticulierClientImpl client;

    @BeforeEach
    void setUp() {
        httpClient = mock(HttpClient.class);
        client = new ApiParticulierClientImpl("https://staging.particulier.api.gouv.fr", "12006701200027", 15, httpClient, new ObjectMapper());
    }

    @SuppressWarnings("unchecked")
    private void answer(int status, String body) throws Exception {
        answer(status, "application/json", body);
    }

    @SuppressWarnings("unchecked")
    private void answer(int status, String contentType, String body) throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.headers()).thenReturn(HttpHeaders.of(Map.of("Content-Type", List.of(contentType)), (name, value) -> true));
        when(response.body()).thenReturn(body);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
    }

    @Test
    void parsesAdmissionsAndKeepsTheSource() throws Exception {
        answer(200, SANDBOX_BODY);

        ApiParticulierAnswer status = client.fetchDasStudentStatus("fc-token");

        assertThat(status.sourceUrl()).isEqualTo("https://staging.particulier.api.gouv.fr/v3/mesri/statut_etudiant/france_connect");
        assertThat(status.recipientSiret()).isEqualTo("12006701200027");
        assertThat(status.data().identity()).isNull();
        assertThat(status.data().admissions()).hasSize(1);
        DasStudentStatusData.Admission admission = status.data().admissions().get(0);
        assertThat(admission.startDate()).isEqualTo("2020-07-01");
        assertThat(admission.endDate()).isEqualTo("2021-08-31");
        assertThat(admission.enrolled()).isTrue();
        assertThat(admission.regimeCode()).isEqualTo("RF1");
        assertThat(admission.regimeLabel()).isEqualTo("formation initiale");
        assertThat(admission.communeCode()).isEqualTo("33063");
        assertThat(admission.uai()).isEqualTo("0330023W");
        assertThat(admission.establishmentName()).startsWith("LYCEE");
        assertThat(status.rawResponse()).isEqualTo(new ObjectMapper().readTree(SANDBOX_BODY));

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any());
        HttpRequest request = captor.getValue();
        assertThat(request.uri()).hasToString(
                "https://staging.particulier.api.gouv.fr/v3/mesri/statut_etudiant/france_connect?recipient=12006701200027");
        assertThat(request.headers().firstValue("Authorization")).contains("Bearer fc-token");
        assertThat(request.timeout()).contains(Duration.ofSeconds(15));
    }

    @Test
    void parsesTheIdentityBlockWhenPresent() throws Exception {
        answer(200, "{\"data\":{\"identite\":{\"nom_naissance\":\"Martin\",\"prenom\":\"Jacques\",\"date_naissance\":\"2004-01-01\"},"
                + "\"admissions\":[{\"date_debut\":\"2024-10-01\",\"date_fin\":\"2025-08-31\",\"est_inscrit\":true}]}}");

        ApiParticulierAnswer status = client.fetchDasStudentStatus("fc-token");

        assertThat(status.data().identity()).isEqualTo(new DasStudentStatusData.Identity("Martin", "Jacques", "2004-01-01"));
    }

    @Test
    void emptyAdmissionsIsAnError() throws Exception {
        answer(200, "{\"data\":{\"admissions\":[]},\"links\":{},\"meta\":{}}");

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token"))
                .isInstanceOf(NoAdmissionException.class)
                .hasMessageStartingWith("No admission in API Particulier answer status=200 shapeHash=")
                .hasMessageContaining("sizes=[data.admissions:0]");
    }

    @Test
    void successCarriesTheAnswerSummaryForTheLogs() throws Exception {
        answer(200, SANDBOX_BODY);

        assertThat(client.fetchDasStudentStatus("fc-token").answerSummary())
                .startsWith("API Particulier answer status=200 shapeHash=")
                .endsWith("admissions=[{start=2020-07-01 end=2021-08-31 regime=RF1}]")
                .doesNotContain("0330023W", "CAMILLE");
    }

    @Test
    void unreadableAnswerIsAnErrorWithoutExcerpt() throws Exception {
        answer(200, "{\"data\":{\"identite\":{\"nom\":\"Mart");

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token"))
                .isInstanceOf(ApiParticulierException.class)
                .hasMessage("API Particulier answer status=200 unreadable=true contentType=\"application/json\" length=32");
    }

    @Test
    void unauthorizedMeansFranceConnectTokenProblem() throws Exception {
        answer(401, "{\"errors\":[{\"code\":\"51502\",\"title\":\"Accès non autorisé\",\"detail\":\"Le jeton d'accès n'a pas été trouvé ou est expiré.\"}]}");

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token"))
                .isInstanceOf(FranceConnectTokenUnavailableException.class)
                .hasMessageContaining("51502");
    }

    @Test
    void notFoundMeansUnknownStudent() throws Exception {
        answer(404, "{\"errors\":[{\"code\":\"25003\",\"title\":\"Entité non trouvée\"}]}");

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token"))
                .isInstanceOf(StudentUnknownToMesrException.class)
                .hasMessageContaining("25003");
    }

    @Test
    void notFoundWithAnotherCodeIsBadGateway() throws Exception {
        answer(404, "{\"errors\":[{\"code\":\"00000\",\"title\":\"Route inconnue\"}]}");

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token"))
                .isInstanceOf(ApiParticulierException.class)
                .hasMessageContaining("code=00000");
    }

    @Test
    void notFoundWithoutErrorEnvelopeIsBadGateway() throws Exception {
        answer(404, "text/html", "<html>Not Found</html>");

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token"))
                .isInstanceOf(ApiParticulierException.class)
                .hasMessageContaining("status=404");
    }

    @Test
    void serverErrorIsBadGateway() throws Exception {
        answer(500, "text/html", "<html>oops</html>");

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token"))
                .isInstanceOf(ApiParticulierException.class)
                .hasMessage("API Particulier error status=500 contentType=\"text/html\" length=17 excerpt=\"<html>oops</html>\"");
    }

    @Test
    void errorMessageListsTheEnvelopeFields() throws Exception {
        answer(404, "{\"errors\":[{\"code\":\"25003\",\"title\":\"Entité non trouvée\",\"detail\":\"Aucun étudiant\","
                + "\"source\":{\"parameter\":\"recipient\"},\"meta\":{\"id\":\"x\"}}]}");

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token"))
                .hasMessage("API Particulier error status=404 errorCount=1 code=25003 title=\"Entité non trouvée\" "
                        + "detail=\"Aucun étudiant\" source=\"recipient\"");
    }

    @Test
    void gatewayTimeoutMeansTheMesrDidNotAnswer() throws Exception {
        answer(504, "{\"errors\":[{\"code\":\"25004\",\"title\":\"Délai d'attente dépassé\"}]}");

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token"))
                .isInstanceOf(DasStudentStatusTimeoutException.class)
                .hasMessageContaining("25004");
    }

    @Test
    void noAnswerWithinTheTimeoutIsATimeout() throws Exception {
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new HttpTimeoutException("request timed out"));

        assertThatThrownBy(() -> client.fetchDasStudentStatus("fc-token")).isInstanceOf(DasStudentStatusTimeoutException.class);
    }

    @Test
    void missingConfigurationFailsBeforeAnyCall() {
        ApiParticulierClientImpl unconfigured = new ApiParticulierClientImpl("", "", 15, httpClient, new ObjectMapper());

        assertThatThrownBy(() -> unconfigured.fetchDasStudentStatus("fc-token")).isInstanceOf(ApiParticulierException.class);
    }
}
