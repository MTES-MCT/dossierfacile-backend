package fr.dossierfacile.api.front.model.tenant;

import java.time.LocalDateTime;

/**
 * Summary of the MESR student status attached to a PROFESSIONAL / STUDENT document, for the tenant only.
 *
 * @param retrievedAt    when API Particulier was called
 * @param admissionCount number of admissions on the statement
 */
public record DasStudentStatusSummaryModel(LocalDateTime retrievedAt, int admissionCount) {
}
