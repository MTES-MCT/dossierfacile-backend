package fr.dossierfacile.api.front.mapper;

import fr.dossierfacile.api.front.das.studentstatus.DasStudentStatusEligibility;
import fr.dossierfacile.api.front.model.BaseApartmentSharingModel;
import fr.dossierfacile.api.front.model.dfc.tenant.ConnectedTenantModel;
import fr.dossierfacile.api.front.model.tenant.*;
import fr.dossierfacile.api.front.security.interfaces.ClientAuthenticationFacade;
import fr.dossierfacile.common.entity.*;
import fr.dossierfacile.common.enums.ApartmentSharingLinkType;
import fr.dossierfacile.common.enums.ApplicationType;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.mapper.MapDocumentCategories;
import fr.dossierfacile.common.mapper.MasksCompletedStatusForPartner;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.service.interfaces.LotteryTicketService;
import org.mapstruct.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

@Component
@Mapper(componentModel = "spring")
public abstract class TenantMapper extends MasksCompletedStatusForPartner {
    private static final String DOCUMENT_DIRECT_PATH = "api/document/resource";
    protected static final String DOCUMENT_LINK_PATH = "api/application/links";
    private static final String PREVIEW_PATH = "api/file/preview";
    private static final String DOSSIER_PDF_PATH = "api/application/fullPdf";
    private static final String DOSSIER_PATH = "file";

    @Value("${application.base.url}")
    protected String applicationBaseUrl;

    @Value("${api.failed.rules.min.level:WARN}")
    protected DocumentRuleLevel minBrokenRulesLevel;

    @Value("${tenant.base.url}")
    protected String tenantBaseUrl;

    @Autowired
    protected LotteryTicketService lotteryTicketService;

    // Optional so that the many tests instantiating TenantMapperImpl do not need to provide it
    @Autowired(required = false)
    protected DasStudentStatusEligibility dasStudentStatusEligibility;

    @Autowired(required = false)
    protected DasStudentStatusRepository dasStudentStatusRepository;

    @Autowired(required = false)
    protected ClientAuthenticationFacade clientAuthenticationFacade;

    @Mapping(target = "honorDeclaration", expression = "java(mapHonorDeclaration(tenant))")
    @Mapping(source = "tenant", target = "franceConnectIdentity", qualifiedByName = "franceConnectIdentity")
    public abstract TenantModel toTenantModel(Tenant tenant, @Context UserApi userApi);

    // Opt-in state (eligibility, choice, lottery): never shown to partners
    @AfterMapping
    protected void enrichWithOptInState(Tenant tenant, @MappingTarget TenantModel tenantModel, @Context UserApi userApi) {
        if (userApi != null) {
            tenantModel.setValidationRequested(null);
            return;
        }
        tenantModel.setOptInEligible(operatorReviewPolicy.canRequestOperatorReview(tenant));
        lotteryTicketService.getPublicStatus(tenant.getId()).ifPresent(view -> {
            tenantModel.setLotteryStatus(view.status());
            tenantModel.setNextEligibleDate(view.nextEligibleDate());
        });
    }

    // "Statut étudiant à la source": the frontend shows the FranceConnect button only when the API would accept the call
    @AfterMapping
    protected void enrichWithDasStudentStatusEligibility(Tenant tenant, @MappingTarget TenantModel tenantModel, @Context UserApi userApi) {
        tenantModel.setDasStudentStatusEligible(isTenantOwnRequest(userApi)
                && dasStudentStatusEligibility != null && dasStudentStatusEligibility.isEligible(tenant));
    }

    // The MESR statement summary, on PROFESSIONAL / STUDENT documents and for the tenant's own requests only, never for
    // a partner (one query per such document)
    @AfterMapping
    protected void enrichWithDasStudentStatus(Document document, @MappingTarget DocumentModel documentModel, @Context UserApi userApi) {
        if (!isTenantOwnRequest(userApi) || dasStudentStatusRepository == null || document.getId() == null
                || document.getDocumentCategory() != DocumentCategory.PROFESSIONAL
                || document.getDocumentSubCategory() != DocumentSubCategory.STUDENT) {
            return;
        }
        dasStudentStatusRepository.findSummaryByDocumentId(document.getId()).ifPresent(
                summary -> documentModel.setDasStudentStatus(new DasStudentStatusSummaryModel(summary.getRetrievedAt(), summary.getAdmissionCount())));
    }

    /**
     * True when the tenant calls with their own account. Several callers, such as the register steps, pass a null
     * partner, so the token decides too. Without the facade, which only happens in tests building the mapper by hand,
     * the answer is false.
     */
    protected boolean isTenantOwnRequest(UserApi userApi) {
        return userApi == null && clientAuthenticationFacade != null && !clientAuthenticationFacade.isClient();
    }

