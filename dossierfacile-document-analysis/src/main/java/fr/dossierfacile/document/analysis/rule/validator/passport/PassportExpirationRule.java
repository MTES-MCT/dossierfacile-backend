package fr.dossierfacile.document.analysis.rule.validator.passport;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentAnalysisRule;
import fr.dossierfacile.common.entity.DocumentRule;
import fr.dossierfacile.common.entity.rule.ExpirationRuleData;
import fr.dossierfacile.document.analysis.rule.validator.RuleValidatorOutput;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAMergerMapper;
import fr.dossierfacile.document.analysis.rule.validator.passport.document_ia_model.PassportExpiration;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/*
 * Rule R_PASSPORT_EXPIRATION:
 *
 * The passport is valid up to and including the printed expiration date. The five-year extension of
 * French identity cards does not apply to passports.
 *
 * Decisions:
 * - PASSED / FAILED: the rule data contains the printed date.
 * - INCONCLUSIVE: the date is missing, or the files show several passports with different dates.
 */
public class PassportExpirationRule extends BasePassportValidator {

    private final Clock clock;

    public PassportExpirationRule() {
        this(Clock.system(ZoneId.of("Europe/Paris")));
    }

    public PassportExpirationRule(Clock clock) {
        this.clock = clock;
    }

    @Override
    protected DocumentRule getRule() {
        return DocumentRule.R_PASSPORT_EXPIRATION;
    }

    @Override
    public RuleValidatorOutput validate(Document document) {
        List<LocalDate> expirationDates = getPassportAnalyses(document).stream()
                .map(analysis -> new DocumentIAMergerMapper().map(List.of(analysis), PassportExpiration.class))
                .flatMap(Optional::stream)
                .map(passport -> passport.expirationDate)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        return expirationDates.size() == 1 ? conclusiveOutput(expirationDates.getFirst()) : inconclusiveOutput();
    }

    private RuleValidatorOutput conclusiveOutput(LocalDate expirationDate) {
        var ruleData = new ExpirationRuleData(expirationDate);
        if (expirationDate.isBefore(LocalDate.now(clock))) {
            return new RuleValidatorOutput(false, isBlocking(), DocumentAnalysisRule.documentFailedRuleFromWithData(getRule(), ruleData),
                    RuleValidatorOutput.RuleLevel.FAILED);
        }
        return new RuleValidatorOutput(true, isBlocking(), DocumentAnalysisRule.documentPassedRuleFromWithData(getRule(), ruleData),
                RuleValidatorOutput.RuleLevel.PASSED);
    }

    private RuleValidatorOutput inconclusiveOutput() {
        return new RuleValidatorOutput(false, isBlocking(), DocumentAnalysisRule.documentInconclusiveRuleFrom(getRule()),
                RuleValidatorOutput.RuleLevel.INCONCLUSIVE);
    }
}
