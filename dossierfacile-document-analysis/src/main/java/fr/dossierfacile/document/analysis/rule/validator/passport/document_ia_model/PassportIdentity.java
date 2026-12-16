package fr.dossierfacile.document.analysis.rule.validator.passport.document_ia_model;

import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAField;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAModel;
import fr.dossierfacile.document.analysis.rule.validator.french_identity_card.document_ia_model.DocumentIdentity;
import fr.dossierfacile.document.analysis.util.NameUtil;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Optional;

@Setter
@NoArgsConstructor
@DocumentIAModel(documentCategory = DocumentCategory.IDENTIFICATION, documentSubCategory = DocumentSubCategory.FRENCH_PASSPORT)
public class PassportIdentity {

    private static final String MISSING_VALUE = "NULL";

    @DocumentIAField(extractionName = "nom")
    public String lastName;

    @DocumentIAField(extractionName = "prenom")
    public String firstName;

    /**
     * Returns empty when one of the names is unreadable. Document IA must fill both fields for a passport,
     * so it returns the text "null" when it does not find them, for example on the signature page.
     */
    public Optional<DocumentIdentity> toDocumentIdentity() {
        if (isMissing(lastName) || isMissing(firstName)) {
            return Optional.empty();
        }
        var identity = new DocumentIdentity();
        identity.setLastName(lastName);
        identity.setFirstName(firstName);
        return Optional.of(identity);
    }

    // A name without any letter would match every name
    private static boolean isMissing(String name) {
        String letters = NameUtil.sanitizeForComparison(name);
        return letters.isEmpty() || MISSING_VALUE.equals(letters);
    }
}