    protected boolean mapHonorDeclaration(Tenant tenant) {
        if (tenant.getApartmentSharing().getApplicationType() == ApplicationType.COUPLE) {
            return tenant.getApartmentSharing().getTenants().stream().allMatch(t -> Boolean.TRUE.equals(t.getHonorDeclaration()));
        }
        return Boolean.TRUE.equals(tenant.getHonorDeclaration());
    }

    @Named("franceConnectIdentity")
    FranceConnectIdentity franceConnectIdentity(Tenant item) {
        if (item.getFranceConnect()) {
            return FranceConnectIdentity.builder()
                    .firstName(item.getUserFirstName())
                    .lastName(item.getUserLastName())
                    .preferredName(item.getUserPreferredName())
                    .build();
        }
        return null;
    }

    @Mapping(target = "name", expression = "java(buildDocumentUrl(document, userApi))")
    @Mapping(target = "token", expression = "java(buildDocumentToken(document, userApi))")
    @Mapping(target = "files", expression = "java((userApi == null)? mapFiles(document.getFiles()) : null)")
    @MapDocumentCategories
    public abstract DocumentModel toDocumentModel(Document document, @Context UserApi userApi);

    // The document token (its UUID) is exposed only when the document URL is present
    protected String buildDocumentToken(Document document, UserApi userApi) {
        return buildDocumentUrl(document, userApi) != null ? document.getName() : null;
    }

    protected String buildDocumentUrl(Document document, UserApi userApi) {
        if (document.getWatermarkFile() == null) {
            return null;
        }

        // For non-partner consumers, always expose the direct document URL
        if (userApi == null) {
            return UriComponentsBuilder
                    .fromUriString(applicationBaseUrl)
                    .path(DOCUMENT_DIRECT_PATH)
                    .path("/{name}")
                    .buildAndExpand(document.getName())
                    .toUriString();
        }

        // For partners, only expose URLs when a dedicated partner link exists
        String token = resolvePartnerToken(document, userApi);
        if (token != null) {
            return UriComponentsBuilder
                    .fromUriString(applicationBaseUrl)
                    .path(DOCUMENT_LINK_PATH)
                    .path("/{token}/documents/{name}")
                    .buildAndExpand(token, document.getName())
                    .toUriString();
        }

        // No partner link -> hide document URL
        return null;
    }

    public abstract List<FileModel> mapFiles(List<File> files);

    public abstract DocumentAnalysisReportModel toDocumentAnalysisReportModel(DocumentAnalysisReport report);

    @Mapping(target = "connectedTenantId", source = "id")
    public abstract ConnectedTenantModel toTenantModelDfc(Tenant tenant, @Context UserApi userApi);

    @Mapping(target = "preview", expression = "java(buildPreviewUrl(documentFile))")
    @Mapping(target = "size", source = "documentFile.storageFile.size")
    @Mapping(target = "contentType", source = "documentFile.storageFile.contentType")
    @Mapping(target = "originalName", source = "documentFile.storageFile.name")
    @Mapping(target = "md5", source = "documentFile.storageFile.md5")
    public abstract FileModel toFileModel(File documentFile);

    protected String buildPreviewUrl(File documentFile) {
        if (documentFile.getPreview() == null) {
            return null;
        }
        return UriComponentsBuilder
                .fromUriString(applicationBaseUrl)
                .pathSegment(PREVIEW_PATH, documentFile.getId().toString())
                .build()
                .toUriString();
    }

