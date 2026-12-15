package fr.dossierfacile.document.analysis.rule.validator.document_ia;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.File;

import java.util.Objects;

/*
 * Rule R_DOCUMENT_IA_ANALYSED (variant BI - every file):
 *
 * HasBeenDocumentIAAnalysedBI ignores the files that were never sent to Document IA, for example those
 * uploaded before the feature flag was enabled. This variant is INCONCLUSIVE when there is one, because
 * the missing file may be the expected document.
 */
public class EveryFileDocumentIAAnalysedBI extends HasBeenDocumentIAAnalysedBI {

    @Override
    protected boolean isValid(Document document) {
        return super.isValid(document)
                && document.getFiles().stream().map(File::getDocumentIAFileAnalysis).allMatch(Objects::nonNull);
    }
}
