package fr.dossierfacile.api.pdfgenerator.service.templates.dasstudentstatement;

import fr.dossierfacile.api.pdfgenerator.service.templates.dossier.DossierHtmlEngine;
import fr.dossierfacile.api.pdfgenerator.service.templates.dossier.DossierPdfResources;
import fr.dossierfacile.common.entity.DasStudentStatus;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.model.das.DasStudentStatementHolder;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import fr.dossierfacile.common.model.das.DasStudentStatusData.Admission;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Renders the "Relevé de statut étudiant" from a {@code das_student_status} row: the identity the statement is issued
 * to, the number of admissions and the months they cover, then one card per admission, enrolled first. Template {@code templates/dossier-pdf/das-student-statement.html},
 * laid out by the dossier HTML engine (Marianne font, PDF/UA tags).
 */
@Slf4j
@Service
public class DasStudentStatementRenderer {

    static final String TEMPLATE = "das-student-statement";
    static final String NOT_PROVIDED = "non renseigné";
    static final String BIRTH_DATE_NOT_PROVIDED = "non transmise";

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm");
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH);
    private static final String SOURCE = "Source : API Particulier — Statut étudiant.";

    private final DossierHtmlEngine htmlEngine = new DossierHtmlEngine();

    /** @param tenant the document's tenant, whose FranceConnect identity names the holder when the MESR sends none */
    public InputStream render(DasStudentStatus status, Tenant tenant) throws IOException {
        DasStudentStatusData data = status.getData();
        DasStudentStatementHolder holder = DasStudentStatementHolder.of(data, tenant);
        List<AdmissionView> admissions = data.admissionsInDisplayOrder().stream().map(AdmissionView::of).toList();
        Optional<ZonedDateTime> retrievedAt = retrievedAtInParis(status);
        Map<String, Object> variables = new HashMap<>();
        variables.put("holderName", holder.fullName());
        variables.put("birthDate", holder.birthDate() == null ? BIRTH_DATE_NOT_PROVIDED : DATE.format(holder.birthDate()));
        variables.put("retrievedDate", retrievedAt.map(LONG_DATE::format).orElse(NOT_PROVIDED));
        variables.put("retrievedTime", retrievedAt.map(TIME::format).orElse(null));
        variables.put("sourceLine", retrievedAt.map(at -> SOURCE + " Récupéré le " + DATE_TIME.format(at)).orElse(SOURCE));
        variables.put("admissionCountLabel", admissions.size() + (admissions.size() > 1 ? " inscriptions déclarées" : " inscription déclarée"));
        variables.put("periodStart", data.admissions().stream().map(a -> parseDate(a.startDate())).filter(Objects::nonNull)
                .min(LocalDate::compareTo).map(MONTH::format).orElse(NOT_PROVIDED));
        variables.put("periodEnd", data.admissions().stream().map(a -> parseDate(a.endDate())).filter(Objects::nonNull)
                .max(LocalDate::compareTo).map(MONTH::format).orElse(NOT_PROVIDED));
        variables.put("admissions", admissions);

        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        htmlEngine.prepare(TEMPLATE, variables, new DossierPdfResources(), pdf).run();
        log.info("Student status statement rendered for document {} ({} admissions)",
                status.getDocument() == null ? null : status.getDocument().getId(), admissions.size());
        return new ByteArrayInputStream(pdf.toByteArray());
    }

    /** The row keeps the server clock, and the statement shows Paris time. */
    private static Optional<ZonedDateTime> retrievedAtInParis(DasStudentStatus status) {
        return Optional.ofNullable(status.getRetrievedAt())
                .map(at -> at.atZone(ZoneId.systemDefault()).withZoneSameInstant(PARIS));
    }

    static String orNotProvided(String value) {
        return value == null || value.isBlank() ? NOT_PROVIDED : value;
    }

    /** ISO date as dd/MM/yyyy, and anything else printed as received. */
    static String formatDate(String isoDate) {
        if (isoDate == null || isoDate.isBlank()) {
            return NOT_PROVIDED;
        }
        LocalDate date = parseDate(isoDate);
        return date == null ? isoDate : DATE.format(date);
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

    /** The MESR sends "formation initiale", the statement prints "Formation initiale". */
    static String capitalize(String value) {
        return value == null || value.isBlank() ? value : value.substring(0, 1).toUpperCase(Locale.FRENCH) + value.substring(1);
    }

    /** One admission card. {@code statusClass} picks the badge colour in the stylesheet. */
    public record AdmissionView(String establishmentName, String uai, String communeCode, String period,
            String regimeLabel, String regimeCode, String statusLabel, String statusClass) {

        static AdmissionView of(Admission admission) {
            String statusLabel;
            String statusClass;
            switch (admission.enrollmentStatus()) {
                case ENROLLED -> {
                    statusLabel = "Inscrit";
                    statusClass = "enrolled";
                }
                case ADMITTED -> {
                    statusLabel = "Admis";
                    statusClass = "admitted";
                }
                default -> {
                    statusLabel = "Statut non transmis";
                    statusClass = "unknown";
                }
            }
            return new AdmissionView(orNotProvided(admission.establishmentName()), orNotProvided(admission.uai()),
                    orNotProvided(admission.communeCode()),
                    "Du " + formatDate(admission.startDate()) + " au " + formatDate(admission.endDate()),
                    orNotProvided(capitalize(admission.regimeLabel())), orNotProvided(admission.regimeCode()), statusLabel, statusClass);
        }
    }
}