    @AfterMapping
    void modificationsAfterMapping(@MappingTarget TenantModel.TenantModelBuilder tenantModelBuilder, @Context UserApi userApi, Tenant tenant) {
        TenantModel tenantModel = tenantModelBuilder.build();
        ApartmentSharingModel apartmentSharingModel = tenantModel.getApartmentSharing();
        // For partners, resolve PARTNER links to expose partner-specific tokens and dossier URLs
        if (userApi != null) {
            updateTokens(tenant, apartmentSharingModel,
                    l -> l.getLinkType() == ApartmentSharingLinkType.PARTNER
                            && Objects.equals(l.getPartnerId(), userApi.getId()));
            // For regular tenants, resolve generic LINK links (public/full application links)
        } else {
            updateTokens(tenant, apartmentSharingModel, l -> l.getLinkType() == ApartmentSharingLinkType.LINK);
        }

        // Only users with the "dossier" scope (tenant account) get direct file download URLs
        var isDossierUser = SecurityContextHolder.getContext().getAuthentication().getAuthorities().contains(new SimpleGrantedAuthority("SCOPE_dossier"));
        var filePath = isDossierUser ? "/api/file/resource/" : null;

        // We hide the analysis report broken rules of info level
        hideDocumentAnalysisReportInfoLevel(tenantModel.getDocuments());

        // For the main tenant, enrich documents with denied reasons and, if allowed, file download paths
        setDocumentDeniedReasonsAndDocumentAndFilesRoutes(tenantModel.getDocuments(), filePath, false);

        // Remove documents and guarantors from the current tenant entry in the co-tenant list to avoid duplication
        tenantModel.getApartmentSharing().getTenants().stream().filter(t -> Objects.equals(t.getId(), tenantModel.getId())).forEach(
                t -> {
                    t.setDocuments(null);
                    t.setGuarantors(null);
                }
        );
        // For each co-tenant:
        // - In a COUPLE, expose documents with full access (file download paths when allowed)
        // - In other application types, only expose previews (no direct file paths)
        Optional.ofNullable(tenantModel.getApartmentSharing().getTenants())
                .ifPresent(coTenantModels -> coTenantModels.forEach(coTenantModel -> {
                    // If the tenant is a couple, we want to show the documents of the other tenant
                    // Otherwise we only load the preview.
                    setDocumentDeniedReasonsAndDocumentAndFilesRoutes(
                            coTenantModel.getDocuments(),
                            filePath,
                            tenantModel.getApartmentSharing().getApplicationType() != ApplicationType.COUPLE
                    );
                    // We hide the analysis report broken rules of info level
                    hideDocumentAnalysisReportInfoLevel(coTenantModel.getDocuments());
                    // Apply the same routing rules (preview vs file path) to each co-tenant guarantor
                    Optional.ofNullable(coTenantModel.getGuarantors())
                            .ifPresent(guarantorModels -> guarantorModels.forEach(
                                    guarantorModel -> setDocumentDeniedReasonsAndDocumentAndFilesRoutes(guarantorModel.getDocuments(), filePath, true)));
                }));

        // Finally, apply routing rules to the current tenant's own guarantor documents
        Optional.ofNullable(tenantModel.getGuarantors())
                .ifPresent(guarantorModels -> guarantorModels
                        .forEach(guarantorModel -> setDocumentDeniedReasonsAndDocumentAndFilesRoutes(guarantorModel.getDocuments(), filePath, false)));

    }

    private void updateTokens(Tenant tenant, BaseApartmentSharingModel apartmentSharingModel, Predicate<ApartmentSharingLink> isRightLink) {
        String token = null;
        String tokenPublic = null;

        // Only expose sharing tokens once the apartment dossier is submitted (TO_PROCESS, COMPLETED or VALIDATED)
        if (apartmentSharingModel.getStatus() != null && apartmentSharingModel.getStatus().isCompletedOrBetter()) {
            List<ApartmentSharingLink> links = tenant.getApartmentSharing().getApartmentSharingLinks();
            if (links != null) {
                // fullLink: PARTNER or LINK entry with fullData = true (full application)
                Optional<ApartmentSharingLink> fullLink = links.stream()
                        .filter(l -> isRightLink.test(l) && l.isFullData())
                        .findFirst();
                // link: PARTNER or LINK entry with fullData = false (restricted/public view)
                Optional<ApartmentSharingLink> restrictedLink = links.stream()
                        .filter(l -> isRightLink.test(l) && !l.isFullData())
                        .findFirst();
                // When a full link exists, also populate the dossierPdfUrl and dossierUrl helpers
                if (fullLink.isPresent()) {
                    token = fullLink.get().getToken().toString();
                    apartmentSharingModel.setDossierPdfUrl(applicationBaseUrl + "/" + DOSSIER_PDF_PATH + "/" + token);
                    apartmentSharingModel.setDossierUrl(tenantBaseUrl + "/" + DOSSIER_PATH + "/" + token);
                }
                // Public / light link token, used for non-full views
                if (restrictedLink.isPresent()) {
                    tokenPublic = restrictedLink.get().getToken().toString();
                }
            }
        }
        apartmentSharingModel.setToken(token);
        apartmentSharingModel.setTokenPublic(tokenPublic);
    }

