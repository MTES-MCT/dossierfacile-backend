package fr.dossierfacile.document.analysis.rule.validator.french_identity_card;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentIAFileAnalysis;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.BaseDocumentIAValidator;

import java.util.List;

public abstract class BaseFrenchIdentityCardValidator extends BaseDocumentIAValidator {

    public static final String DOCUMENT_IA_DOCUMENT_TYPE = "cni";

    /**
     * Keeps only the files recognised as identity cards. A document may also contain a passport or a
     * renewal receipt, whose name and dates must not be merged with those of the card.
     */
    protected List<DocumentIAFileAnalysis> getIdentityCardAnalyses(Document document) {
        return getSuccessfulDocumentIAAnalyses(document).stream()
                .filter(analysis -> {
                    var classification = analysis.getResult().getClassification();
                    return classification != null && DOCUMENT_IA_DOCUMENT_TYPE.equals(classification.getDocumentType());
                })
                .toList();
    }
}
