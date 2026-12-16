package fr.dossierfacile.document.analysis.service;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DocumentAnalysisReport;
import fr.dossierfacile.common.entity.DocumentAnalysisRule;
import fr.dossierfacile.common.entity.DocumentAnalysisStatus;
import fr.dossierfacile.common.entity.DocumentIAFileAnalysis;
import fr.dossierfacile.common.entity.DocumentRule;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.entity.Guarantor;
import fr.dossierfacile.common.enums.DocumentIAFileAnalysisStatus;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.model.document_ia.ClassificationModel;
import fr.dossierfacile.common.model.document_ia.ResultModel;
import fr.dossierfacile.common.repository.DocumentAnalysisReportRepository;
import fr.dossierfacile.common.repository.DocumentCommonRepository;
import fr.dossierfacile.document.analysis.rule.AbstractRulesValidationService;
import fr.dossierfacile.document.analysis.rule.PassportRulesValidationService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentAnalysisServiceImplTest {

    @Mock
    private Map<DocumentSubCategory, AbstractRulesValidationService> mapOfValidators;
    @Mock
    private DocumentCommonRepository documentRepository;
    @Mock
    private DocumentAnalysisReportRepository documentAnalysisReportRepository;

    @InjectMocks
    private DocumentAnalysisServiceImpl documentAnalysisService;

    @Test
    void should_do_nothing_if_no_validator() {
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.MY_NAME)
                .build();
        when(mapOfValidators.get(DocumentSubCategory.MY_NAME)).thenReturn(null);

        documentAnalysisService.analyseDocument(document);

        verify(documentAnalysisReportRepository, never()).save(any());
        verify(documentRepository, never()).save(any());
    }

    @Test
    void should_analyse_document_status_denied() {
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.MY_NAME)
                .build();
        AbstractRulesValidationService validator = mock(AbstractRulesValidationService.class);

        when(mapOfValidators.get(DocumentSubCategory.MY_NAME)).thenReturn(validator);
        when(validator.process(eq(document), any(DocumentAnalysisReport.class)))
                .thenAnswer(invocation -> {
                    DocumentAnalysisReport report = invocation.getArgument(1);
                    report.setFailedRules(List.of(DocumentAnalysisRule.builder().rule(DocumentRule.R_TAX_PARSE).build()));
                    return report;
                });

        documentAnalysisService.analyseDocument(document);

        ArgumentCaptor<DocumentAnalysisReport> reportCaptor = ArgumentCaptor.forClass(DocumentAnalysisReport.class);
        verify(documentAnalysisReportRepository).save(reportCaptor.capture());
        DocumentAnalysisReport report = reportCaptor.getValue();

        Assertions.assertEquals(DocumentAnalysisStatus.DENIED, report.getAnalysisStatus());
        verify(documentRepository).save(document);
    }

    @Test
    void should_analyse_document_status_undefined_when_inconclusive() {
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.MY_NAME)
                .build();
        AbstractRulesValidationService validator = mock(AbstractRulesValidationService.class);

        when(mapOfValidators.get(DocumentSubCategory.MY_NAME)).thenReturn(validator);
        when(validator.process(eq(document), any(DocumentAnalysisReport.class)))
                .thenAnswer(invocation -> {
                    DocumentAnalysisReport report = invocation.getArgument(1);
                    report.setInconclusiveRules(List.of(DocumentAnalysisRule.builder().rule(DocumentRule.R_TAX_PARSE).build()));
                    return report;
                });

        documentAnalysisService.analyseDocument(document);

        ArgumentCaptor<DocumentAnalysisReport> reportCaptor = ArgumentCaptor.forClass(DocumentAnalysisReport.class);
        verify(documentAnalysisReportRepository).save(reportCaptor.capture());
        DocumentAnalysisReport report = reportCaptor.getValue();

        Assertions.assertEquals(DocumentAnalysisStatus.UNDEFINED, report.getAnalysisStatus());
        verify(documentRepository).save(document);
    }

    @Test
    void should_analyse_document_status_checked() {
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.MY_NAME)
                .build();
        AbstractRulesValidationService validator = mock(AbstractRulesValidationService.class);

        when(mapOfValidators.get(DocumentSubCategory.MY_NAME)).thenReturn(validator);
        when(validator.process(eq(document), any(DocumentAnalysisReport.class)))
                .thenAnswer(invocation -> {
                    DocumentAnalysisReport report = invocation.getArgument(1);
                    report.setPassedRules(List.of(DocumentAnalysisRule.builder().rule(DocumentRule.R_TAX_PARSE).build()));
                    return report;
                });

        documentAnalysisService.analyseDocument(document);

        ArgumentCaptor<DocumentAnalysisReport> reportCaptor = ArgumentCaptor.forClass(DocumentAnalysisReport.class);
        verify(documentAnalysisReportRepository).save(reportCaptor.capture());
        DocumentAnalysisReport report = reportCaptor.getValue();

        Assertions.assertEquals(DocumentAnalysisStatus.CHECKED, report.getAnalysisStatus());
        verify(documentRepository).save(document);
    }

    @Test
    void should_analyse_document_status_undefined_when_empty() {
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.MY_NAME)
                .build();
        AbstractRulesValidationService validator = mock(AbstractRulesValidationService.class);

        when(mapOfValidators.get(DocumentSubCategory.MY_NAME)).thenReturn(validator);
        when(validator.process(eq(document), any(DocumentAnalysisReport.class)))
                .thenAnswer(invocation -> {
                    DocumentAnalysisReport report = invocation.getArgument(1);
                    report.setFailedRules(Collections.emptyList());
                    report.setPassedRules(Collections.emptyList());
                    report.setInconclusiveRules(Collections.emptyList());
                    return report;
                });

        documentAnalysisService.analyseDocument(document);

        ArgumentCaptor<DocumentAnalysisReport> reportCaptor = ArgumentCaptor.forClass(DocumentAnalysisReport.class);
        verify(documentAnalysisReportRepository).save(reportCaptor.capture());
        DocumentAnalysisReport report = reportCaptor.getValue();

        Assertions.assertEquals(DocumentAnalysisStatus.UNDEFINED, report.getAnalysisStatus());
        verify(documentRepository).save(document);
    }

    @Test
    void should_have_undefined_status_when_a_rule_throws_an_exception_and_none_failed_before() {
        Guarantor guarantorWithoutFirstName = Guarantor.builder().lastName("Martin").build();
        DocumentIAFileAnalysis passport = DocumentIAFileAnalysis.builder()
                .analysisStatus(DocumentIAFileAnalysisStatus.SUCCESS)
                .result(ResultModel.builder().classification(ClassificationModel.builder().documentType("passeport").build()).build())
                .build();
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.FRENCH_PASSPORT)
                .guarantor(guarantorWithoutFirstName)
                .files(List.of(File.builder().documentIAFileAnalysis(passport).build()))
                .build();
        when(mapOfValidators.get(DocumentSubCategory.FRENCH_PASSPORT)).thenReturn(new PassportRulesValidationService());

        documentAnalysisService.analyseDocument(document);

        DocumentAnalysisReport report = document.getDocumentAnalysisReport();
        // The file is recognised as a passport, then the name rule throws an exception because the guarantor has no first name
        Assertions.assertEquals(
                List.of(DocumentRule.R_DOCUMENT_IA_ANALYSED, DocumentRule.R_DOCUMENT_IA_CLASSIFICATION),
                report.getPassedRules().stream().map(DocumentAnalysisRule::getRule).toList());
        Assertions.assertEquals(DocumentAnalysisStatus.UNDEFINED, report.getAnalysisStatus());
        verify(documentAnalysisReportRepository).save(report);
    }

    @Test
    void should_have_denied_status_when_a_rule_failed_before_another_one_throws_an_exception() {
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.MY_NAME)
                .build();
        AbstractRulesValidationService validator = mock(AbstractRulesValidationService.class);

        when(mapOfValidators.get(DocumentSubCategory.MY_NAME)).thenReturn(validator);
        when(validator.process(eq(document), any(DocumentAnalysisReport.class)))
                .thenAnswer(invocation -> {
                    DocumentAnalysisReport report = invocation.getArgument(1);
                    report.setFailedRules(List.of(DocumentAnalysisRule.builder().rule(DocumentRule.R_TAX_PARSE).build()));
                    report.setAnalysisStatus(DocumentAnalysisStatus.UNDEFINED);
                    return report;
                });

        documentAnalysisService.analyseDocument(document);

        Assertions.assertEquals(DocumentAnalysisStatus.DENIED, document.getDocumentAnalysisReport().getAnalysisStatus());
    }

    @Test
    void should_analyse_residency_document() {
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.TENANT)
                .build();
        AbstractRulesValidationService validator = mock(AbstractRulesValidationService.class);

        when(mapOfValidators.get(DocumentSubCategory.TENANT)).thenReturn(validator);
        when(validator.process(eq(document), any(DocumentAnalysisReport.class)))
                .thenAnswer(invocation -> {
                    DocumentAnalysisReport report = invocation.getArgument(1);
                    report.setPassedRules(List.of(DocumentAnalysisRule.builder().rule(DocumentRule.R_DOCUMENT_IA_CLASSIFICATION).build()));
                    return report;
                });

        documentAnalysisService.analyseDocument(document);

        ArgumentCaptor<DocumentAnalysisReport> reportCaptor = ArgumentCaptor.forClass(DocumentAnalysisReport.class);
        verify(documentAnalysisReportRepository).save(reportCaptor.capture());
        DocumentAnalysisReport report = reportCaptor.getValue();

        Assertions.assertEquals(DocumentAnalysisStatus.CHECKED, report.getAnalysisStatus());
        verify(mapOfValidators).get(DocumentSubCategory.TENANT);
        verify(validator).process(eq(document), any(DocumentAnalysisReport.class));
        verify(documentRepository).save(document);
    }

    @Test
    void should_reset_previous_report() {
        DocumentAnalysisReport existingReport = DocumentAnalysisReport.builder()
                .failedRules(List.of(DocumentAnalysisRule.builder().rule(DocumentRule.R_TAX_PARSE).build()))
                .analysisStatus(DocumentAnalysisStatus.DENIED)
                .build();
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.MY_NAME)
                .documentAnalysisReport(existingReport)
                .build();
        AbstractRulesValidationService validator = mock(AbstractRulesValidationService.class);

        when(mapOfValidators.get(DocumentSubCategory.MY_NAME)).thenReturn(validator);
        when(validator.process(eq(document), any(DocumentAnalysisReport.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

        documentAnalysisService.analyseDocument(document);

        ArgumentCaptor<DocumentAnalysisReport> reportCaptor = ArgumentCaptor.forClass(DocumentAnalysisReport.class);
        verify(documentAnalysisReportRepository).save(reportCaptor.capture());
        DocumentAnalysisReport report = reportCaptor.getValue();

        Assertions.assertEquals(existingReport, report);
        Assertions.assertTrue(report.getFailedRules().isEmpty());
        Assertions.assertEquals(DocumentAnalysisStatus.UNDEFINED, report.getAnalysisStatus());
    }

    @Test
    void should_detach_report_and_keep_its_row() {
        DocumentAnalysisReport report = DocumentAnalysisReport.builder().dataDocumentId(1L).build();
        Document document = Document.builder().id(1L).documentAnalysisReport(report).build();
        report.setDocument(document);

        documentAnalysisService.detachReport(document);

        Assertions.assertNull(document.getDocumentAnalysisReport());
        Assertions.assertNull(report.getDocument());
        Assertions.assertEquals(1L, report.getDataDocumentId());
        verify(documentAnalysisReportRepository).saveAndFlush(report);
    }

    @Test
    void should_do_nothing_when_there_is_no_report_to_detach() {
        documentAnalysisService.detachReport(new Document());

        verify(documentAnalysisReportRepository, never()).saveAndFlush(any());
    }
}
