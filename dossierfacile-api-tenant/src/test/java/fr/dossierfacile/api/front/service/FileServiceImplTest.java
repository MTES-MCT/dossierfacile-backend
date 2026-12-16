package fr.dossierfacile.api.front.service;

import fr.dossierfacile.api.front.exception.FileNotFoundException;
import fr.dossierfacile.api.front.repository.DocumentRepository;
import fr.dossierfacile.api.front.repository.FileRepository;
import fr.dossierfacile.api.front.service.interfaces.ApartmentSharingService;
import fr.dossierfacile.api.front.service.interfaces.TenantStatusService;
import fr.dossierfacile.common.entity.ApartmentSharing;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.entity.Guarantor;
import fr.dossierfacile.common.entity.StorageFile;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.ApplicationType;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentStatus;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.repository.DocumentAnalysisReportRepository;
import fr.dossierfacile.common.repository.DocumentIAFileAnalysisRepository;
import fr.dossierfacile.common.service.interfaces.DocumentHelperService;
import fr.dossierfacile.common.service.interfaces.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileServiceImplTest {

    private FileServiceImpl fileService;
    private DocumentServiceImpl documentService;

    @Mock
    private FileRepository fileRepository;

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private fr.dossierfacile.common.service.interfaces.LogService logService;
    @Mock
    private fr.dossierfacile.common.repository.TenantCommonRepository tenantRepository;

    @Mock
    private fr.dossierfacile.api.front.amqp.Producer producer;

    @Mock
    private fr.dossierfacile.document.analysis.service.DocumentIAService documentIAService;

    @Mock
    private fr.dossierfacile.common.repository.DasStudentStatusRepository dasStudentStatusRepository;

    @Mock
    private DocumentAnalysisReportRepository documentAnalysisReportRepository;
    @Mock
    private DocumentIAFileAnalysisRepository documentIAFileAnalysisRepository;
    @Mock
    private FileStorageService fileStorageService;
    @Mock
    private TenantStatusService tenantStatusService;
    @Mock
    private ApartmentSharingService apartmentSharingService;
    @Mock
    private DocumentHelperService documentHelperService;
    @Mock
    private fr.dossierfacile.api.front.mapper.TenantMapper tenantMapper;

    @BeforeEach
    void setUp() {
        documentService = new DocumentServiceImpl(
                documentRepository,
                documentAnalysisReportRepository,
                documentIAFileAnalysisRepository,
                fileStorageService,
                tenantStatusService,
                apartmentSharingService,
                documentHelperService,
                logService,
                tenantRepository,
                producer,
                documentIAService,
                tenantMapper
        );
        fileService = new FileServiceImpl(fileRepository, documentService, logService, tenantRepository, producer, documentIAService,
                dasStudentStatusRepository);
    }

    @Nested
    class Delete {

        @Nested
        class WhenGroupTenantTriesToDeleteCoTenantFile {
            @Test
            void shouldThrowFileNotFoundException() {
                ApartmentSharing sharing = new ApartmentSharing();
                sharing.setId(1L);
                sharing.setApplicationType(ApplicationType.GROUP);

                Tenant tenant1 = Tenant.builder().id(1L).apartmentSharing(sharing).build();
                Tenant tenant2 = Tenant.builder().id(2L).apartmentSharing(sharing).build();
                sharing.setTenants(List.of(tenant1, tenant2));

                Document document = Document.builder()
                        .id(1L)
                        .tenant(tenant2)
                        .build();
                document.getFiles().clear();

                File file = File.builder()
                        .id(1L)
                        .document(document)
                        .storageFile(StorageFile.builder().build())
                        .build();
                document.getFiles().add(file);

                when(fileRepository.findByIdForTenant(1L, 1L)).thenReturn(Optional.empty());

                assertThatThrownBy(() -> fileService.delete(1L, tenant1))
                        .isInstanceOf(FileNotFoundException.class);
            }
        }

        @Nested
        class WhenGroupTenantDeletesOwnFile {
            @Test
            void shouldSucceedAndRefreshActorLastUpdateDate() {
                ApartmentSharing sharing = new ApartmentSharing();
                sharing.setId(1L);
                sharing.setApplicationType(ApplicationType.GROUP);

                Tenant tenant1 = Tenant.builder().id(1L).apartmentSharing(sharing).build();
                Tenant tenant2 = Tenant.builder().id(2L).apartmentSharing(sharing).build();
                sharing.setTenants(List.of(tenant1, tenant2));

                Document document = Document.builder()
                        .id(1L)
                        .tenant(tenant1)
                        .documentCategory(DocumentCategory.RESIDENCY)
                        .build();
                document.getFiles().clear();

                File file = File.builder()
                        .id(1L)
                        .document(document)
                        .storageFile(StorageFile.builder().build())
                        .build();
                document.getFiles().add(file);

                when(fileRepository.findByIdForTenant(1L, 1L)).thenReturn(Optional.of(file));
                when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

                assertThatCode(() -> fileService.delete(1L, tenant1)).doesNotThrowAnyException();
                verify(fileRepository).delete(file);
                ArgumentCaptor<Tenant> tenantCaptor = ArgumentCaptor.forClass(Tenant.class);
                verify(tenantRepository).save(tenantCaptor.capture());
                assertThat(tenantCaptor.getValue().getId()).isEqualTo(tenant1.getId());
                org.assertj.core.api.Assertions.assertThat(tenantCaptor.getValue().getLastUpdateDate()).isNotNull();
            }
        }

        @Nested
        class WhenLastFileIsDeleted {

            private Tenant tenant;
            private Document document;
            private File file;

            @BeforeEach
            void setUp() {
                ApartmentSharing sharing = new ApartmentSharing();
                sharing.setId(1L);
                sharing.setApplicationType(ApplicationType.ALONE);
                tenant = Tenant.builder().id(1L).apartmentSharing(sharing).documents(new ArrayList<>()).build();
                sharing.setTenants(List.of(tenant));
                document = Document.builder().id(7L).tenant(tenant).documentCategory(DocumentCategory.PROFESSIONAL)
                        .documentSubCategory(DocumentSubCategory.STUDENT).build();
                document.getFiles().clear();
                tenant.getDocuments().add(document);
                file = File.builder().id(1L).document(document).storageFile(StorageFile.builder().build()).build();
                document.getFiles().add(file);
                when(fileRepository.findByIdForTenant(1L, 1L)).thenReturn(Optional.of(file));
            }

            @Test
            void shouldDeleteTheDocumentWithoutStatement() {
                when(dasStudentStatusRepository.existsByDocumentId(7L)).thenReturn(false);

                Document result = fileService.delete(1L, tenant);

                assertThat(result).isNull();
                verify(documentRepository).delete(document);
                verify(producer, never()).sendDocumentForPdfGeneration(any());
            }

            // The MESR statement alone still makes a document, which stays, and its PDF is rebuilt
            @Test
            void shouldKeepTheDocumentCarryingTheDasStudentStatus() {
                when(dasStudentStatusRepository.existsByDocumentId(7L)).thenReturn(true);

                Document result = fileService.delete(1L, tenant);

                assertThat(result).isSameAs(document);
                verify(documentRepository, never()).delete(any(Document.class));
                verify(logService, never()).saveDocumentDeletedLog(any(), any());
                verify(producer).sendDocumentForPdfGeneration(document);
                assertThat(document.getDocumentStatus()).isEqualTo(DocumentStatus.TO_PROCESS);
            }
        }

        @Nested
        class WhenCoupleTenantDeletesCoTenantFile {
            @Test
            void shouldSucceed() {
                ApartmentSharing sharing = new ApartmentSharing();
                sharing.setId(1L);
                sharing.setApplicationType(ApplicationType.COUPLE);

                Tenant tenant1 = Tenant.builder().id(1L).apartmentSharing(sharing).build();
                Tenant tenant2 = Tenant.builder().id(2L).apartmentSharing(sharing).build();
                sharing.setTenants(List.of(tenant1, tenant2));

                Document document = Document.builder()
                        .id(1L)
                        .tenant(tenant2)
                        .documentCategory(DocumentCategory.RESIDENCY)
                        .build();
                document.getFiles().clear();

                File file = File.builder()
                        .id(1L)
                        .document(document)
                        .storageFile(StorageFile.builder().build())
                        .build();
                document.getFiles().add(file);

                when(fileRepository.findByIdForAppartmentSharing(1L, 1L)).thenReturn(Optional.of(file));

                assertThatCode(() -> fileService.delete(1L, tenant1)).doesNotThrowAnyException();
                verify(fileRepository).delete(file);
            }
        }

        @Nested
        class WhenTenantDeletesGuarantorDocumentFile {
            @Test
            void shouldSucceedAndLogWithResolvedTenant() {
                ApartmentSharing sharing = new ApartmentSharing();
                sharing.setId(1L);
                sharing.setApplicationType(ApplicationType.ALONE);

                Tenant tenant = Tenant.builder().id(1L).apartmentSharing(sharing).build();
                Guarantor guarantor = Guarantor.builder().id(10L).tenant(tenant).build();

                Document document = Document.builder()
                        .id(1L)
                        .tenant(null)
                        .guarantor(guarantor)
                        .documentCategory(DocumentCategory.RESIDENCY)
                        .build();
                document.getFiles().clear();
                guarantor.getDocuments().add(document);

                File file = File.builder()
                        .id(1L)
                        .document(document)
                        .storageFile(StorageFile.builder().build())
                        .build();
                document.getFiles().add(file);

                when(fileRepository.findByIdForTenant(1L, 1L)).thenReturn(Optional.of(file));

                assertThatCode(() -> fileService.delete(1L, tenant)).doesNotThrowAnyException();

                verify(fileRepository).delete(file);
                verify(logService).saveFileDeletedLog(file, tenant);
            }
        }

        @Nested
        class WhenCoupleTenantDeletesGuarantorDocumentFile {
            @Test
            void shouldSucceedAndLogWithResolvedTenant() {
                ApartmentSharing sharing = new ApartmentSharing();
                sharing.setId(1L);
                sharing.setApplicationType(ApplicationType.COUPLE);

                Tenant tenant1 = Tenant.builder().id(1L).apartmentSharing(sharing).build();
                Tenant tenant2 = Tenant.builder().id(2L).apartmentSharing(sharing).build();
                sharing.setTenants(List.of(tenant1, tenant2));

                Guarantor guarantor = Guarantor.builder().id(10L).tenant(tenant1).build();

                Document document = Document.builder()
                        .id(1L)
                        .tenant(null)
                        .guarantor(guarantor)
                        .documentCategory(DocumentCategory.RESIDENCY)
                        .build();
                document.getFiles().clear();
                guarantor.getDocuments().add(document);

                File file = File.builder()
                        .id(1L)
                        .document(document)
                        .storageFile(StorageFile.builder().build())
                        .build();
                document.getFiles().add(file);

                when(fileRepository.findByIdForAppartmentSharing(1L, 1L)).thenReturn(Optional.of(file));

                assertThatCode(() -> fileService.delete(1L, tenant2)).doesNotThrowAnyException();

                verify(fileRepository).delete(file);
                verify(logService).saveFileDeletedLog(file, tenant1);
            }
        }
    }
}
