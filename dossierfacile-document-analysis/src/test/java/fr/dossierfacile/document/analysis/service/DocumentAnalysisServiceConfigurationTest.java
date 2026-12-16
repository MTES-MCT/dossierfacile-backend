package fr.dossierfacile.document.analysis.service;

import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.document.analysis.rule.AvisImpositionRulesValidationService;
import fr.dossierfacile.document.analysis.rule.BulletinSalaireRulesValidationService;
import fr.dossierfacile.document.analysis.rule.CarteNationalIdentiteRulesValidationService;
import fr.dossierfacile.document.analysis.rule.PassportRulesValidationService;
import fr.dossierfacile.document.analysis.rule.ProfessionalRulesValidationService;
import fr.dossierfacile.document.analysis.rule.VisaleCertificateRulesValidationService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentAnalysisServiceConfigurationTest {

    @Test
    void should_use_the_dedicated_rules_for_identity_cards_and_passports() {
        var validators = new DocumentAnalysisServiceConfiguration().documentSubCategoryValidatorMap(
                new CarteNationalIdentiteRulesValidationService(),
                new PassportRulesValidationService(),
                new BulletinSalaireRulesValidationService(),
                new AvisImpositionRulesValidationService(),
                new VisaleCertificateRulesValidationService(),
                new ProfessionalRulesValidationService());

        assertThat(validators.get(DocumentSubCategory.FRENCH_IDENTITY_CARD)).isInstanceOf(CarteNationalIdentiteRulesValidationService.class);
        assertThat(validators.get(DocumentSubCategory.FRENCH_PASSPORT)).isInstanceOf(PassportRulesValidationService.class);
    }
}
