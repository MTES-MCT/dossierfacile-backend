package fr.dossierfacile.api.pdfgenerator.service;

import fr.dossierfacile.api.pdfgenerator.model.FileInputStream;
import fr.dossierfacile.api.pdfgenerator.repository.DocumentRepository;
import fr.dossierfacile.api.pdfgenerator.repository.FileRepository;
import fr.dossierfacile.api.pdfgenerator.service.templates.ApartmentSharingPdfDocumentTemplate;
import fr.dossierfacile.api.pdfgenerator.service.templates.BOIdentificationPdfDocumentTemplate;
import fr.dossierfacile.api.pdfgenerator.service.templates.BOPdfDocumentTemplate;
import fr.dossierfacile.api.pdfgenerator.service.templates.EmptyBOPdfDocumentTemplate;
import fr.dossierfacile.api.pdfgenerator.service.templates.dasstudentstatement.DasStudentStatementRenderer;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.entity.StorageFile;
import fr.dossierfacile.common.entity.DasStudentStatus;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.repository.StorageFileRepository;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.repository.WatermarkDocumentRepository;
import fr.dossierfacile.common.service.interfaces.EncryptionKeyService;
import fr.dossierfacile.common.service.interfaces.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The MESR statement of a PROFESSIONAL / STUDENT document opens its PDF. */
@ExtendWith(MockitoExtension.class)
class PdfGeneratorServiceImplDasStudentStatementTest {

    @Mock
    private FileRepository fileRepository;
    @Mock
    private FileStorageService fileStorageService;
    @Mock
    private WatermarkDocumentRepository watermarkDocumentRepository;
    @Mock
    private StorageFileRepository storageFileRepository;
    @Mock
    private EmptyBOPdfDocumentTemplate emptyBOPdfDocumentTemplate;
    @Mock
    private BOPdfDocumentTemplate boPdfDocumentTemplate;
    @Mock
    private BOIdentificationPdfDocumentTemplate identificationPdfDocumentTemplate;
    @Mock
    private ApartmentSharingPdfDocumentTemplate apartmentSharingPdfDocumentTemplate;
    @Mock
    private ApartmentSharingPdfDossierFileGenerationServiceImpl pdfFileGenerationService;
    @Mock
    private EncryptionKeyService encryptionKeyService;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private DasStudentStatusRepository dasStudentStatusRepository;
    @Mock
    private DasStudentStatementRenderer dasStudentStatementRenderer;

    private PdfGeneratorServiceImpl service;
    private final Tenant tenant = Tenant.builder().id(10L).build();
    private final Document document = Document.builder().id(1L).tenant(tenant)
            .documentCategory(DocumentCategory.PROFESSIONAL).documentSubCategory(DocumentSubCategory.STUDENT).build();
    private final DasStudentStatus dasStudentStatus = DasStudentStatus.builder().id(3L).document(document).build();

    @BeforeEach
    void setUp() throws Exception {
        service = new PdfGeneratorServiceImpl(fileRepository, fileStorageService, watermarkDocumentRepository, storageFileRepository,
                emptyBOPdfDocumentTemplate, boPdfDocumentTemplate, identificationPdfDocumentTemplate, apartmentSharingPdfDocumentTemplate,
                pdfFileGenerationService, encryptionKeyService, documentRepository, dasStudentStatusRepository, dasStudentStatementRenderer);
        lenient().when(fileStorageService.upload(any(), any())).thenAnswer(i -> i.getArguments()[1]);
        when(documentRepository.findById(1L)).thenReturn(Optional.of(document));
    }

    // Kept as rendered, so text and PDF/UA tags survive, like the sworn statements
    @Test
    void statementAloneIsTheDocument() throws Exception {
        when(fileRepository.findAllByDocumentId(1L)).thenReturn(List.of());
        when(dasStudentStatusRepository.findByDocumentId(1L)).thenReturn(Optional.of(dasStudentStatus));
        when(dasStudentStatementRenderer.render(dasStudentStatus, tenant)).thenReturn(new ByteArrayInputStream(new byte[0]));

        service.generateBOPdfDocument(1L);

        verify(dasStudentStatementRenderer).render(dasStudentStatus, tenant);
        verify(boPdfDocumentTemplate, never()).render(anyList());
        verify(emptyBOPdfDocumentTemplate, never()).render(any());
    }

    @Test
    void putsTheStatementBeforeTheUploadedFiles() throws Exception {
        InputStream uploaded = new ByteArrayInputStream(new byte[0]);
        InputStream statement = new ByteArrayInputStream(new byte[0]);
        when(fileRepository.findAllByDocumentId(1L)).thenReturn(List.of(pdfFile()));
        when(fileStorageService.download(any())).thenReturn(uploaded);
        when(dasStudentStatusRepository.findByDocumentId(1L)).thenReturn(Optional.of(dasStudentStatus));
        when(dasStudentStatementRenderer.render(dasStudentStatus, tenant)).thenReturn(statement);
        when(boPdfDocumentTemplate.render(anyList())).thenReturn(new ByteArrayInputStream(new byte[0]));

        service.generateBOPdfDocument(1L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<FileInputStream>> captor = ArgumentCaptor.forClass(List.class);
        verify(boPdfDocumentTemplate).render(captor.capture());
        assertThat(captor.getValue()).extracting(FileInputStream::getInputStream).containsExactly(statement, uploaded);
        assertThat(captor.getValue().get(0).getMediaType()).isEqualTo(MediaType.APPLICATION_PDF);
    }

    @Test
    void studentDocumentWithoutStatementNorFileFailsAsBefore() throws Exception {
        when(fileRepository.findAllByDocumentId(1L)).thenReturn(List.of());
        when(dasStudentStatusRepository.findByDocumentId(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.generateBOPdfDocument(1L))
                .isInstanceOf(RuntimeException.class)
                .hasCauseInstanceOf(FileNotFoundException.class);
        verify(dasStudentStatementRenderer, never()).render(any(), any());
    }

    @Test
    void otherSubCategoriesNeverLookForAStatement() throws Exception {
        document.setDocumentSubCategory(DocumentSubCategory.CDI);
        when(fileRepository.findAllByDocumentId(1L)).thenReturn(List.of(pdfFile()));
        when(fileStorageService.download(any())).thenReturn(new ByteArrayInputStream(new byte[0]));
        when(boPdfDocumentTemplate.render(anyList())).thenReturn(new ByteArrayInputStream(new byte[0]));

        service.generateBOPdfDocument(1L);

        verify(dasStudentStatusRepository, never()).findByDocumentId(any());
    }

    private static File pdfFile() {
        StorageFile storageFile = StorageFile.builder().id(5L).contentType(MediaType.APPLICATION_PDF_VALUE).build();
        return File.builder().id(3L).storageFile(storageFile).build();
    }
}
