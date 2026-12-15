package fr.dossierfacile.document.analysis.rule;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentAnalysisReport;
import fr.dossierfacile.common.entity.DocumentAnalysisRule;
import fr.dossierfacile.common.entity.DocumentIAFileAnalysis;
import fr.dossierfacile.common.entity.DocumentRule;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentIAFileAnalysisStatus;
import fr.dossierfacile.common.model.document_ia.ClassificationModel;
import fr.dossierfacile.common.model.document_ia.ExtractionModel;
import fr.dossierfacile.common.model.document_ia.GenericProperty;
import fr.dossierfacile.common.model.document_ia.ResultModel;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.AtLeastOneClassificationValidatorB;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.EveryFileDocumentIAAnalysedBI;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.FrenchIdentityCardExpirationRule;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.FrenchIdentityCardNameMatch;
import org.junit.jupiter.api.Test;

import java.util.LinkedList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CarteNationalIdentiteRulesValidationServiceTest {

    private final CarteNationalIdentiteRulesValidationService service = new CarteNationalIdentiteRulesValidationService();

    private final File expiredCard = file("cni", identity("2015-02-12", "2025-02-11"));
    private final File validPassport = file("passeport", identity("2024-01-01", "2099-12-31"));
    private final File renewalReceipt = file("autre", null);

    @Test
    void should_return_identity_card_validators() {
        assertThat(service.getDocumentRuleValidators(new Document())).hasExactlyElementsOfTypes(
                EveryFileDocumentIAAnalysedBI.class,
                AtLeastOneClassificationValidatorB.class,
                FrenchIdentityCardNameMatch.class,
                FrenchIdentityCardExpirationRule.class
        );
    }

    @Test
    void should_report_expired_card_and_not_unrecognised_document_when_renewal_receipt_is_added() {
        assertOnlyExpirationFails(process(expiredCard, renewalReceipt));
        assertOnlyExpirationFails(process(renewalReceipt, expiredCard));
    }

    @Test
    void should_report_expired_card_when_valid_passport_is_added() {
        assertOnlyExpirationFails(process(expiredCard, validPassport));
        assertOnlyExpirationFails(process(validPassport, expiredCard));
    }

    @Test
    void should_report_both_errors_when_expired_card_belongs_to_someone_else() {
        DocumentAnalysisReport report = process(Tenant.builder().firstName("Jean").lastName("Dupont").build(), expiredCard);

        assertThat(report.getFailedRules()).extracting(DocumentAnalysisRule::getRule).containsExactly(
                DocumentRule.R_FRENCH_IDENTITY_CARD_NAME_MATCH, DocumentRule.R_FRENCH_IDENTITY_CARD_EXPIRATION);
    }

    @Test
    void should_be_inconclusive_when_a_file_was_never_sent_to_document_ia() {
        File cardUploadedBeforeTheFlag = new File();

        DocumentAnalysisReport report = process(cardUploadedBeforeTheFlag, renewalReceipt);

        assertThat(report.getFailedRules()).isEmpty();
        assertThat(report.getInconclusiveRules()).extracting(DocumentAnalysisRule::getRule)
                .containsExactly(DocumentRule.R_DOCUMENT_IA_ANALYSED);
    }

    private static void assertOnlyExpirationFails(DocumentAnalysisReport report) {
        assertThat(report.getFailedRules()).extracting(DocumentAnalysisRule::getRule)
                .containsExactly(DocumentRule.R_FRENCH_IDENTITY_CARD_EXPIRATION);
        assertThat(report.getInconclusiveRules()).isEmpty();
    }

    private DocumentAnalysisReport process(File... files) {
        return process(Tenant.builder().firstName("Maëlys").lastName("Martin").build(), files);
    }

    private DocumentAnalysisReport process(Tenant tenant, File... files) {
        Document document = Document.builder()
                .tenant(tenant)
                .files(List.of(files))
                .build();
        DocumentAnalysisReport report = DocumentAnalysisReport.builder()
                .failedRules(new LinkedList<>())
                .passedRules(new LinkedList<>())
                .inconclusiveRules(new LinkedList<>())
                .build();
        return service.process(document, report);
    }

    private static File file(String documentType, ExtractionModel extraction) {
        return File.builder()
                .documentIAFileAnalysis(DocumentIAFileAnalysis.builder()
                        .analysisStatus(DocumentIAFileAnalysisStatus.SUCCESS)
                        .result(ResultModel.builder()
                                .classification(ClassificationModel.builder().documentType(documentType).build())
                                .extraction(extraction)
                                .barcodes(List.of())
                                .build())
                        .build())
                .build();
    }

    private static ExtractionModel identity(String deliveryDate, String expirationDate) {
        return ExtractionModel.builder()
                .properties(List.of(
                        property("nom", "string", "MARTIN"),
                        property("prenom", "string", "MAELYS"),
                        property("date_naissance", "date", "1990-07-13"),
                        property("date_delivrance", "date", deliveryDate),
                        property("date_expiration", "date", expirationDate)
                ))
                .build();
    }

    private static GenericProperty property(String name, String type, String value) {
        return GenericProperty.builder().name(name).type(type).value(value).build();
    }
}
