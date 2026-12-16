package fr.dossierfacile.document.analysis.rule.validator.french_identity_card.document_ia_model;

import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.utils.IDocumentIdentity;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAField;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAModel;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.PropertyTransformer;
import fr.dossierfacile.document.analysis.util.NameUtil;
import lombok.Setter;

import java.util.List;

@Setter
@DocumentIAModel(documentCategory = DocumentCategory.IDENTIFICATION, documentSubCategory = DocumentSubCategory.FRENCH_IDENTITY_CARD)
public class DocumentIdentity implements IDocumentIdentity {

    public static class NameNormalizerTransformer implements PropertyTransformer<String, List<String>> {
        @Override
        public List<String> transform(String input) {
            if (input == null) {
                return List.of();
            }
            return List.of(input.split("/"));
        }
    }

    @DocumentIAField(twoDDocName = "nom_patronymique", extractionName = "nom")
    public String lastName;

    @DocumentIAField(twoDDocName = "nom_usage")
    public String preferredName;

    @DocumentIAField(
            twoDDocName = "liste_prenoms",
            transformer = NameNormalizerTransformer.class
    )
    public List<String> firstNames;

    @DocumentIAField(twoDDocName = "prenom", extractionName = "prenom")
    public String firstName;

    public DocumentIdentity() {
        this.lastName = null;
        this.preferredName = null;
        this.firstNames = List.of();
    }

    public DocumentIdentity(List<String> firstNames, String lastName, String preferredName) {
        this.firstNames = firstNames;
        this.lastName = lastName;
        this.preferredName = preferredName;
    }

    public DocumentIdentity(List<String> firstNames, String lastName) {
        this.firstNames = firstNames;
        this.lastName = lastName;
    }

    @Override
    public List<String> getFirstNames() {
        if (firstNames == null || firstNames.isEmpty()) {
            if (firstName == null) {
                return List.of();
            }
            return List.of(firstName);
        }
        return firstNames;
    }

    /**
     * Only the 2D-Doc of an identity card lists all the first names. Document IA reads a single one on the
     * image, stored in {@link #firstName}.
     */
    public boolean hasAllFirstNames() {
        return firstNames != null && firstNames.stream().anyMatch(NameUtil::hasLetter);
    }

    public String getFirstNamesAsString() {
        return String.join(" ", getFirstNames());
    }

    @Override
    public String getLastName() {
        return lastName;
    }

    @Override
    public String getPreferredName() {
        return preferredName;
    }

    public boolean isValid() {

        if (lastName == null && preferredName == null) {
            return false;
        }

        return !getFirstNames().isEmpty();
    }
}
