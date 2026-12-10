package fr.dossierfacile.api.front.das.studentstatus;

import fr.dossierfacile.api.front.model.tenant.TenantModel;
import fr.dossierfacile.common.model.das.DasStudentStatementHolder;
import fr.dossierfacile.common.model.das.DasStudentStatusData;

import java.util.List;

/**
 * Answer to a successful student status retrieval: the updated tenant and what the MESR returned, so the frontend
 * can show the admissions right away. After a page reload the frontend only gets the summary carried by
 * {@code DocumentModel.dasStudentStatus}.
 *
 * @param tenant     the tenant whose PROFESSIONAL document now carries the statement
 * @param holderName name the statement is issued to
 * @param admissions every admission, enrolled first, then most recent start date first
 */
public record DasStudentStatusFetchModel(TenantModel tenant, String holderName, List<AdmissionModel> admissions) {

    /**
     * @param establishmentName official name of the establishment, may be null
     * @param startDate         ISO date, may be null
     * @param endDate           ISO date, may be null
     */
    public record AdmissionModel(String establishmentName, String startDate, String endDate,
            DasStudentStatusData.EnrollmentStatus status) {

        static AdmissionModel from(DasStudentStatusData.Admission admission) {
            return new AdmissionModel(admission.establishmentName(), admission.startDate(), admission.endDate(),
                    admission.enrollmentStatus());
        }
    }

    static DasStudentStatusFetchModel of(TenantModel tenant, DasStudentStatementHolder holder, DasStudentStatusData data) {
        List<AdmissionModel> admissions = data.admissionsInDisplayOrder().stream().map(AdmissionModel::from).toList();
        return new DasStudentStatusFetchModel(tenant, holder.fullName(), admissions);
    }
}
