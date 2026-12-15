package fr.dossierfacile.document.analysis.rule;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.document.analysis.rule.validator.AbstractDocumentRuleValidator;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.AtLeastOneClassificationValidatorB;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.EveryFileDocumentIAAnalysedBI;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.BaseFrenchIdentityCardValidator;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.FrenchIdentityCardExpirationRule;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.FrenchIdentityCardNameMatch;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class CarteNationalIdentiteRulesValidationService extends AbstractRulesValidationService {

    @Override
    List<AbstractDocumentRuleValidator> getDocumentRuleValidators(Document document) {
        return List.of(
                new EveryFileDocumentIAAnalysedBI(),
                // One recognised card is enough, because the user may add a renewal receipt or a passport next to it.
                new AtLeastOneClassificationValidatorB(List.of(BaseFrenchIdentityCardValidator.DOCUMENT_IA_DOCUMENT_TYPE)),
                new FrenchIdentityCardNameMatch(),
                new FrenchIdentityCardExpirationRule()
        );
    }
}
