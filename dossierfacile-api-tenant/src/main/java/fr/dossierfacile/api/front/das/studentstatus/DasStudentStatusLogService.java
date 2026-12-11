package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fr.dossierfacile.common.enums.LogType;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import fr.dossierfacile.common.model.das.DasStudentStatusData.EnrollmentStatus;
import fr.dossierfacile.common.service.interfaces.LogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.stream.Collectors;

/** Tenant logs used to measure the feature. */
@Service
@RequiredArgsConstructor
public class DasStudentStatusLogService {

    private final LogService logService;
    private final ObjectMapper objectMapper;

    /** Counts only. The establishment, dates and course stay in the encrypted row and are not copied into the log. */
    public void logSuccess(Long tenantId, DasStudentStatusData data, FranceConnectAccessToken token) {
        Map<EnrollmentStatus, Long> countByStatus = data.admissions().stream()
                .collect(Collectors.groupingBy(DasStudentStatusData.Admission::enrollmentStatus, Collectors.counting()));
        ObjectNode details = objectMapper.createObjectNode();
        details.put("admissionCount", data.admissions().size());
        details.put("enrolledCount", countByStatus.getOrDefault(EnrollmentStatus.ENROLLED, 0L));
        details.put("admittedCount", countByStatus.getOrDefault(EnrollmentStatus.ADMITTED, 0L));
        details.put("unknownStatusCount", countByStatus.getOrDefault(EnrollmentStatus.UNKNOWN, 0L));
        // Shows at once when a scope is missing on an environment
        details.put("fcScope", token.scope());
        logService.saveLogWithDetails(LogType.DAS_STUDENT_STATUS_FETCHED, tenantId, details);
    }

    /**
     * Runs in its own transaction, so the failure stays in the logs when the caller rolls back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logFailure(Long tenantId, RuntimeException cause) {
        ObjectNode details = objectMapper.createObjectNode();
        details.put("reason", cause.getClass().getSimpleName());
        logService.saveLogWithDetails(LogType.DAS_STUDENT_STATUS_FAILED, tenantId, details);
    }
}
