package fr.dossierfacile.document.analysis.rule.validator.french_identity_card;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentAnalysisRule;
import fr.dossierfacile.common.entity.DocumentIAFileAnalysis;
import fr.dossierfacile.common.entity.DocumentRule;
import fr.dossierfacile.common.entity.rule.ExpirationRuleData;
import fr.dossierfacile.document.analysis.rule.validator.RuleValidatorOutput;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAMergerMapper;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.document_ia_model.DocumentExpiration;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

/*
 * Rule R_FRENCH_IDENTITY_CARD_EXPIRATION:
 *
 * The card is valid up to and including its expiration date.
 *
 * Five-year extension (décret n° 2013-1188 du 18 décembre 2013, art. 10): a French card delivered to
 * an adult between 2 January 2004 and 31 December 2013 stays valid five years after the printed date.
 * Cards delivered to minors and cards in the new format (since 2021) are not extended.
 *
 * Decisions:
 * - PASSED / FAILED: the rule data contains the date used, extension included.
 * - INCONCLUSIVE: the expiration date is missing, the files show several cards with different dates, or
 *   the printed date is past and the extension cannot be checked (delivery date or birth date missing,
 *   card number in another format).
 */
public class FrenchIdentityCardExpirationRule extends BaseFrenchIdentityCardValidator {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final LocalDate EXTENSION_FIRST_DELIVERY_DATE = LocalDate.of(2004, 1, 2);
    private static final LocalDate EXTENSION_LAST_DELIVERY_DATE = LocalDate.of(2013, 12, 31);
    private static final int EXTENSION_YEARS = 5;
    private static final int ADULT_AGE = 18;

    // 12 digits. Letters are accepted because OCR may read "O" for "0".
    private static final Pattern OLD_FRENCH_CARD_NUMBER = Pattern.compile("[0-9A-Za-z]{12}");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00A0]+");

    private final Clock clock;

    public FrenchIdentityCardExpirationRule() {
        this(Clock.system(PARIS));
    }

    public FrenchIdentityCardExpirationRule(Clock clock) {
        this.clock = clock;
    }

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
        return DocumentRule.R_FRENCH_IDENTITY_CARD_EXPIRATION;
    }

    @Override
    public RuleValidatorOutput validate(Document document) {
        LocalDate today = LocalDate.now(clock);
        var analyses = getIdentityCardAnalyses(document);

        if (hasSeveralCards(analyses)) {
            return inconclusiveOutput();
        }

        return new DocumentIAMergerMapper().map(analyses, DocumentExpiration.class)
                .flatMap(card -> resolveExpirationDate(card, today))
                .map(expirationDate -> conclusiveOutput(expirationDate, today))
                .orElseGet(this::inconclusiveOutput);
    }

    // The front and the back of one card do not show two values for the same date.
    private boolean hasSeveralCards(List<DocumentIAFileAnalysis> analyses) {
        var cards = analyses.stream()
                .map(analysis -> new DocumentIAMergerMapper().map(List.of(analysis), DocumentExpiration.class))
                .flatMap(Optional::stream)
                .toList();
        return hasDifferentValues(cards, card -> card.expirationDate) || hasDifferentValues(cards, card -> card.deliveryDate);
    }

    private boolean hasDifferentValues(List<DocumentExpiration> cards, Function<DocumentExpiration, LocalDate> date) {
        return cards.stream().map(date).filter(Objects::nonNull).distinct().count() > 1;
    }

    /**
     * Returns the date until which the card is valid, or empty when the extracted data is not enough to know it.
     */
    private Optional<LocalDate> resolveExpirationDate(DocumentExpiration card, LocalDate today) {
        LocalDate printedDate = card.expirationDate;
        if (printedDate == null) {
            return Optional.empty();
        }

        if (!printedDate.isBefore(today)) {
            return Optional.of(printedDate);
        }

        if (card.deliveryDate == null) {
            return Optional.empty();
        }

        if (!isDeliveredInExtensionPeriod(card.deliveryDate)) {
            return Optional.of(printedDate);
        }

        if (card.birthDate == null) {
            return Optional.empty();
        }

        boolean adultAtDelivery = !card.birthDate.plusYears(ADULT_AGE).isAfter(card.deliveryDate);
        if (!adultAtDelivery) {
            return Optional.of(printedDate);
        }

        return hasOtherCardNumberFormat(card) ? Optional.empty() : Optional.of(printedDate.plusYears(EXTENSION_YEARS));
    }

    private boolean isDeliveredInExtensionPeriod(LocalDate deliveryDate) {
        return !deliveryDate.isBefore(EXTENSION_FIRST_DELIVERY_DATE) && !deliveryDate.isAfter(EXTENSION_LAST_DELIVERY_DATE);
    }

    // Another format means either a foreign card, which is not extended, or a misread French number.
    private boolean hasOtherCardNumberFormat(DocumentExpiration card) {
        if (card.cardNumber == null || card.cardNumber.isBlank()) {
            return false;
        }
        String number = WHITESPACE.matcher(card.cardNumber).replaceAll("");
        return !OLD_FRENCH_CARD_NUMBER.matcher(number).matches();
    }

    private RuleValidatorOutput conclusiveOutput(LocalDate expirationDate, LocalDate today) {
        var ruleData = new ExpirationRuleData(expirationDate);
        if (expirationDate.isBefore(today)) {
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

    @Override
    protected boolean isValid(Document document) {
        return false;
    }
}
