package fr.dossierfacile.document.analysis.service;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentIAFileAnalysis;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.model.document_ia.DocumentIAResultModel;
import org.springframework.web.multipart.MultipartFile;

public interface DocumentIAService {
    void saveFileAnalysis(DocumentIAResultModel payload);

    void sendForAnalysis(MultipartFile multipartFile, File file, Document document, long tenantId);

    void analyseDocument(Document document);

    /**
     * Removes the analysis report of a document it no longer describes, for example after a change of document type.
     */
    void detachAnalysisReport(Document document);

    void checkAnalysisStatus(DocumentIAFileAnalysis documentIAFileAnalysis);

    /**
     * Marks the analysis as failed if Document IA has not finished it within the timeout.
     *
     * @return true if the analysis has timed out
     */
    boolean failIfTimedOut(DocumentIAFileAnalysis documentIAFileAnalysis);
}