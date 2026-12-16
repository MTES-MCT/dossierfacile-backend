package fr.dossierfacile.common.model.das;

import fr.dossierfacile.common.entity.Tenant;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Person the student status statement is issued to.
 *
 * @param fullName  display name, e.g. "Angela Claire Louise DUBOIS"
 * @param birthDate null when neither the MESR nor FranceConnect provided it
 */
public record DasStudentStatementHolder(String fullName, LocalDate birthDate) {

    /**
     * Uses the MESR identity block (scope mesri_identite) when the API served it, otherwise the FranceConnect identity
     * stored on the tenant, which FranceConnect also certifies. The sandbox FranceConnect cases never include the
     * MESR block.
     */
    public static DasStudentStatementHolder of(DasStudentStatusData data, Tenant tenant) {
        DasStudentStatusData.Identity identity = data.identity();
        String franceConnectBirthDate = tenant == null ? null : tenant.getFranceConnectBirthDate();
        if (identity != null && identity.lastName() != null && identity.firstName() != null) {
            String birthDate = identity.birthDate() != null ? identity.birthDate() : franceConnectBirthDate;
            return new DasStudentStatementHolder(identity.firstName() + " " + identity.lastName(), parseDate(birthDate));
        }
        if (tenant == null) {
            return new DasStudentStatementHolder("", null);
        }
        String fullName = ((tenant.getFirstName() == null ? "" : tenant.getFirstName()) + " "
                + (tenant.getLastName() == null ? "" : tenant.getLastName())).trim();
        return new DasStudentStatementHolder(fullName, parseDate(franceConnectBirthDate));
    }

    private static LocalDate parseDate(String isoDate) {
        if (isoDate == null || isoDate.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(isoDate);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
