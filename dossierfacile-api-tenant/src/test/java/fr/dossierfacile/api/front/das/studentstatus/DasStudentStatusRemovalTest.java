package fr.dossierfacile.api.front.das.studentstatus;

import fr.dossierfacile.api.front.amqp.Producer;
import fr.dossierfacile.api.front.service.interfaces.DocumentService;
import fr.dossierfacile.common.entity.DasStudentStatus;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentStatus;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.service.interfaces.LogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DasStudentStatusRemovalTest {

    @Mock
    private DasStudentStatusRepository dasStudentStatusRepository;
    @Mock
    private DocumentService documentService;
    @Mock
    private LogService logService;
    @Mock
    private Producer producer;

    @InjectMocks
    private DasStudentStatusRemoval removal;

    private Tenant tenant;
    private Document document;
    private DasStudentStatus statement;

    @BeforeEach
    void setUp() {
        tenant = Tenant.builder().id(42L).documents(new ArrayList<>()).build();
        document = Document.builder().id(7L).tenant(tenant).documentCategory(DocumentCategory.PROFESSIONAL)
                .documentSubCategory(DocumentSubCategory.STUDENT).files(new ArrayList<>()).build();
        statement = DasStudentStatus.builder().id(3L).document(document).build();
    }

    @Test
    void removeDeletesTheDocumentWhenNoFileIsLeft() {
        removal.remove(tenant, statement);

        verify(dasStudentStatusRepository).delete(statement);
        verify(documentService).markDocumentAsEdited(document);
        verify(logService).saveDocumentDeletedLog(document, tenant);
        verify(documentService).delete(document);
        verify(producer, never()).sendDocumentForPdfGeneration(any());
        assertThat(tenant.getLastUpdateDate()).isNotNull();
    }

    @Test
    void removeKeepsTheDocumentAndRebuildsItsPdfWhenFilesRemain() {
        document.getFiles().add(File.builder().id(1L).document(document).build());

        removal.remove(tenant, statement);

        verify(dasStudentStatusRepository).delete(statement);
        verify(documentService, never()).delete(any(Document.class));
        verify(documentService).changeDocumentStatus(document, DocumentStatus.TO_PROCESS);
        verify(producer).sendDocumentForPdfGeneration(document);
        assertThat(tenant.getReadyForAutoValidation()).isFalse();
    }

    @Test
    void removeIfPresentRemovesTheStatementOfTheStudentDocument() {
        Document identity = Document.builder().id(5L).documentCategory(DocumentCategory.IDENTIFICATION).build();
        tenant.getDocuments().addAll(List.of(identity, document));
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.of(statement));

        removal.removeIfPresent(tenant);

        verify(dasStudentStatusRepository).delete(statement);
        verify(documentService).delete(document);
    }

    @Test
    void removeIfPresentDoesNothingWithoutStatement() {
        tenant.getDocuments().add(document);
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.empty());

        removal.removeIfPresent(tenant);

        verify(dasStudentStatusRepository, never()).delete(any());
        verifyNoInteractions(documentService, logService, producer);
    }

    @Test
    void removeIfPresentSkipsTheQueryWithoutStudentDocument() {
        document.setDocumentSubCategory(DocumentSubCategory.CDI);
        tenant.getDocuments().add(document);

        removal.removeIfPresent(tenant);

        verifyNoInteractions(dasStudentStatusRepository, documentService, logService, producer);
    }
}
