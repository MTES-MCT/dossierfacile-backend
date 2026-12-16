package fr.dossierfacile.api.pdfgenerator.service.templates.dasstudentstatement;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DasStudentStatus;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import fr.dossierfacile.common.model.das.DasStudentStatusData.Admission;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Open target/das-student-statement/*.pdf to look at the result. */
class DasStudentStatementRendererTest {

    private static final File OUTPUT = new File("target/das-student-statement");

    private final DasStudentStatementRenderer renderer = new DasStudentStatementRenderer();

    private static Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setFirstName("Angela Claire Louise");
        tenant.setLastName("DUBOIS");
        tenant.setFranceConnectBirthDate("1962-08-24");
        return tenant;
    }

    private static DasStudentStatus dasStudentStatus(DasStudentStatusData data) {
        return DasStudentStatus.builder()
                .document(Document.builder().id(7L).build())
                .retrievedAt(LocalDateTime.of(2026, 12, 9, 10, 30))
                .recipientSiret("12006701200027")
                .admissionCount(data.admissions().size())
                .data(data)
                .build();
    }

    private String render(String name, DasStudentStatus dasStudentStatus, Tenant tenant) throws IOException {
        OUTPUT.mkdirs();
        try (InputStream pdf = renderer.render(dasStudentStatus, tenant)) {
            byte[] bytes = pdf.readAllBytes();
            Files.write(new File(OUTPUT, name + ".pdf").toPath(), bytes);
            try (PDDocument document = Loader.loadPDF(bytes)) {
                assertThat(document.getDocumentCatalog().getMarkInfo().isMarked()).as("tagged PDF").isTrue();
                return new PDFTextStripper().getText(document);
            }
        }
    }

    @Test
    void rendersTheSandboxCaseWithTheFranceConnectIdentity() throws IOException {
        DasStudentStatusData data = new DasStudentStatusData(null, List.of(new Admission("2020-07-01", "2021-08-31", true, "RF1",
                "formation initiale", "33063", "0330023W", "LYCEE GENERAL ET TECHNOLOGIQUE CAMILLE JULLIAN")));

        String text = render("sandbox", dasStudentStatus(data), tenant());

        assertThat(text)
                .contains("Relevé de statut étudiant")
                .contains("Délivré à : Angela Claire Louise DUBOIS")
                .contains("Date de naissance : 24/08/1962")
                .contains("1 inscription déclarée")
                .contains("juillet 2020")
                .contains("août 2021")
                .contains("LYCEE GENERAL ET TECHNOLOGIQUE CAMILLE JULLIAN")
                .contains("INSCRIT")
                .contains("Code UAI : 0330023W")
                .contains("Commune (code INSEE) : 33063")
                .contains("Du 01/07/2020 au 31/08/2021")
                .contains("Régime de formation : Formation initiale")
                .contains("Code régime : RF1")
                .contains("9 décembre 2026")
                .contains("Source : API Particulier — Statut étudiant. Récupéré le 09/12/2026 à")
                .contains("1 / 1")
                .doesNotContain("SIRET")
                .doesNotContain("Locataire :");
    }

    @Test
    void ordersAdmissionsAndNamesTheMissingValues() throws IOException {
        DasStudentStatusData data = new DasStudentStatusData(new DasStudentStatusData.Identity("Martin", "Jacques", null), List.of(
                new Admission("2025-09-01", "2026-08-31", false, null, null, null, null, "EGC"),
                new Admission("2024-09-01", null, null, null, null, null, null, null),
                new Admission("2022-09-01", "2023-08-31", true, "RF2", "formation continue", "69123", "0690010F", "LYON 1")));
        Tenant tenant = tenant();
        tenant.setFranceConnectBirthDate(null);

        String text = render("ordered", dasStudentStatus(data), tenant);

        assertThat(text)
                .contains("Délivré à : Jacques Martin")
                .contains("Date de naissance : non transmise")
                .contains("3 inscriptions déclarées")
                .contains("septembre 2022")
                .contains("août 2026")
                .contains("Nom : non renseigné")
                .contains("au non renseigné")
                .contains("STATUT NON TRANSMIS")
                .contains("ADMIS");
        assertThat(text.indexOf("LYON 1")).isLessThan(text.indexOf("EGC"));
        assertThat(text.indexOf("EGC")).isLessThan(text.indexOf("STATUT NON TRANSMIS"));
        // Two pages, each with the source of the data in its footer
        assertThat(text).contains("2 / 2");
        assertThat(text.split("Source : API Particulier", -1)).hasSize(3);
    }

    @Test
    void rendersWithoutTenant() throws IOException {
        DasStudentStatusData data = new DasStudentStatusData(new DasStudentStatusData.Identity("Martin", "Jacques", "2004-01-01"),
                List.of(new Admission("2025-09-01", "2026-08-31", true, "RF1", "formation initiale", "75056", "0751717J", "UNIV")));

        String text = render("no-tenant", dasStudentStatus(data), null);

        assertThat(text).contains("Délivré à : Jacques Martin").contains("Date de naissance : 01/01/2004");
    }
}