    private void setDocumentDeniedReasonsAndDocumentAndFilesRoutes(List<DocumentModel> list, String filePath, boolean previewOnly) {
        Optional.ofNullable(list)
                .ifPresent(documentModels -> documentModels.forEach(documentModel -> {
                    DocumentDeniedReasonsModel documentDeniedReasonsModel = documentModel.getDocumentDeniedReasons();
                    if (documentDeniedReasonsModel != null) {
                        List<SelectedOption> selectedOptionList = new ArrayList<>();
                        if (documentDeniedReasonsModel.isMessageData()) {
                            for (int i = 0; i < documentDeniedReasonsModel.getCheckedOptions().size(); i++) {
                                String checkedOption = documentDeniedReasonsModel.getCheckedOptions().get(i);
                                Integer checkedOptionsId = documentDeniedReasonsModel.getCheckedOptionsId().get(i);
                                selectedOptionList.add(SelectedOption.builder()
                                        .id(checkedOptionsId)
                                        .label(checkedOption).build());
                            }
                        } else {
                            for (int i = 0; i < documentDeniedReasonsModel.getCheckedOptions().size(); i++) {
                                String checkedOption = documentDeniedReasonsModel.getCheckedOptions().get(i);
                                selectedOptionList.add(SelectedOption.builder().id(null).label(checkedOption).build());
                            }
                        }
                        documentDeniedReasonsModel.setSelectedOptions(selectedOptionList);
                        documentDeniedReasonsModel.setCheckedOptions(null);
                        documentDeniedReasonsModel.setCheckedOptionsId(null);
                        documentModel.setDocumentDeniedReasons(documentDeniedReasonsModel);
                    }
                    Optional.ofNullable(documentModel.getFiles())
                            .ifPresent(fileModels -> fileModels.forEach(fileModel -> {
                                if (filePath == null || previewOnly) {
                                    fileModel.setPath("");
                                } else {
                                    fileModel.setPath(applicationBaseUrl + filePath + fileModel.getId());
                                }
                            }));
                }));
    }

    @AfterMapping
    void modificationsAfterMapping(@MappingTarget ConnectedTenantModel.ConnectedTenantModelBuilder connectedTenantModelBuilder, @Context UserApi userApi,
            Tenant tenant) {
        // Build the immutable ConnectedTenantModel instance from the builder
        ConnectedTenantModel connectedTenantModel = connectedTenantModelBuilder.build();
        // Retrieve the DFC-specific apartment sharing model attached to the connected tenant
        fr.dossierfacile.api.front.model.dfc.apartment_sharing.ApartmentSharingModel apartmentSharingModel = connectedTenantModel.getApartmentSharing();
        // Populate partner tokens (full and public) for this apartment sharing when a matching PARTNER link exists
        updateTokens(tenant, apartmentSharingModel,
                l -> l.getLinkType() == ApartmentSharingLinkType.PARTNER && userApi != null && Objects.equals(l.getPartnerId(), userApi.getId()));

        // For DFC consumers, always expose only preview routes (no direct file download links) for tenant documents
        connectedTenantModel.getApartmentSharing().getTenants()
                .forEach(tenantModel -> setDocumentDeniedReasonsAndDocumentAndFilesRoutes(tenantModel.getDocuments(), null, true));
        // Apply the same preview-only logic to all guarantor documents of each tenant
        connectedTenantModel.getApartmentSharing().getTenants()
                .forEach(tenantModel -> Optional.ofNullable(tenantModel.getGuarantors()).ifPresent(guarantorModels -> guarantorModels
                        .forEach(guarantorModel -> setDocumentDeniedReasonsAndDocumentAndFilesRoutes(guarantorModel.getDocuments(), null, true))));
    }

    private String resolvePartnerToken(Document document, UserApi userApi) {
        if (userApi == null) {
            return null;
        }
        ApartmentSharing apartmentSharing = getApartmentSharing(document);
        if (apartmentSharing == null) {
            return null;
        }
        List<ApartmentSharingLink> links = apartmentSharing.getApartmentSharingLinks();
        if (links == null) {
            return null;
        }
        return links.stream()
                .filter(l -> l.getLinkType() == ApartmentSharingLinkType.PARTNER
                        && Objects.equals(l.getPartnerId(), userApi.getId())
                        && l.isFullData()
                        && !l.isDeleted()
                        && !l.isDisabled())
                .findFirst()
                .map(l -> l.getToken().toString())
                .orElse(null);
    }

    private ApartmentSharing getApartmentSharing(Document document) {
        if (document.getTenant() != null) {
            return document.getTenant().getApartmentSharing();
        }
        if (document.getGuarantor() != null && document.getGuarantor().getTenant() != null) {
            return document.getGuarantor().getTenant().getApartmentSharing();
        }
        return null;
    }

    private void hideDocumentAnalysisReportInfoLevel(List<DocumentModel> documents) {
        if (documents != null) {
            documents.forEach(it -> removeInfoAnalysisReportBrokenRules(it.getDocumentAnalysisReport()));
        }
    }

    private void removeInfoAnalysisReportBrokenRules(DocumentAnalysisReportModel documentAnalysisReport) {

        if (documentAnalysisReport != null) {
            documentAnalysisReport.setFailedRules(
                    documentAnalysisReport.getFailedRules().stream().filter(it -> it.getLevel().ordinal() >= minBrokenRulesLevel.ordinal())
                            .toList()
            );
        }

    }

}
