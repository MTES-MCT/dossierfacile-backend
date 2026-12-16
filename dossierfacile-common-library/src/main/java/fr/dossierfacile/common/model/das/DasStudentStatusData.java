package fr.dossierfacile.common.model.das;

import java.io.Serializable;
import java.util.Comparator;
import java.util.List;

/**
 * What DossierFacile keeps from the MESR answer served by API Particulier: the identity block when the
 * {@code mesri_identite} scope is granted, and the admissions. Stored encrypted in {@code das_student_status.data}
 * and rendered as the "Relevé de statut étudiant" by the pdf-generator.
 *
 * @param identity   {@code data.identite}, null when the scope is not served (always the case in the sandbox)
 * @param admissions {@code data.admissions[]}, never empty
 */
public record DasStudentStatusData(Identity identity, List<Admission> admissions) implements Serializable {

    public record Identity(String lastName, String firstName, String birthDate) implements Serializable {
    }

    /**
     * An admission means the student is at least pre-registered in the establishment. They are enrolled once the
     * procedure is complete and the fees are paid ({@code est_inscrit = true}).
     */
    public enum EnrollmentStatus {
        ENROLLED,
        ADMITTED,
        // est_inscrit missing, e.g. the mesri_admission_inscrit scope was not granted
        UNKNOWN
    }

    /**
     * @param startDate         {@code date_debut}, ISO date
     * @param endDate           {@code date_fin}, ISO date
     * @param enrolled          {@code est_inscrit}, null when the field is absent
     * @param regimeCode        {@code regime_formation.code}
     * @param regimeLabel       {@code regime_formation.libelle}
     * @param communeCode       {@code code_cog_insee_commune}
     * @param uai               {@code etablissement_etudes.uai}
     * @param establishmentName {@code etablissement_etudes.nom}
     */
    public record Admission(String startDate, String endDate, Boolean enrolled, String regimeCode, String regimeLabel,
            String communeCode, String uai, String establishmentName) implements Serializable {

        /** Enrolled first, then admitted, then unknown status; most recent start date first within each group. */
        public static final Comparator<Admission> DISPLAY_ORDER = Comparator
                .comparing(Admission::enrollmentStatus)
                .thenComparing((Admission a) -> a.startDate() == null ? "" : a.startDate(), Comparator.reverseOrder());

        public EnrollmentStatus enrollmentStatus() {
            if (enrolled == null) {
                return EnrollmentStatus.UNKNOWN;
            }
            return enrolled ? EnrollmentStatus.ENROLLED : EnrollmentStatus.ADMITTED;
        }
    }

    public List<Admission> admissionsInDisplayOrder() {
        return admissions.stream().sorted(Admission.DISPLAY_ORDER).toList();
    }
}
