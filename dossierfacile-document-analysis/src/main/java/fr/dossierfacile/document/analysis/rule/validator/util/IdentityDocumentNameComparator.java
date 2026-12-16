package fr.dossierfacile.document.analysis.rule.validator.util;

import fr.dossierfacile.document.analysis.rule.validator.RuleValidatorOutput.RuleLevel;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.document_ia_model.DocumentIdentity;
import fr.dossierfacile.document.analysis.util.NameUtil;

/**
 * Compares the name of the tenant or the guarantor with the name read on their identity card or passport.
 */
public final class IdentityDocumentNameComparator {

    private IdentityDocumentNameComparator() {}

    public static RuleLevel compare(DocumentIdentity expectedIdentity, DocumentIdentity extractedIdentity) {
        if (!isComparable(expectedIdentity)) {
            return RuleLevel.INCONCLUSIVE;
        }
        if (NameUtil.isNameMatching(expectedIdentity, extractedIdentity)) {
            return RuleLevel.PASSED;
        }
        // TODO: Document IA returns only the first of the first names printed on an identity card or a passport.
        //  We asked for all of them in December 2026. Once it returns them, read them in DocumentIdentity and
        //  PassportIdentity, then remove this condition so that a different first name is an error again.
        if (!extractedIdentity.hasAllFirstNames() && NameUtil.isLastNameMatching(expectedIdentity, extractedIdentity)) {
            return RuleLevel.INCONCLUSIVE;
        }
        return RuleLevel.FAILED;
    }

    // An empty last name, or one with only a hyphen, would match every last name.
    // A first name without any letter would never match.
    private static boolean isComparable(DocumentIdentity identity) {
        return NameUtil.hasLetter(identity.getLastName())
                && identity.getFirstNames().stream().anyMatch(NameUtil::hasLetter);
    }
}
