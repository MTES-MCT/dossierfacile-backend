package fr.dossierfacile.document.analysis.rule.validator.french_identity_card;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentIAFileAnalysis;
import fr.dossierfacile.common.entity.DocumentRule;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.entity.rule.ExpirationRuleData;
import fr.dossierfacile.common.enums.DocumentIAFileAnalysisStatus;
import fr.dossierfacile.common.model.document_ia.BarcodeModel;
import fr.dossierfacile.common.model.document_ia.ClassificationModel;
import fr.dossierfacile.common.model.document_ia.ExtractionModel;
import fr.dossierfacile.common.model.document_ia.GenericProperty;
import fr.dossierfacile.common.model.document_ia.ResultModel;
import fr.dossierfacile.document.analysis.rule.validator.RuleValidatorOutput;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

class FrenchIdentityCardExpirationRuleTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

    private final FrenchIdentityCardExpirationRule rule = ruleAt(TODAY);

    // ==========================
    // Helpers / Fixtures
    // ==========================

    private DocumentIAFileAnalysis iaAnalysisWithExtraction(
            String cardNumber,
            String birthDate,
            String deliveryDate,
            String expirationDate
    ) {
        ExtractionModel extraction = ExtractionModel.builder()
                .type("cni")
                .properties(Stream.of(
                        birthDate != null
                                ? GenericProperty.builder()
                                        .name("date_naissance")
                                        .type("date")
                                        .value(birthDate)
                                        .build()
                                : null,
                        deliveryDate != null
                                ? GenericProperty.builder()
                                        .name("date_delivrance")
                                        .type("date")
                                        .value(deliveryDate)
                                        .build()
                                : null,
                        expirationDate != null
                                ? GenericProperty.builder()
                                        .name("date_expiration")
                                        .type("date")
                                        .value(expirationDate)
                                        .build()
                                : null,
                        cardNumber != null
                                ? GenericProperty.builder()
                                        .name("numero_document")
                                        .type("string")
                                        .value(cardNumber)
                                        .build()
                                : null
                ).filter(Objects::nonNull).toList())
                .build();

        ResultModel result = ResultModel.builder()
                .classification(ClassificationModel.builder().documentType("cni").build())
                .extraction(extraction)
                .barcodes(List.of())
                .build();

        return DocumentIAFileAnalysis.builder()
                .analysisStatus(DocumentIAFileAnalysisStatus.SUCCESS)
                .result(result)
                .build();
    }

    private DocumentIAFileAnalysis iaAnalysisWith2DDoc(
            String cardNumber,
            String birthDate,
            String deliveryDate,
            String expirationDate
    ) {
        // On construit un seul barcode avec des typedData (GenericProperty)
        BarcodeModel barcode = BarcodeModel.builder()
                .type("DATA_MATRIX")
                .typedData(Stream.of(
                        birthDate != null
                                ? GenericProperty.builder()
                                        .name("date_naissance")
                                        .type("date")
                                        .value(birthDate)
                                        .build()
                                : null,
                        deliveryDate != null
                                ? GenericProperty.builder()
                                        .name("date_debut_validite")
                                        .type("date")
                                        .value(deliveryDate)
                                        .build()
                                : null,
                        expirationDate != null
                                ? GenericProperty.builder()
                                        .name("date_fin_validite")
                                        .type("date")
                                        .value(expirationDate)
                                        .build()
                                : null,
                        cardNumber != null
                                ? GenericProperty.builder()
                                        .name("numero_document")
                                        .type("string")
                                        .value(cardNumber)
                                        .build()
                                : null
                ).filter(Objects::nonNull).toList())
                .build();

        ResultModel result = ResultModel.builder()
                .classification(ClassificationModel.builder().documentType("cni").build())
                .barcodes(List.of(barcode))
                .extraction(null)
                .build();

        return DocumentIAFileAnalysis.builder()
                .analysisStatus(DocumentIAFileAnalysisStatus.SUCCESS)
                .result(result)
                .build();
    }

    private Document documentWithIaAnalyses(DocumentIAFileAnalysis... analyses) {
        // Créer un File pour chaque analyse (relation OneToOne)
        List<File> files = Stream.of(analyses)
                .map(analysis -> {
                    File file = File.builder()
                            .documentIAFileAnalysis(analysis)
                            .build();
                    analysis.setFile(file);
                    return file;
                })
                .toList();

        return Document.builder()
                .files(files)
                .build();
    }

    private static FrenchIdentityCardExpirationRule ruleAt(LocalDate today) {
        return new FrenchIdentityCardExpirationRule(Clock.fixed(today.atTime(12, 0).atZone(PARIS).toInstant(), PARIS));
    }

    private static void assertConclusion(RuleValidatorOutput out, RuleValidatorOutput.RuleLevel level, LocalDate expectedDate) {
        Assertions.assertThat(out.ruleLevel()).isEqualTo(level);
        Assertions.assertThat(out.isValid()).isEqualTo(level == RuleValidatorOutput.RuleLevel.PASSED);
        Assertions.assertThat(out.isBlocking()).isFalse();
        Assertions.assertThat(out.rule().getRule()).isEqualTo(DocumentRule.R_FRENCH_IDENTITY_CARD_EXPIRATION);
        Assertions.assertThat(out.rule().getRuleData())
                .isEqualTo(expectedDate == null ? null : new ExpirationRuleData(expectedDate));
    }

    private RuleValidatorOutput validate(Document document) {
        return rule.validate(document);
    }

    // ==========================
    // Tests
    // ==========================

    @Test
    @DisplayName("INCONCLUSIVE si aucune analyse DocumentIA disponible")
    void inconclusive_when_no_analysis() {
        Document doc = Document.builder().files(List.of()).build();
        RuleValidatorOutput out = validate(doc);

        Assertions.assertThat(out.isValid()).isFalse();
        Assertions.assertThat(out.ruleLevel()).isEqualTo(RuleValidatorOutput.RuleLevel.INCONCLUSIVE);
        Assertions.assertThat(out.rule().getRule()).isEqualTo(DocumentRule.R_FRENCH_IDENTITY_CARD_EXPIRATION);
    }

    @Test
    @DisplayName("PASSED quand la date d'expiration (2D-Doc) est dans le futur")
    void passed_when_expiration_in_future_from_2d_doc() {
        Document doc = documentWithIaAnalyses(
                iaAnalysisWith2DDoc("X4RTBPFW4", "1990-07-13", "2022-02-12", "2032-02-11"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.PASSED, LocalDate.of(2032, 2, 11));
    }

    @Test
    @DisplayName("PASSED le dernier jour de validité, FAILED le lendemain")
    void valid_up_to_and_including_the_expiration_date() {
        Document doc = documentWithIaAnalyses(
                iaAnalysisWithExtraction("X4RTBPFW4", "1990-07-13", "2020-02-12", "2030-02-11"));

        assertConclusion(ruleAt(LocalDate.of(2030, 2, 11)).validate(doc),
                RuleValidatorOutput.RuleLevel.PASSED, LocalDate.of(2030, 2, 11));
        assertConclusion(ruleAt(LocalDate.of(2030, 2, 12)).validate(doc),
                RuleValidatorOutput.RuleLevel.FAILED, LocalDate.of(2030, 2, 11));
    }

    @Test
    @DisplayName("PASSED pour une ancienne carte prolongée, jusqu'au dernier jour de la prolongation")
    void passed_when_old_card_is_extended() {
        Document doc = documentWithIaAnalyses(
                iaAnalysisWithExtraction("130692310285", "1965-12-06", "2013-06-22", "2023-06-21"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.PASSED, LocalDate.of(2028, 6, 21));
        assertConclusion(ruleAt(LocalDate.of(2028, 6, 21)).validate(doc),
                RuleValidatorOutput.RuleLevel.PASSED, LocalDate.of(2028, 6, 21));
        assertConclusion(ruleAt(LocalDate.of(2028, 6, 22)).validate(doc),
                RuleValidatorOutput.RuleLevel.FAILED, LocalDate.of(2028, 6, 21));
    }

    // The rule runs on 2019-01-01, when all these cards are past their printed date
    @ParameterizedTest(name = "delivered {0} -> valid until {2}")
    @CsvSource({
            "2004-01-01, 2013-12-31, 2013-12-31",
            "2004-01-02, 2014-01-01, 2019-01-01"
    })
    @DisplayName("La prolongation commence aux cartes délivrées le 2 janvier 2004")
    void extension_starts_with_cards_delivered_on_2_january_2004(String delivery, String printed, LocalDate validUntil) {
        LocalDate today = LocalDate.of(2019, 1, 1);
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction("040192310285", "1965-12-06", delivery, printed));

        assertConclusion(ruleAt(today).validate(doc),
                validUntil.isBefore(today) ? RuleValidatorOutput.RuleLevel.FAILED : RuleValidatorOutput.RuleLevel.PASSED,
                validUntil);
    }

    @ParameterizedTest(name = "delivered {0} -> valid until {2}")
    @CsvSource({
            "2013-12-31, 2023-12-30, 2028-12-30",
            "2014-01-01, 2023-12-31, 2023-12-31"
    })
    @DisplayName("La prolongation s'arrête aux cartes délivrées le 31 décembre 2013")
    void extension_stops_with_cards_delivered_on_31_december_2013(String delivery, String printed, LocalDate validUntil) {
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction("131292310285", "1965-12-06", delivery, printed));

        assertConclusion(validate(doc),
                validUntil.isBefore(TODAY) ? RuleValidatorOutput.RuleLevel.FAILED : RuleValidatorOutput.RuleLevel.PASSED,
                validUntil);
    }

    @ParameterizedTest(name = "born {0} -> valid until {1}")
    @CsvSource({
            "1995-06-22, 2028-06-21", // 18 on the day of delivery
            "1995-06-23, 2023-06-21" // 18 the day after
    })
    @DisplayName("Seules les cartes délivrées à un majeur sont prolongées")
    void only_cards_delivered_to_adults_are_extended(String birthDate, LocalDate validUntil) {
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction("130692310285", birthDate, "2013-06-22", "2023-06-21"));

        assertConclusion(validate(doc),
                validUntil.isBefore(TODAY) ? RuleValidatorOutput.RuleLevel.FAILED : RuleValidatorOutput.RuleLevel.PASSED,
                validUntil);
    }

    @ParameterizedTest(name = "number {0}")
    @ValueSource(strings = {"L01X00T47", "CA00000AA", "592-1234567-89", "13069231028", "N°130692310285"})
    @DisplayName("INCONCLUSIVE pour une carte prolongeable dont le numéro n'est pas au format français (étrangère ou mal lue)")
    void inconclusive_when_extendable_card_has_another_number_format(String cardNumber) {
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction(cardNumber, "1965-12-06", "2013-06-22", "2023-06-21"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.INCONCLUSIVE, null);
    }

    @Test
    @DisplayName("FAILED pour une carte étrangère expirée, délivrée hors de la période de prolongation")
    void failed_when_foreign_card_is_out_of_the_extension_period() {
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction("CA00000AA", "1964-12-30", "2015-05-30", "2025-12-30"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.FAILED, LocalDate.of(2025, 12, 30));
    }

    @ParameterizedTest(name = "number {0}")
    @ValueSource(strings = {"1306 9231 0285", "13O692310285"})
    @DisplayName("La prolongation résiste aux petites erreurs de lecture du numéro")
    void extension_tolerates_small_reading_errors_in_the_number(String cardNumber) {
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction(cardNumber, "1965-12-06", "2013-06-22", "2023-06-21"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.PASSED, LocalDate.of(2028, 6, 21));
    }

    @Test
    @DisplayName("La prolongation ne dépend pas de la lecture du numéro")
    void extension_applies_when_the_number_is_missing() {
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction(null, "1965-12-06", "2013-06-22", "2023-06-21"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.PASSED, LocalDate.of(2028, 6, 21));
    }

    @Test
    @DisplayName("FAILED pour une nouvelle carte expirée, même si son numéro est lu sur 12 chiffres")
    void new_card_is_not_extended_when_its_number_is_misread() {
        // Dates of the new card specimen, with the number Document IA read on its back
        Document doc = documentWithIaAnalyses(
                iaAnalysisWithExtraction("210291000021", "1990-07-13", "2020-02-12", "2030-02-11"));

        assertConclusion(ruleAt(LocalDate.of(2030, 2, 12)).validate(doc),
                RuleValidatorOutput.RuleLevel.FAILED, LocalDate.of(2030, 2, 11));
    }

    @ParameterizedTest(name = "born {0}, delivered {1}")
    @CsvSource({
            "1965-12-06, ",
            ", 2013-06-22",
            ", "
    })
    @DisplayName("INCONCLUSIVE quand la date imprimée est passée et qu'il manque une date pour vérifier la prolongation")
    void inconclusive_when_extension_cannot_be_checked(String birthDate, String deliveryDate) {
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction("130692310285", birthDate, deliveryDate, "2023-06-21"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.INCONCLUSIVE, null);
    }

    @Test
    @DisplayName("FAILED sans date de naissance quand la date de délivrance exclut la prolongation")
    void failed_without_birth_date_when_delivery_rules_the_extension_out() {
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction("150692310285", null, "2015-06-22", "2025-06-21"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.FAILED, LocalDate.of(2025, 6, 21));
    }

    @Test
    @DisplayName("Réunit le recto et le verso déposés dans deux fichiers")
    void merge_front_and_back_files() {
        Document doc = documentWithIaAnalyses(
                iaAnalysisWithExtraction("130692310285", "1965-12-06", null, null),
                iaAnalysisWithExtraction(null, null, "2013-06-22", "2023-06-21"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.PASSED, LocalDate.of(2028, 6, 21));
    }

    @Test
    @DisplayName("Sans date de délivrance, la carte est valide jusqu'à sa date d'expiration incluse")
    void valid_up_to_the_expiration_date_without_delivery_date() {
        Document doc = documentWithIaAnalyses(iaAnalysisWithExtraction("X4RTBPFW4", "1990-07-13", null, "2030-02-11"));
        LocalDate lastDay = LocalDate.of(2030, 2, 11);

        assertConclusion(ruleAt(lastDay).validate(doc), RuleValidatorOutput.RuleLevel.PASSED, lastDay);
        Assertions.assertThat(ruleAt(lastDay.plusDays(1)).validate(doc).ruleLevel()).isEqualTo(RuleValidatorOutput.RuleLevel.INCONCLUSIVE);
    }

    @Test
    @DisplayName("INCONCLUSIVE quand deux cartes ont des dates différentes, quel que soit l'ordre des fichiers")
    void inconclusive_when_two_cards_have_different_dates() {
        DocumentIAFileAnalysis expiredCard = iaAnalysisWithExtraction("150292310285", "1990-07-13", "2015-02-12", "2025-02-11");
        DocumentIAFileAnalysis validCard = iaAnalysisWithExtraction("X4RTBPFW4", "1990-07-13", "2025-02-12", "2035-02-11");

        assertConclusion(validate(documentWithIaAnalyses(expiredCard, validCard)), RuleValidatorOutput.RuleLevel.INCONCLUSIVE, null);
        assertConclusion(validate(documentWithIaAnalyses(validCard, expiredCard)), RuleValidatorOutput.RuleLevel.INCONCLUSIVE, null);
    }

    @Test
    @DisplayName("INCONCLUSIVE quand le verso de l'ancienne carte accompagne le verso de la nouvelle")
    void inconclusive_when_only_the_delivery_dates_differ() {
        DocumentIAFileAnalysis oldCardBack = iaAnalysisWithExtraction(null, null, "2013-06-22", "2023-06-21");
        DocumentIAFileAnalysis newCardBack = iaAnalysisWithExtraction("X4RTBPFW4", null, "2022-02-12", null);

        assertConclusion(validate(documentWithIaAnalyses(oldCardBack, newCardBack)), RuleValidatorOutput.RuleLevel.INCONCLUSIVE, null);
    }

    @Test
    @DisplayName("La même carte déposée deux fois reste conclusive")
    void same_card_uploaded_twice_is_conclusive() {
        Document doc = documentWithIaAnalyses(
                iaAnalysisWithExtraction("X4RTBPFW4", "1990-07-13", "2022-02-12", "2032-02-11"),
                iaAnalysisWithExtraction("X4RTBPFW4", "1990-07-13", "2022-02-12", "2032-02-11"));

        assertConclusion(validate(doc), RuleValidatorOutput.RuleLevel.PASSED, LocalDate.of(2032, 2, 11));
    }

    @ParameterizedTest(name = "classified as {0}")
    @ValueSource(strings = {"passeport", "autre"})
    @DisplayName("Ignore les dates lues sur un fichier qui n'est pas une carte d'identité")
    void ignore_dates_read_on_other_document_types(String documentType) {
        DocumentIAFileAnalysis card = iaAnalysisWithExtraction("X4RTBPFW4", "1990-07-13", "2014-02-12", "2024-02-11");
        DocumentIAFileAnalysis otherFile = iaAnalysisWithExtraction("20AA00000", "1990-07-13", "2024-01-01", "2033-12-31");
        otherFile.getResult().getClassification().setDocumentType(documentType);

        assertConclusion(validate(documentWithIaAnalyses(card, otherFile)),
                RuleValidatorOutput.RuleLevel.FAILED, LocalDate.of(2024, 2, 11));
    }

    @Test
    @DisplayName("Utilise l'extraction si le 2D-Doc ne contient pas de dates")
    void use_extraction_when_2d_doc_missing() {
        LocalDate future = TODAY.plusYears(2);
        // Analyse sans barcodes (ou barcodes vides) mais avec extraction complète
        DocumentIAFileAnalysis analysis = iaAnalysisWithExtraction(
                "123456789",
                "1990-01-01",
                future.minusYears(10).toString(),
                future.toString()
        );

        Document doc = documentWithIaAnalyses(analysis);
        RuleValidatorOutput out = validate(doc);

        Assertions.assertThat(out.isValid()).isTrue();
        Assertions.assertThat(out.ruleLevel()).isEqualTo(RuleValidatorOutput.RuleLevel.PASSED);
    }

    @Test
    @DisplayName("INCONCLUSIVE quand aucune date d'expiration trouvée ni en 2D-Doc ni en extraction")
    void inconclusive_when_no_expiration_anywhere() {
        DocumentIAFileAnalysis analysis = iaAnalysisWithExtraction(
                "123456789",
                "1990-01-01",
                null,
                null
        );

        Document doc = documentWithIaAnalyses(analysis);
        RuleValidatorOutput out = validate(doc);

        Assertions.assertThat(out.isValid()).isFalse();
        Assertions.assertThat(out.ruleLevel()).isEqualTo(RuleValidatorOutput.RuleLevel.INCONCLUSIVE);
    }
}
