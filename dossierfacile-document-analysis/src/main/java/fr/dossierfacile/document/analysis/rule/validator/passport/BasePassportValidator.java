package fr.dossierfacile.document.analysis.rule.validator.passport;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentIAFileAnalysis;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.BaseDocumentIAValidator;

import java.util.List;

public abstract class BasePassportValidator extends BaseDocumentIAValidator {

    // Document IA gives the same type to French and foreign passports
    public static final String DOCUMENT_IA_DOCUMENT_TYPE = "passeport";

    /**
     * Keeps only the files recognised as passports. A document may also contain an identity card or a
     * renewal receipt, whose name and dates must not be merged with those of the passport.
     */
    protected List<DocumentIAFileAnalysis> getPassportAnalyses(Document document) {
        return getAnalysesClassifiedAs(document, DOCUMENT_IA_DOCUMENT_TYPE);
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
    protected boolean isValid(Document document) {
        return false;
    }
}
