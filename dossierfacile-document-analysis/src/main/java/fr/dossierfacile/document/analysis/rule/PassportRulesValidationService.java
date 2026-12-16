package fr.dossierfacile.document.analysis.rule;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.document.analysis.rule.validator.AbstractDocumentRuleValidator;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.AtLeastOneClassificationValidatorB;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.EveryFileDocumentIAAnalysedBI;
import fr.dossierfacile.document.analysis.rule.validator.passport.BasePassportValidator;
import fr.dossierfacile.document.analysis.rule.validator.passport.PassportExpirationRule;
import fr.dossierfacile.document.analysis.rule.validator.passport.PassportNameMatch;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class PassportRulesValidationService extends AbstractRulesValidationService {

    @Override
    List<AbstractDocumentRuleValidator> getDocumentRuleValidators(Document document) {
        return List.of(
                new EveryFileDocumentIAAnalysedBI(),
                // One recognised passport is enough, because the user may add a renewal receipt or an identity card next to it.
                new AtLeastOneClassificationValidatorB(List.of(BasePassportValidator.DOCUMENT_IA_DOCUMENT_TYPE)),
                new PassportNameMatch(),
                new PassportExpirationRule()
        );
    }
}
