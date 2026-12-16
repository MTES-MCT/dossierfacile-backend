package fr.dossierfacile.document.analysis.rule;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentAnalysisReport;
import fr.dossierfacile.common.entity.DocumentAnalysisRule;
import fr.dossierfacile.common.entity.DocumentIAFileAnalysis;
import fr.dossierfacile.common.entity.DocumentRule;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.entity.Guarantor;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.entity.rule.ExpirationRuleData;
import fr.dossierfacile.common.entity.rule.NamesRuleData;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentIAFileAnalysisStatus;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.model.document_ia.ClassificationModel;
import fr.dossierfacile.common.model.document_ia.ExtractionModel;
import fr.dossierfacile.common.model.document_ia.GenericProperty;
import fr.dossierfacile.common.model.document_ia.ResultModel;
import fr.dossierfacile.document.analysis.rule.validator.passport.PassportExpirationRule;
import fr.dossierfacile.document.analysis.service.DocumentIAResultSanitizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedList;
import java.util.List;

import static fr.dossierfacile.common.entity.DocumentRule.R_DOCUMENT_IA_ANALYSED;
import static fr.dossierfacile.common.entity.DocumentRule.R_DOCUMENT_IA_CLASSIFICATION;
import static fr.dossierfacile.common.entity.DocumentRule.R_PASSPORT_EXPIRATION;
import static fr.dossierfacile.common.entity.DocumentRule.R_PASSPORT_NAME_MATCH;
import static org.assertj.core.api.Assertions.assertThat;

class PassportRulesValidationServiceTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final Tenant MAELYS_MARTIN = Tenant.builder().firstName("Maëlys").lastName("Martin").build();

    private final PassportRulesValidationService service = new PassportRulesValidationService();

    private final File validPassport = passport("MARTIN", "MAELYS", "2099-12-31");
    private final File expiredPassport = passport("MARTIN", "MAELYS", "2023-06-21");
    private final File validIdentityCard = file("cni", "MARTIN", "MAELYS", "2099-12-31");
    private final File renewalReceipt = file("autre", null, null, null);

    @Test
    void should_pass_for_a_valid_passport() {
        DocumentAnalysisReport report = process(validPassport);

        assertThat(report.getFailedRules()).isEmpty();
        assertThat(report.getInconclusiveRules()).isEmpty();
        assertThat(report.getPassedRules()).extracting(DocumentAnalysisRule::getRule).containsExactly(
                R_DOCUMENT_IA_ANALYSED, R_DOCUMENT_IA_CLASSIFICATION, R_PASSPORT_NAME_MATCH, R_PASSPORT_EXPIRATION);
    }

    @Test
    void should_report_unrecognised_document_for_an_identity_card_alone() {
        assertFailedRules(process(validIdentityCard), R_DOCUMENT_IA_CLASSIFICATION);
        assertFailedRules(process(renewalReceipt), R_DOCUMENT_IA_CLASSIFICATION);
    }

    @Test
    void should_read_the_expired_passport_and_ignore_the_other_files() {
        assertFailedRules(process(expiredPassport, renewalReceipt), R_PASSPORT_EXPIRATION);
        assertFailedRules(process(renewalReceipt, expiredPassport), R_PASSPORT_EXPIRATION);
        assertFailedRules(process(expiredPassport, validIdentityCard), R_PASSPORT_EXPIRATION);
        assertFailedRules(process(validIdentityCard, expiredPassport), R_PASSPORT_EXPIRATION);
    }

    @Test
    void should_report_both_errors_with_the_data_shown_to_the_user() {
        Tenant jeanDupont = Tenant.builder().firstName("Jean").lastName("Dupont").preferredName("Durand").build();

        DocumentAnalysisReport report = process(Document.builder().tenant(jeanDupont), expiredPassport);

        assertFailedRules(report, R_PASSPORT_NAME_MATCH, R_PASSPORT_EXPIRATION);
        assertThat(report.getFailedRules()).extracting(DocumentAnalysisRule::getRuleData).containsExactly(
                new NamesRuleData(new NamesRuleData.Name("Jean", "Dupont", "Durand"), List.of(new NamesRuleData.Name("MAELYS", "MARTIN", null))),
                new ExpirationRuleData(LocalDate.of(2023, 6, 21)));
    }

    @Test
    void should_compare_the_passport_with_the_guarantor() {
        Guarantor guarantor = Guarantor.builder().firstName("Paul").lastName("Durand").build();

        assertFailedRules(process(Document.builder().guarantor(guarantor), validPassport), R_PASSPORT_NAME_MATCH);
        assertFailedRules(process(Document.builder().guarantor(guarantor), passport("DURAND", "PAUL", "2099-12-31")));
    }

    // Document IA returns only the first of the first names printed on the passport
    @Test
    void should_be_inconclusive_when_only_the_first_name_is_different() {
        Tenant robinMartin = Tenant.builder().firstName("Robin").lastName("Martin").build();

        DocumentAnalysisReport report = process(Document.builder().tenant(robinMartin), validPassport);

        assertFailedRules(report);
        assertInconclusiveRules(report, R_PASSPORT_NAME_MATCH);
        assertThat(report.getInconclusiveRules().getFirst().getRuleData()).isEqualTo(
                new NamesRuleData(new NamesRuleData.Name("Robin", "Martin", null), List.of(new NamesRuleData.Name("MAELYS", "MARTIN", null))));
    }

    @Test
    void should_be_inconclusive_when_a_file_was_never_sent_to_document_ia() {
        DocumentAnalysisReport report = process(new File(), renewalReceipt);

        assertFailedRules(report);
        assertInconclusiveRules(report, R_DOCUMENT_IA_ANALYSED);
    }

    // Document IA returns the text "null" for the names it does not find on a passport
    @Test
    void should_read_the_name_on_the_data_page_when_the_other_page_is_in_another_file() {
        File signaturePage = passport("null", "null", null);

        assertNameAndDateAreRead(process(validPassport, signaturePage));
        assertNameAndDateAreRead(process(signaturePage, validPassport));
    }

    @Test
    void should_compare_the_name_of_the_last_file_when_two_passports_are_uploaded() {
        File someoneElsesPassport = passport("DURAND", "PAUL", "2099-12-31");

        assertFailedRules(process(validPassport, someoneElsesPassport), R_PASSPORT_NAME_MATCH);
        assertFailedRules(process(someoneElsesPassport, validPassport));
    }

    @Test
    void should_be_inconclusive_when_only_the_signature_page_is_uploaded() {
        DocumentAnalysisReport report = process(passport("null", "null", null));

        assertFailedRules(report);
        assertInconclusiveRules(report, R_PASSPORT_NAME_MATCH, R_PASSPORT_EXPIRATION);
    }

    @ParameterizedTest(name = "last name [{0}], first name [{1}]")
    @CsvSource(value = {
            "null, MAELYS",
            "Specimen, null",
            "'', MAELYS",
            "MARTIN, ''",
            "***, MAELYS",
            "<absent>, MAELYS",
            "MARTIN, <absent>"
    }, nullValues = "<absent>")
    void should_be_inconclusive_when_a_name_is_unreadable(String lastName, String firstName) {
        DocumentAnalysisReport report = process(passport(lastName, firstName, "2099-12-31"));

        assertFailedRules(report);
        assertInconclusiveRules(report, R_PASSPORT_NAME_MATCH);
    }

    @Test
    void should_be_inconclusive_when_the_expiration_date_is_missing() {
        DocumentAnalysisReport report = process(passport("MARTIN", "MAELYS", null));

        assertFailedRules(report);
        assertInconclusiveRules(report, R_PASSPORT_EXPIRATION);
    }

    @Test
    void should_be_inconclusive_when_two_passports_have_different_dates() {
        assertInconclusiveRules(process(expiredPassport, validPassport), R_PASSPORT_EXPIRATION);
        assertInconclusiveRules(process(validPassport, expiredPassport), R_PASSPORT_EXPIRATION);
        assertInconclusiveRules(process(validPassport, validPassport));
    }

    @Test
    void should_be_valid_up_to_and_including_the_printed_date() {
        Document document = Document.builder().files(List.of(expiredPassport)).build();

        assertThat(expirationRuleAt("2023-06-21").validate(document).isValid()).isTrue();
        assertThat(expirationRuleAt("2023-06-22").validate(document).isValid()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"bande_mrz", "numero_document", "nationalite", "lieu_naissance", "date_naissance", "date_delivrance"})
    void should_not_keep_the_passport_data_the_rules_do_not_use(String unusedField) {
        DocumentIAResultSanitizer sanitizer = new DocumentIAResultSanitizer();
        sanitizer.init();
        Document document = Document.builder()
                .documentCategory(DocumentCategory.IDENTIFICATION)
                .documentSubCategory(DocumentSubCategory.FRENCH_PASSPORT)
                .build();
        ResultModel result = ResultModel.builder()
                .extraction(ExtractionModel.builder().properties(List.of(
                        property("nom", "MARTIN"),
                        property("prenom", "MAELYS"),
                        property("date_expiration", "2099-12-31"),
                        property(unusedField, "value"))).build())
                .build();

        assertThat(sanitizer.sanitize(result, document).getExtraction().getProperties())
                .extracting(GenericProperty::getName)
                .containsExactly("nom", "prenom", "date_expiration");
    }

    private static PassportExpirationRule expirationRuleAt(String today) {
        return new PassportExpirationRule(Clock.fixed(LocalDate.parse(today).atTime(12, 0).atZone(PARIS).toInstant(), PARIS));
    }

    private static void assertNameAndDateAreRead(DocumentAnalysisReport report) {
        assertThat(report.getPassedRules()).extracting(DocumentAnalysisRule::getRule).contains(R_PASSPORT_NAME_MATCH, R_PASSPORT_EXPIRATION);
    }

    private static void assertFailedRules(DocumentAnalysisReport report, DocumentRule... rules) {
        assertThat(report.getFailedRules()).extracting(DocumentAnalysisRule::getRule).containsExactly(rules);
    }

    private static void assertInconclusiveRules(DocumentAnalysisReport report, DocumentRule... rules) {
        assertThat(report.getInconclusiveRules()).extracting(DocumentAnalysisRule::getRule).containsExactly(rules);
    }

    private DocumentAnalysisReport process(File... files) {
        return process(Document.builder().tenant(MAELYS_MARTIN), files);
    }

    private DocumentAnalysisReport process(Document.DocumentBuilder document, File... files) {
        DocumentAnalysisReport report = DocumentAnalysisReport.builder()
                .failedRules(new LinkedList<>())
                .passedRules(new LinkedList<>())
                .inconclusiveRules(new LinkedList<>())
                .build();
        return service.process(document.files(List.of(files)).build(), report);
    }

    private static File passport(String lastName, String firstName, String expirationDate) {
        return file("passeport", lastName, firstName, expirationDate);
    }

    private static File file(String documentType, String lastName, String firstName, String expirationDate) {
        return File.builder()
                .documentIAFileAnalysis(DocumentIAFileAnalysis.builder()
                        .analysisStatus(DocumentIAFileAnalysisStatus.SUCCESS)
                        .result(ResultModel.builder()
                                .classification(ClassificationModel.builder().documentType(documentType).build())
                                .extraction(ExtractionModel.builder().properties(List.of(
                                        property("nom", lastName),
                                        property("prenom", firstName),
                                        property("date_expiration", expirationDate))).build())
                                .barcodes(List.of())
                                .build())
                        .build())
                .build();
    }

    private static GenericProperty property(String name, String value) {
        return GenericProperty.builder().name(name).type("string").value(value).build();
    }
}
