package fr.dossierfacile.document.analysis.rule.validator.french_identity_card;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentAnalysisRule;
import fr.dossierfacile.common.entity.DocumentRule;
import fr.dossierfacile.common.entity.rule.NamesRuleData;
import fr.dossierfacile.document.analysis.rule.validator.RuleValidatorOutput;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAMergerMapper;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.document_ia_model.DocumentIdentity;
import fr.dossierfacile.document.analysis.rule.validator.util.IdentityDocumentNameComparator;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

@Slf4j
public class FrenchIdentityCardNameMatch extends BaseFrenchIdentityCardValidator {

    @Override
    protected boolean isBlocking() {
        return false;
    }

    @Override
    protected boolean isInconclusive() {
        return true;
    }

    @Override
    protected DocumentRule getRule() {
        return DocumentRule.R_FRENCH_IDENTITY_CARD_NAME_MATCH;
    }

    @Override
    public RuleValidatorOutput validate(Document document) {
        var documentIAAnalyses = this.getIdentityCardAnalyses(document);

        var nameToMatch = getNamesFromDocument(document);

        NamesRuleData namesRuleData = null;

        if (nameToMatch != null) {
            var expectedName = new NamesRuleData.Name(
                    nameToMatch.getFirstNamesAsString(),
                    nameToMatch.getLastName(),
                    nameToMatch.getPreferredName()
            );

            namesRuleData = new NamesRuleData(expectedName, List.of());
        }

        if (documentIAAnalyses.isEmpty()) {
            return new RuleValidatorOutput(false, isBlocking(), DocumentAnalysisRule.documentInconclusiveRuleFromWithData(getRule(), namesRuleData),
                    RuleValidatorOutput.RuleLevel.INCONCLUSIVE);
        }

        if (nameToMatch == null) {
            return new RuleValidatorOutput(false, isBlocking(), DocumentAnalysisRule.documentInconclusiveRuleFromWithData(getRule(), namesRuleData),
                    RuleValidatorOutput.RuleLevel.INCONCLUSIVE);
        }

        var extractedIdentity = new DocumentIAMergerMapper().map(documentIAAnalyses, DocumentIdentity.class);

        if (extractedIdentity.isEmpty() || !extractedIdentity.get().isValid()) {
            return new RuleValidatorOutput(false, isBlocking(), DocumentAnalysisRule.documentInconclusiveRuleFromWithData(getRule(), namesRuleData),
                    RuleValidatorOutput.RuleLevel.INCONCLUSIVE);
        }

        var listOfExtractedNames = List.of(
                new NamesRuleData.Name(
                        extractedIdentity.get().getFirstNamesAsString(),
                        extractedIdentity.get().getLastName(),
                        extractedIdentity.get().getPreferredName()
                )
        );

        namesRuleData = new NamesRuleData(
                namesRuleData,
                listOfExtractedNames
        );

        var level = IdentityDocumentNameComparator.compare(nameToMatch, extractedIdentity.get());

        return switch (level) {
            case PASSED -> new RuleValidatorOutput(true, isBlocking(), DocumentAnalysisRule.documentPassedRuleFromWithData(getRule(), namesRuleData), level);
            case FAILED -> new RuleValidatorOutput(false, isBlocking(), DocumentAnalysisRule.documentFailedRuleFromWithData(getRule(), namesRuleData), level);
            case INCONCLUSIVE ->
                new RuleValidatorOutput(false, isBlocking(), DocumentAnalysisRule.documentInconclusiveRuleFromWithData(getRule(), namesRuleData), level);
        };
    }

    @Override
    protected boolean isValid(Document document) {
        return false;
    }
}
