package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.JsonNode;
import fr.dossierfacile.common.model.das.DasStudentStatusData;

/**
 * What API Particulier answered on {@code /v3/mesri/statut_etudiant/france_connect}.
 *
 * @param sourceUrl      the URL that was called, without the query string
 * @param recipientSiret the SIRET passed as {@code recipient}
 * @param data           identity (when served) and admissions, never empty
 * @param rawResponse    the whole answer as received, stored encrypted to inspect it during the test phase
 * @param answerSummary  the log-safe description of the answer, see {@link ApiParticulierAnswerDescriber}
 */
public record ApiParticulierAnswer(String sourceUrl, String recipientSiret, DasStudentStatusData data, JsonNode rawResponse,
        String answerSummary) {
}
