package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fr.dossierfacile.common.enums.LogType;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import fr.dossierfacile.common.model.das.DasStudentStatusData.Admission;
import fr.dossierfacile.common.service.interfaces.LogService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DasStudentStatusLogServiceTest {

    private final LogService logService = mock(LogService.class);
    private final DasStudentStatusLogService service = new DasStudentStatusLogService(logService, new ObjectMapper());

    @Test
    void successLogCountsAdmissionsByStatusWithoutCopyingTheirContent() {
        DasStudentStatusData data = new DasStudentStatusData(null, List.of(
                admission(true), admission(false), admission(null), admission(true)));
        FranceConnectAccessToken token = new FranceConnectAccessToken("fc", "openid mesri_admissions", null);

        service.logSuccess(42L, data, token);

        ArgumentCaptor<ObjectNode> details = ArgumentCaptor.forClass(ObjectNode.class);
        verify(logService).saveLogWithDetails(eq(LogType.DAS_STUDENT_STATUS_FETCHED), eq(42L), details.capture());
        assertThat(details.getValue().properties()).extracting(Map.Entry::getKey).containsExactlyInAnyOrder(
                "admissionCount", "enrolledCount", "admittedCount", "unknownStatusCount", "fcScope");
        assertThat(details.getValue().get("admissionCount").asInt()).isEqualTo(4);
        assertThat(details.getValue().get("enrolledCount").asInt()).isEqualTo(2);
        assertThat(details.getValue().get("admittedCount").asInt()).isEqualTo(1);
        assertThat(details.getValue().get("unknownStatusCount").asInt()).isEqualTo(1);
        assertThat(details.getValue().get("fcScope").asText()).isEqualTo("openid mesri_admissions");
    }

    @Test
    void failureLogKeepsOnlyTheExceptionType() {
        service.logFailure(42L, new StudentUnknownToMesrException("API Particulier error status=404 code=25003"));

        ArgumentCaptor<ObjectNode> details = ArgumentCaptor.forClass(ObjectNode.class);
        verify(logService).saveLogWithDetails(eq(LogType.DAS_STUDENT_STATUS_FAILED), eq(42L), details.capture());
        assertThat(details.getValue().get("reason").asText()).isEqualTo("StudentUnknownToMesrException");
        // Tenant logs are copied to Metabase: the error content stays out of them
        assertThat(details.getValue().fieldNames()).toIterable().containsExactly("reason");
    }

    private static Admission admission(Boolean enrolled) {
        return new Admission("2026-09-01", "2027-08-31", enrolled, "RF1", "Formation initiale", "75056",
                "0751717J", "Université Paris Cité");
    }
}
