package fr.dossierfacile.document.analysis.rule.validator.passport;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentAnalysisRule;
import fr.dossierfacile.common.entity.DocumentRule;
import fr.dossierfacile.common.entity.rule.NamesRuleData;
import fr.dossierfacile.document.analysis.rule.validator.RuleValidatorOutput;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAMergerMapper;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.document_ia_model.DocumentIdentity;
import fr.dossierfacile.document.analysis.rule.validator.passport.document_ia_model.PassportIdentity;
import fr.dossierfacile.document.analysis.rule.validator.util.IdentityDocumentNameComparator;

import java.util.List;
import java.util.Optional;

/*
 * Rule R_PASSPORT_NAME_MATCH:
 *
 * Compares the name read on the passport with the name of the tenant or the guarantor. The two pages of
 * a passport may be in two files, and the last file with a readable name is used.
 *
 * Decisions:
 * - PASSED / FAILED: the rule data contains the expected name and the name read on the passport.
 * - INCONCLUSIVE: the last name or the first name could not be read, and the rule data contains only the expected
 *   name. Or the names cannot be compared (see IdentityDocumentNameComparator), and it contains both names.
 */
public class PassportNameMatch extends BasePassportValidator {

    @Override
    protected DocumentRule getRule() {
        return DocumentRule.R_PASSPORT_NAME_MATCH;
    }

    @Override
    public RuleValidatorOutput validate(Document document) {
        var expectedIdentity = getNamesFromDocument(document);
        if (expectedIdentity == null) {
            return inconclusiveOutput(null);
        }

        var expectedName = toRuleDataName(expectedIdentity);

        return getPassportAnalyses(document).reversed().stream()
                .map(analysis -> new DocumentIAMergerMapper().map(List.of(analysis), PassportIdentity.class))
                .flatMap(Optional::stream)
                .map(PassportIdentity::toDocumentIdentity)
                .flatMap(Optional::stream)
                .findFirst()
                .map(passportIdentity -> output(
                        IdentityDocumentNameComparator.compare(expectedIdentity, passportIdentity),
                        new NamesRuleData(expectedName, List.of(toRuleDataName(passportIdentity)))))
                .orElseGet(() -> inconclusiveOutput(new NamesRuleData(expectedName, List.of())));
    }

    private static NamesRuleData.Name toRuleDataName(DocumentIdentity identity) {
        return new NamesRuleData.Name(identity.getFirstNamesAsString(), identity.getLastName(), identity.getPreferredName());
    }

    private RuleValidatorOutput output(RuleValidatorOutput.RuleLevel level, NamesRuleData ruleData) {
        return switch (level) {
            case PASSED -> new RuleValidatorOutput(true, isBlocking(), DocumentAnalysisRule.documentPassedRuleFromWithData(getRule(), ruleData), level);
            case FAILED -> new RuleValidatorOutput(false, isBlocking(), DocumentAnalysisRule.documentFailedRuleFromWithData(getRule(), ruleData), level);
            case INCONCLUSIVE -> inconclusiveOutput(ruleData);
        };
    }

    private RuleValidatorOutput inconclusiveOutput(NamesRuleData ruleData) {
        return new RuleValidatorOutput(false, isBlocking(), DocumentAnalysisRule.documentInconclusiveRuleFromWithData(getRule(), ruleData),
                RuleValidatorOutput.RuleLevel.INCONCLUSIVE);
    }
}
