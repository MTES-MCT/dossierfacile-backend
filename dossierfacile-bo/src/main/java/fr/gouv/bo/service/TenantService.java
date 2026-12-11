package fr.gouv.bo.service;

import fr.dossierfacile.common.dto.mail.ApartmentSharingDto;
import fr.dossierfacile.common.dto.mail.TenantDto;
import fr.dossierfacile.common.entity.*;
import fr.dossierfacile.common.enums.*;
import fr.dossierfacile.common.exceptions.NotFoundException;
import fr.dossierfacile.common.mapper.mail.ApartmentSharingMapperForMail;
import fr.dossierfacile.common.mapper.mail.TenantMapperForMail;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.repository.SharedFileRepository;
import fr.dossierfacile.common.repository.TenantCommonRepository;
import fr.dossierfacile.common.repository.projection.TenantWaitingTimeBucketProjection;
import fr.dossierfacile.common.service.ApartmentSharingLinkService;
import fr.dossierfacile.common.service.interfaces.CompletedDossierService;
import fr.dossierfacile.common.service.interfaces.OperatorReviewPolicy;
import fr.dossierfacile.common.service.interfaces.FeatureFlagService;
import fr.dossierfacile.common.service.interfaces.LotteryTicketService;
import fr.dossierfacile.common.service.interfaces.PartnerCallBackService;
import fr.dossierfacile.common.service.interfaces.TenantCommonService;
import fr.dossierfacile.common.service.interfaces.TenantLogCommonService;
import fr.dossierfacile.common.utils.TransactionalUtil;
import fr.gouv.bo.dto.*;
import fr.gouv.bo.exception.BadRequestException;
import fr.gouv.bo.exception.MonthlySumChangedException;
import fr.gouv.bo.exception.DocumentNotFoundException;
import fr.gouv.bo.exception.GuarantorNotFoundException;
import fr.gouv.bo.model.ProcessedDocuments;
import fr.gouv.bo.repository.*;
import fr.gouv.bo.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static fr.gouv.bo.controller.BOController.REDIRECT_BO_HOME;
import static org.apache.commons.lang3.StringUtils.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class TenantService {

    private final Locale locale = LocaleContextHolder.getLocale();
    private final TenantCommonRepository tenantRepository;
    private final MailService mailService;
    private final PartnerCallBackService partnerCallBackService;
    private final UserService userService;
    private final MessageSource messageSource;
    private final DocumentRepository documentRepository;
    private final DocumentDeniedReasonsRepository documentDeniedReasonsRepository;
    private final MessageService messageService;
    private final BOApartmentSharingRepository apartmentSharingRepository;
    private final OperatorLogRepository operatorLogRepository;
    private final DocumentDeniedReasonsService documentDeniedReasonsService;
    private final DocumentService documentService;
    private final TenantLogService tenantLogService;
    private final KeycloakService keycloakService;
    private final ApartmentSharingService apartmentSharingService;
    private final ApartmentSharingLinkService apartmentSharingLinkService;
    private final GuarantorRepository guarantorRepository;
    private final TenantMapperForMail tenantMapperForMail;
    private final ApartmentSharingMapperForMail apartmentSharingMapperForMail;
    private final TenantCommonService tenantCommonService;
    private final TenantLogCommonService tenantLogCommonService;
    private final QuotaService quotaService;
    private final SharedFileRepository sharedFileRepository;
    private final CompletedDossierService completedDossierService;
    private final OperatorReviewPolicy operatorReviewPolicy;
    private final FeatureFlagService featureFlagService;
    private final LotteryTicketService lotteryTicketService;
    private final DasStudentStatusRepository dasStudentStatusRepository;

    @Value("${time.reprocess.application.minutes}")
    private int timeReprocessApplicationMinutes;

    @Value("${bo.watermark-pdf.failure-after-minutes:30}")
    private int watermarkPdfFailureAfterMinutes;

    public Page<Tenant> getTenantByIdOrEmail(String email, Pageable pageable) {
        if (isNumeric(email)) {
            List<Tenant> result = Optional.ofNullable(tenantRepository.findOneById(Long.parseLong(email)))
                    .map(Collections::singletonList)
                    .orElse(Collections.emptyList());
            return new PageImpl<>(result, pageable, result.size());
        }
        if (email.contains("@")) {
            return tenantRepository.findByTenantOrGuarantorEmailIgnoreCase(email.trim(), pageable);
        }
        String[] searchWords = Arrays.stream(email.trim().toLowerCase().split("\\s+"))
                .map(word -> "%" + word + "%")
                .toArray(String[]::new);
        return tenantRepository.findTenantByWordsAnywhere(searchWords, pageable);
    }

    public Tenant findTenantById(Long id) {
        return tenantRepository.findOneById(id);
    }

    public User getUserById(Long id) {
        return tenantRepository.getReferenceById(id);
    }

    public Tenant getTenantById(Long id) {
        return tenantRepository.findOneById(id);
    }

    public Tenant find(Long id) {
        return tenantRepository.findOneById(id);
    }

    public Tenant addOperatorComment(UserPrincipal principal, Long tenantId, String comment) {
        Tenant tenant = find(tenantId);
        tenant.setOperatorComment(comment);
        tenantLogService.addOperatorCommentLog(principal.getId(), tenant.getId(), comment);
        return tenantRepository.save(tenant);
    }

    // ! used in thymeleaf template
    public Boolean hasVerifiedEmailIfExistsInKeycloak(Tenant tenant) {
        UserRepresentation keyCloakUser = keycloakService.getKeyCloakUser(tenant.getKeycloakId());
        if (keyCloakUser == null) {
            return null;
        }
        return keyCloakUser.isEmailVerified();
    }

    public synchronized String redirectToApplication(UserPrincipal operator, Long tenantId) {
        LocalDateTime localDateTime = LocalDateTime.now().minusMinutes(timeReprocessApplicationMinutes);
        Tenant tenant;
        Long operatorId = operator.getId();

        if (tenantId == null) {
            tenant = tenantRepository.findMyNextApplication(localDateTime, operatorId);
        } else {
            tenant = find(tenantId);
            if (tenant == null) {
                log.warn("Attempt to open a tenant that does not exists : t={}", tenantId);
                // we redirect him to the home of the BO
                return REDIRECT_BO_HOME;
            }
        }

        if (tenant != null) {
            // Quota checked here (outside the if/else above) so it applies to all roles:
            // OPERATOR auto-assigned via tenantId == null, and SUPPORT/MANAGER/ADMIN targeting an explicit tenantId.
            quotaService.checkQuota(operator, ActionOperatorType.START_PROCESS);
            User user = userService.findUserByEmail(operator.getEmail());
            operatorLogRepository.save(new OperatorLog(
                    tenant, user, tenant.getStatus(), ActionOperatorType.START_PROCESS
            ));

            updateOperatorDateTimeTenant(tenant.getId());

            var nextTenantInCouple = findNextTenantInCouple(tenant.getId());
            // If the current finded tenant is in a couple application, we also lock the next tenant of the couple for 5 minutes to allow the same operator to process it after
            if (nextTenantInCouple.isPresent()) {
                updateOperatorDateTimeTenant(nextTenantInCouple.get().getId());
            }

            return "redirect:/bo/tenant/" + tenant.getId() + "/processFile";
        } else {
            return REDIRECT_BO_HOME;
        }
    }

    public List<Tenant> findAllTenantsByApartmentSharingAndReorderDocumentsByCategory(Long id) {
        List<Tenant> tenants = tenantRepository.findAllByApartmentSharingId(id);
        for (Tenant tenant : tenants) {
            tenant.getDocuments().sort(Comparator.comparing(Document::getDocumentCategory));
            for (Guarantor guarantor : tenant.getGuarantors()) {
                guarantor.getDocuments().sort(Comparator.comparing(Document::getDocumentCategory));
            }
        }
        tenants.sort(Comparator.comparing(Tenant::getTenantType));
        return tenants;
    }

    @Transactional
    public void validateTenantFile(UserPrincipal principal, Long tenantId) {
        validateTenantFile(tenantId, userService.findUserByEmail(principal.getEmail()));
    }

    @Transactional
    public void validateTenantFile(Long tenantId, BOUser operator) {
        Tenant tenant = find(tenantId);

        validateTenantDocuments(tenant);
        validateTenantGuarantors(tenant);
        changeTenantStatusToValidated(tenant, operator, ProcessedDocuments.NONE);
    }

    @Transactional
    public void declineTenantForTesting(Long tenantId, BOUser operator, String messageBody, List<DocumentCategory> categories) {
        Tenant tenant = find(tenantId);

        declineTenantDocuments(tenant, categories);
        declineTenantGuarantorsDocuments(tenant, categories);
        Message message = messageService.create(
                MessageDTO.builder().message(messageBody).emailHtml(messageBody).build(),
                tenant, false, true);
        changeTenantStatusToDeclined(tenant, operator, message, ProcessedDocuments.NONE);
    }

    // categories empty means decline all documents
    private void declineTenantDocuments(Tenant tenant, List<DocumentCategory> categories) {
        Optional.ofNullable(tenant.getDocuments())
                .orElse(new ArrayList<>())
                .stream()
                .filter(document -> categories.isEmpty() || categories.contains(document.getDocumentCategory()))
                .forEach(document -> {
                    document.setDocumentStatus(DocumentStatus.DECLINED);
                    documentRepository.save(document);
                });
    }

    private void declineTenantGuarantorsDocuments(Tenant tenant, List<DocumentCategory> categories) {
        Optional.ofNullable(tenant.getGuarantors())
                .orElse(new ArrayList<>())
                .forEach(guarantor -> Optional.ofNullable(guarantor.getDocuments())
                        .orElse(new ArrayList<>())
                        .stream()
                        .filter(document -> categories.isEmpty() || categories.contains(document.getDocumentCategory()))
                        .forEach(document -> {
                            document.setDocumentStatus(DocumentStatus.DECLINED);
                            documentRepository.save(document);
                        }));
    }

    private void validateTenantDocuments(Tenant tenant) {
        Optional.ofNullable(tenant.getDocuments())
                .orElse(new ArrayList<>())
                .forEach(document -> {
                    document.setDocumentStatus(DocumentStatus.VALIDATED);
                    document.setDocumentDeniedReasons(null);
                    documentRepository.save(document);
                });
    }

    private void validateTenantGuarantors(Tenant tenant) {
        Optional.ofNullable(tenant.getGuarantors())
                .orElse(new ArrayList<>())
                .forEach(guarantor -> Optional.ofNullable(guarantor.getDocuments())
                        .orElse(new ArrayList<>())
                        .forEach(document -> {
                            document.setDocumentStatus(DocumentStatus.VALIDATED);
                            document.setDocumentDeniedReasons(null);
                            documentRepository.save(document);
                        }));
    }

    public Tenant findTenantByEmail(String email) {
        return tenantRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new NotFoundException("Tenant not found with email: " + email));
    }

    public Optional<Tenant> findTenantByEmailOptional(String email) {
        return tenantRepository.findByEmailIgnoreCase(email);
    }

    private boolean updateFileStatus(CustomMessage customMessage) {
        List<MessageItem> messageItems = customMessage.getMessageItems();

        boolean areAllDocumentsValid = true;
        for (MessageItem messageItem : messageItems) {

            ItemDetail messageItem1 = messageItem.getItemDetailList().stream().filter(ItemDetail::isCheck).findAny().orElse(null);

            if (messageItem1 == null && messageItem.getCommentDoc().isEmpty()) {
                documentRepository.findById(messageItem.getDocumentId()).ifPresent(d -> {
                    d.setDocumentStatus(DocumentStatus.VALIDATED);
                    d.setDocumentDeniedReasons(null);
                    documentRepository.save(d);
                });
            } else {
                areAllDocumentsValid = false;
                documentRepository.findById(messageItem.getDocumentId()).ifPresent(d -> {
                    d.setDocumentStatus(DocumentStatus.DECLINED);
                    documentRepository.save(d);
                });
            }

        }
        List<GuarantorItem> guarantorItems = customMessage.getGuarantorItems();
        for (GuarantorItem guarantorItem : guarantorItems) {
            messageItems = guarantorItem.getMessageItems();
            for (MessageItem messageItem : messageItems) {

                ItemDetail messageItem1 = messageItem.getItemDetailList().stream().filter(ItemDetail::isCheck).findAny().orElse(null);

                if (messageItem1 == null && messageItem.getCommentDoc().isEmpty()) {
                    documentRepository.findById(messageItem.getDocumentId()).ifPresent(d -> {
                        d.setDocumentStatus(DocumentStatus.VALIDATED);
                        d.setDocumentDeniedReasons(null);
                        documentRepository.save(d);
                    });
                } else {
                    areAllDocumentsValid = false;
                    documentRepository.findById(messageItem.getDocumentId()).ifPresent(d -> {
                        d.setDocumentStatus(DocumentStatus.DECLINED);
                        documentRepository.save(d);
                    });
                }
            }
        }
        return areAllDocumentsValid;
    }

    private void processDocumentDeniedReasons(MessageItem messageItem, List<Long> documentDeniedReasonsIds) {
        DocumentDeniedReasons documentDeniedReasons = new DocumentDeniedReasons();
        for (ItemDetail itemDetail : messageItem.getItemDetailList()) {
            if (itemDetail.isCheck()) {
                documentDeniedReasons.getCheckedOptions().add(itemDetail.getFormattedMessage());
                documentDeniedReasons.getCheckedOptionsId().add(itemDetail.getIdOptionMessage());
            }
        }

        if (!messageItem.getCommentDoc().isEmpty()) {
            documentDeniedReasons.setComment(messageItem.getCommentDoc());
        }

        if (!documentDeniedReasons.getCheckedOptionsId().isEmpty()
                || (documentDeniedReasons.getComment() != null && !documentDeniedReasons.getComment().isBlank())) {
            Document document = documentRepository.findById(messageItem.getDocumentId())
                    .orElseThrow(() -> new DocumentNotFoundException(messageItem.getDocumentId()));
            documentDeniedReasons.setDocument(document);
            documentDeniedReasons.setDocumentCategory(document.getDocumentCategory());
            documentDeniedReasons.setDocumentSubCategory(document.getDocumentSubCategory());
            documentDeniedReasons.setDocumentCategoryStep(document.getDocumentCategoryStep());
            if (document.getGuarantor() != null) {
                documentDeniedReasons.setDocumentTenantType("guarantor");
            } else {
                documentDeniedReasons.setDocumentTenantType("tenant");
            }
            documentDeniedReasonsRepository.save(documentDeniedReasons);
            DocumentDeniedReasons documentDeniedReasonsToDelete = document.getDocumentDeniedReasons();
            documentService.updateDocumentWithDocumentDeniedReasons(documentDeniedReasons, messageItem.getDocumentId());
            if (documentDeniedReasonsToDelete != null) {
                documentDeniedReasonsRepository.delete(documentDeniedReasonsToDelete);
            }
            documentDeniedReasonsIds.add(documentDeniedReasons.getId());
        }
    }

    private void updateDocumentDeniedReasons(CustomMessage customMessage, Message message) {
        List<Long> documentDeniedReasonsIds = new ArrayList<>();
        for (MessageItem messageItem : customMessage.getMessageItems()) {
            processDocumentDeniedReasons(messageItem, documentDeniedReasonsIds);
        }
        for (GuarantorItem guarantorItem : customMessage.getGuarantorItems()) {
            for (MessageItem messageItem : guarantorItem.getMessageItems()) {
                processDocumentDeniedReasons(messageItem, documentDeniedReasonsIds);
            }
        }
        if (!documentDeniedReasonsIds.isEmpty()) {
            documentDeniedReasonsService.updateDocumentDeniedReasonsWithMessage(message, documentDeniedReasonsIds);
        }
    }

    private String documentCategoryLabel(MessageItem msg) {
        return messageSource.getMessage(msg.getDocumentCategory().getLabel(), null, locale);
    }

    private void appendDeniedReasons(StringBuilder html, String name, List<MessageItem> messageItems) {
        html.append("<li>");
        html.append("<strong class=\"name\">");
        html.append(HtmlUtils.htmlEscape(name));
        html.append("</strong>");
        for (MessageItem messageItem : messageItems) {
            if (isDenied(messageItem)) {
                html.append("<hr/><strong>");
                html.append(documentCategoryLabel(messageItem));
                html.append("</strong>");
                html.append("<ul class=\"reasons\">");
                for (ItemDetail itemDetail : messageItem.getItemDetailList()) {
                    if (itemDetail.isCheck()) {
                        html.append("<li>");
                        html.append(itemDetail.getFormattedMessage());
                        html.append("</li>");
                    }
                }
                if (!messageItem.getCommentDoc().isEmpty()) {
                    html.append("<li>");
                    html.append(HtmlUtils.htmlEscape(messageItem.getCommentDoc()));
                    html.append("</li>");
                }
                html.append("</ul>");
            }
        }
        html.append("</li>");
    }

    private void appendCategoriesNames(StringBuilder html, List<MessageItem> messageItems) {
        for (MessageItem messageItem : messageItems) {
            if (isDenied(messageItem)) {
                html.append("<li class=\"category-name\">");
                html.append(documentCategoryLabel(messageItem));
                html.append("</li>");
            }
        }
    }

    private void appendCategoriesNamesForEmail(StringBuilder html, List<MessageItem> messageItems) {
        for (MessageItem messageItem : messageItems) {
            if (isDenied(messageItem)) {
                html.append("<li>");
                html.append(documentCategoryLabel(messageItem));
                html.append("</li>");
            }
        }
    }

    private void addHtmlSectionForEmail(StringBuilder builder, String name, List<MessageItem> messageItems) {
        builder.append("<div style=\"background-color:#f6f6f6;border-radius:4px;padding-top:10px;padding-left:10px;padding-right:10px;margin-bottom:10px;\">");
        builder.append("<strong>");
        builder.append(HtmlUtils.htmlEscape(name));
        builder.append("</strong>");
        builder.append("<ul style=\"padding-bottom:10px;padding-top:10px;text-decoration:underline;line-height:30px;text-align: left\">");
        appendCategoriesNamesForEmail(builder, messageItems);
        builder.append("</ul>");
        builder.append("</div>");
    }

    private String guarantorLabel(GuarantorItem guarantorItem) {
        Long guarantorId = guarantorItem.getGuarantorId();
        Guarantor guarantor = guarantorRepository.findById(guarantorId).orElseThrow(() -> new GuarantorNotFoundException(guarantorId));
        return "Garant : " + guarantor.getCompleteName();
    }

    private Map<Long, Document> validateMonthlySums(CustomMessage customMessage, Tenant tenant) {
        Map<Long, Document> documents = Stream.concat(tenant.getDocuments().stream(),
                tenant.getGuarantors().stream().flatMap(guarantor -> guarantor.getDocuments().stream()))
                .collect(Collectors.toMap(Document::getId, document -> document));
        List<MessageItem> items = Stream.concat(customMessage.getMessageItems().stream(),
                customMessage.getGuarantorItems().stream().flatMap(guarantor -> guarantor.getMessageItems().stream())).toList();
        for (MessageItem item : items) {
            Document document = documents.get(item.getDocumentId());
            if (document == null) {
                throw new BadRequestException("Ce document n'appartient pas au dossier traité.");
            }
            validateMonthlySum(item, document);
        }
        return documents;
    }

    private void validateMonthlySum(MessageItem item, Document document) {
        if (document.getDocumentCategory() != DocumentCategory.FINANCIAL) {
            return;
        }
        // The initial amount is a snapshot: reject a stale form before applying any verdict or correction.
        if (!Objects.equals(item.getMonthlySum(), document.getMonthlySum())) {
            throw new MonthlySumChangedException();
        }
        Integer sum = item.getNewMonthlySum();
        // An already missing amount can remain missing while requesting a corrected document.
        if (sum == null && document.getMonthlySum() == null && isDenied(item)) {
            return;
        }
        if (sum == null || sum < 0) {
            throw new BadRequestException("Veuillez renseigner un montant mensuel valide pour chaque justificatif de ressources.");
        }
    }

    private void processMonthlySums(CustomMessage customMessage, Tenant tenant, Long operatorId, Map<Long, Document> documents) {
        List<Pair<String, List<MessageItem>>> itemsChanged = new ArrayList<>();
        var items = updateMonthlySums(customMessage.getMessageItems(), tenant, operatorId, documents);
        if (!items.isEmpty()) {
            itemsChanged.add(Pair.of(tenant.getFullName(), items));
        }
        for (GuarantorItem guarantorItem : customMessage.getGuarantorItems()) {
            var guarantorItems = updateMonthlySums(guarantorItem.getMessageItems(), tenant, operatorId, documents);
            if (!guarantorItems.isEmpty()) {
                itemsChanged.add(Pair.of(guarantorLabel(guarantorItem), guarantorItems));
            }
        }
        if (!itemsChanged.isEmpty()) {
            apartmentSharingService.resetDossierPdfGenerated(tenant.getApartmentSharing());
            sendAmountChangedMessage(itemsChanged, tenant);
        }
    }

    private List<MessageItem> updateMonthlySums(List<MessageItem> items, Tenant tenant, Long operatorId, Map<Long, Document> documents) {
        List<MessageItem> itemsChanged = new ArrayList<>();
        for (MessageItem item : items) {
            Document document = documents.get(item.getDocumentId());
            if (document.getDocumentCategory() == DocumentCategory.FINANCIAL
                    && !Objects.equals(document.getMonthlySum(), item.getNewMonthlySum())) {
                item.setMonthlySum(document.getMonthlySum());
                log.info("Update document monthly sum : " + item.getDocumentId() + ", from " + item.getMonthlySum() + " to " + item.getNewMonthlySum());
                tenantLogService.addUpdateAmountLog(tenant.getId(), operatorId, document, item.getNewMonthlySum());
                document.setMonthlySum(item.getNewMonthlySum());
                documentRepository.save(document);
                itemsChanged.add(item);
            }
        }
        return itemsChanged;
    }

    public Message sendCustomMessage(Tenant tenant, CustomMessage customMessage) {
        boolean forTenant = hasCheckedItem(customMessage.getMessageItems());
        boolean forGuarantor = hasGuarantorCheckedItem(customMessage.getGuarantorItems());
        if (!forTenant && !forGuarantor) {
            return null;
        }

        List<MessageItem> messageItems = customMessage.getMessageItems();
        StringBuilder html = new StringBuilder();
        StringBuilder emailHtml = new StringBuilder();

        html.append("<ul class=\"custom-message\"><li><p>");
        html.append(messageSource.getMessage("bo.tenant.custom.email.head", null, locale));
        html.append("</p>");

        if (forTenant) {
            html.append("<strong class=\"name\">");
            html.append(HtmlUtils.htmlEscape(tenant.getFirstName()));
            html.append("</strong>");
            html.append("<ul class=\"doc-list\">");
            appendCategoriesNames(html, messageItems);
            html.append("</ul>");
        }

        List<GuarantorItem> guarantorItems = customMessage.getGuarantorItems();

        for (GuarantorItem guarantorItem : guarantorItems) {
            if (hasCheckedItem(guarantorItem.getMessageItems())) {
                html.append("<strong class=\"name\">");
                html.append(HtmlUtils.htmlEscape(guarantorLabel(guarantorItem)));
                html.append("</strong>");
                html.append("<ul class=\"doc-list\">");
                appendCategoriesNames(html, guarantorItem.getMessageItems());
                html.append("</ul>");
            }
        }
        html.append("</li>");

        if (forTenant) {
            appendDeniedReasons(html, tenant.getFirstName(), messageItems);
        }
        for (GuarantorItem guarantorItem : customMessage.getGuarantorItems()) {
            if (hasCheckedItem(guarantorItem.getMessageItems())) {
                appendDeniedReasons(html, guarantorLabel(guarantorItem), guarantorItem.getMessageItems());
            }
        }

        html.append("<li>");
        html.append(messageSource.getMessage("bo.tenant.custom.email.footer1", null, locale));
        html.append("</li></ul>");

        prepareEmailHtml(emailHtml, forTenant, tenant, messageItems, guarantorItems);

        Message message = messageService.create(new MessageDTO(html.toString(), emailHtml.toString()), tenant, false, true);
        updateDocumentDeniedReasons(customMessage, message);
        return message;
    }

    private void prepareEmailHtml(
            StringBuilder builder,
            boolean forTenant,
            Tenant tenant,
            List<MessageItem> messageItems,
            List<GuarantorItem> guarantorItems
    ) {
        if (forTenant) {
            addHtmlSectionForEmail(builder, tenant.getFirstName(), messageItems);
        }

        for (GuarantorItem guarantorItem : guarantorItems) {
            if (hasCheckedItem(guarantorItem.getMessageItems())) {
                addHtmlSectionForEmail(builder, guarantorLabel(guarantorItem), guarantorItem.getMessageItems());
            }
        }
    }

    @Transactional
    public void declineTenant(UserPrincipal principal, Long tenantId) {
        Tenant tenant = find(tenantId);
        User operator = userService.findUserByEmail(principal.getEmail());

        Optional.ofNullable(tenant.getDocuments())
                .orElse(new ArrayList<>())
                .forEach(document -> {
                    document.setDocumentStatus(DocumentStatus.DECLINED);
                    documentRepository.save(document);
                });
        Optional.ofNullable(tenant.getGuarantors())
                .orElse(new ArrayList<>())
                .forEach(guarantor -> Optional.ofNullable(guarantor.getDocuments())
                        .orElse(new ArrayList<>())
                        .forEach(document -> {
                            document.setDocumentStatus(DocumentStatus.DECLINED);
                            documentRepository.save(document);
                        }));
        changeTenantStatusToDeclined(tenant, operator, null, ProcessedDocuments.NONE);
    }

    @Transactional
    public void reprocessTenant(UserPrincipal principal, Long tenantId) {
        Tenant tenant = find(tenantId);
        User operator = userService.findUserByEmail(principal.getEmail());

        // A COMPLETED dossier has no DECLINED document: the support sends it to the operator queue
        if (tenant.getStatus() == TenantFileStatus.COMPLETED) {
            completedDossierService.forceOperatorReview(tenant, operator.getId());
            return;
        }

        // reprocess declined documents for all guarantors of tenant
        int reprocessed = reprocessDeclinedDocuments(tenant.getDocuments());
        reprocessed += Optional.ofNullable(tenant.getGuarantors()).orElse(new ArrayList<>())
                .stream()
                .mapToInt(g -> reprocessDeclinedDocuments(g.getDocuments()))
                .sum();

        if (reprocessed == 0) {
            log.info("Reprocess requested but no DECLINED documents for tenant {} by op {}",
                    tenantId, operator.getId());
            return;
        }

        TenantFileStatus statusBeforeReprocess = tenant.getStatus();
        tenant.setStatus(tenant.computeStatus());
        tenantRepository.save(tenant);
        // The full PDF shows the status of the dossier and the date of its entry in the queue
        apartmentSharingService.resetDossierPdfGenerated(tenant.getApartmentSharing());
        // Deliberate operator re-queue: an assumed lottery bypass
        if (statusBeforeReprocess != TenantFileStatus.TO_PROCESS && tenant.getStatus() == TenantFileStatus.TO_PROCESS) {
            tenantLogCommonService.logQueueEntered(tenant.getId(), QueueEntrySource.BO_REPROCESS);
        }
        tenantLogService.addReprocessTenantLog(tenant.getId(), operator.getId(), reprocessed);
    }

    private int reprocessDeclinedDocuments(List<Document> documents) {
        int count = 0;
        for (Document d : Optional.ofNullable(documents).orElse(new ArrayList<>())) {
            if (d.getDocumentStatus() == DocumentStatus.DECLINED) {
                d.setDocumentStatus(DocumentStatus.TO_PROCESS);
                d.setDocumentDeniedReasons(null);
                documentRepository.save(d);
                count++;
            }
        }
        return count;
    }

    private boolean isDenied(MessageItem messageItem) {
        boolean messageItemCheck = messageItem.getItemDetailList().stream().anyMatch(ItemDetail::isCheck);
        return messageItemCheck || isNotEmpty(messageItem.getCommentDoc());
    }

    private boolean hasCheckedItem(List<MessageItem> messageItems) {
        return messageItems.stream().anyMatch(this::isDenied);
    }

    private boolean hasGuarantorCheckedItem(List<GuarantorItem> guarantorItems) {
        return guarantorItems.stream().anyMatch(item -> hasCheckedItem(item.getMessageItems()));
    }

    @Transactional
    public String customMessage(UserPrincipal principal, Long tenantId, CustomMessage customMessage) {
        Tenant tenant = find(tenantId);
        if (tenant == null) {
            log.error("BOTenantController customEmail not found tenant with id : {}", tenantId);
            return "redirect:/error";
        }
        User operator = userService.findUserByEmail(principal.getEmail());
        updateFileStatus(customMessage);
        Message message = sendCustomMessage(tenant, customMessage);
        changeTenantStatusToDeclined(tenant, operator, message, ProcessedDocuments.NONE);

        return REDIRECT_BO_HOME;
    }

    public void updateOperatorDateTimeTenant(Long tenantId) {
        Tenant tenant = find(tenantId);
        tenant.setOperatorDateTime(LocalDateTime.now());
        tenantRepository.save(tenant);
    }

    @Transactional
    public void processFile(Long tenantId, CustomMessage customMessage, UserPrincipal principal) {
        Tenant tenant = find(tenantId);

        if (tenant == null) {
            log.error("Tenant not found from id : {}", tenantId);
            throw new IllegalStateException("You cannot treat an empty tenant");
        }
        //check tenant status before trying to validate or to deny
        if (tenant.getStatus() != TenantFileStatus.TO_PROCESS) {
            log.error("Operator try to validate/deny a not TO PROCESS tenant : t={} op={}", tenantId, principal.getEmail());
            throw new IllegalStateException("You cannot treat a tenant which is not TO PROCESS");
        }
        // Validate every amount before changing statuses, saving documents or sending messages.
        Map<Long, Document> documents = validateMonthlySums(customMessage, tenant);
        User operator = userService.findUserByEmail(principal.getEmail());

        ProcessedDocuments processedDocuments = ProcessedDocuments.in(customMessage);
        boolean allDocumentsValid = updateFileStatus(customMessage);

        processMonthlySums(customMessage, tenant, operator.getId(), documents);

        if (allDocumentsValid) {
            changeTenantStatusToValidated(tenant, operator, processedDocuments);
        } else {
            Message message = sendCustomMessage(tenant, customMessage);
            changeTenantStatusToDeclined(tenant, operator, message, processedDocuments);
        }
        updateOperatorDateTimeTenant(tenantId);
    }

    private void sendAmountChangedMessage(List<Pair<String, List<MessageItem>>> changeList, Tenant tenant) {
        StringBuilder html = new StringBuilder();
        html.append("<p>Bonjour,</p>");
        if (changeList.size() == 1 && changeList.getFirst().getRight().size() == 1) {
            String name = changeList.getFirst().getLeft();
            MessageItem item = changeList.getFirst().getRight().getFirst();
            html.append("<p>Nos agents ont ajusté <strong>le montant de votre revenu</strong> déclaré afin qu’il corresponde à vos justificatifs.");
            html.append("<br/> Le montant suivant a été modifié pour garantir la cohérence et la fiabilité de votre dossier :");
            html.append("<p class=\"fr-mb-0\"><strong>");
            html.append(HtmlUtils.htmlEscape(name));
            html.append("</strong></p>");
            html.append("<p><strong>");
            appendAmountChange(html, item);
            html.append("</p>");
        } else {
            html.append("<p>Nos agents ont ajusté <strong>certains montants de revenus</strong> déclarés afin qu’ils correspondent à vos justificatifs.");
            html.append("<br/> Les valeurs suivantes ont été modifiées pour garantir la cohérence et la fiabilité de votre dossier :");
            for (Pair<String, List<MessageItem>> change : changeList) {
                html.append("<p class=\"fr-mb-0\"><strong>");
                html.append(change.getLeft());
                html.append("</strong></p>");
                html.append("<ul>");
                for (MessageItem item : change.getRight()) {
                    html.append("<li>");
                    html.append("<strong>");
                    appendAmountChange(html, item);
                    html.append("</li>");
                }
                html.append("</ul>");
            }
        }
        html.append("<p>👉 Vous pouvez consulter la version mise à jour dans votre espace.</p>");
        html.append(
                "<p>Si vous souhaitez modifier ce montant, vous êtes libre de le faire, mais votre dossier devra alors repasser par le processus complet de validation.<br/> ");
        html.append(
                "<strong>Pour un traitement plus rapide, nous vous invitons à contacter notre support via ce lien : <a href=\"/contact?open=form\">Lien support</a>.</strong></p>");
        html.append("<p><em>Rappel : vous avez accepté que notre équipe procède à cet ajustement en cas d’incohérence.</em></p>");
        html.append("<p>Bonne journée</p>");
        messageService.create(MessageDTO.builder().message(html.toString()).build(), tenant, false, false);
        TenantDto tenantDto = tenantMapperForMail.toDto(tenant);
        mailService.sendEmailAmountChanged(tenantDto);
    }

    private void appendAmountChange(StringBuilder html, MessageItem item) {
        html.append(messageSource.getMessage("document_sub_category." + item.getDocumentSubCategory(), null, locale));
        if (item.getDocumentCategoryStep() != null) {
            html.append(" - ");
            html.append(messageSource.getMessage("document_category_step." + item.getDocumentCategoryStep(), null, locale));
        }
        html.append(" : </strong>");
        html.append(" déclaré <strong>");
        html.append(item.getMonthlySum() == null ? "non renseigné" : item.getMonthlySum() + " €");
        html.append("</strong> → corrigé à <strong>");
        html.append(item.getNewMonthlySum());
        html.append(" €</strong>");
    }

    @Transactional
    //todo : Review this method to refactor with the others DENY OR VALIDATE documents for tenants
    public String updateStatusOfTenantFromAdmin(
            UserPrincipal principal,
            MessageDTO messageDTO,
            Long tenantId
    ) {
        User operator = userService.findUserByEmail(principal.getEmail());
        Tenant tenant = tenantRepository.findOneById(tenantId);
        messageService.create(messageDTO, tenant, false, false);

        Optional.ofNullable(tenant.getDocuments())
                .orElse(new ArrayList<>())
                .forEach(document -> {
                    if (document.getDocumentStatus().equals(DocumentStatus.TO_PROCESS)) {
                        document.setDocumentStatus(DocumentStatus.DECLINED);
                        documentRepository.save(document);
                    }
                });
        Optional.ofNullable(tenant.getGuarantors())
                .orElse(new ArrayList<>())
                .forEach(guarantor -> Optional.ofNullable(guarantor.getDocuments())
                        .orElse(new ArrayList<>())
                        .forEach(document -> {
                            if (document.getDocumentStatus().equals(DocumentStatus.TO_PROCESS)) {
                                document.setDocumentStatus(DocumentStatus.DECLINED);
                                documentRepository.save(document);
                            }
                        }));
        changeTenantStatusToDeclined(tenant, operator, null, ProcessedDocuments.ONE);

        return "redirect:/bo/colocation/" + tenant.getApartmentSharing().getId() + "#tenant" + tenant.getId();
    }

    @Transactional
    protected void updateTenantStatus(Tenant tenant, User operator) {
        TenantFileStatus previousStatus = tenant.getStatus();
        tenant.setStatus(operatorReviewPolicy.resolveStatus(tenant, tenant.computeStatus()));
        tenantRepository.save(tenant);
        if (previousStatus != tenant.getStatus()) {
            switch (tenant.getStatus()) {
                case VALIDATED -> changeTenantStatusToValidated(tenant, operator, ProcessedDocuments.ONE);
                case DECLINED -> changeTenantStatusToDeclined(tenant, operator, null, ProcessedDocuments.ONE);
                case TO_PROCESS -> tenantLogCommonService.logQueueEntered(tenant.getId(), QueueEntrySource.BO_RECOMPUTE);
            }
            messageService.markReadAdmin(tenant);
        }
    }

    private void changeTenantStatusToValidated(Tenant tenant, User operator, ProcessedDocuments processedDocuments) {
        // Call core validation logic
        tenantCommonService.changeTenantStatusToValidated(tenant);

        // Add operator-specific logging
        messageService.markReadAdmin(tenant);
        tenantLogCommonService.saveTenantLog(new TenantLog(LogType.ACCOUNT_VALIDATED, tenant.getId(), operator.getId()));
        operatorLogRepository.save(new OperatorLog(tenant, operator, tenant.getStatus(), ActionOperatorType.STOP_PROCESS, processedDocuments.count(),
                processedDocuments.timeSpent()));
    }

    private void changeTenantStatusToDeclined(Tenant tenant, User operator, Message message, ProcessedDocuments processedDocuments) {
        tenant.setStatus(TenantFileStatus.DECLINED);
        tenantRepository.save(tenant);
        // Verdict: the lottery draw win is spent
        lotteryTicketService.consumeDrawnTicket(tenant.getId());
        messageService.markReadAdmin(tenant);

        tenantLogCommonService
                .saveTenantLog(new TenantLog(LogType.ACCOUNT_DENIED, tenant.getId(), operator.getId(), (message == null) ? null : message.getId()));
        operatorLogRepository.save(new OperatorLog(
                tenant, operator, tenant.getStatus(), ActionOperatorType.STOP_PROCESS, processedDocuments.count(), processedDocuments.timeSpent()
        ));

        // prepare for mail
        TenantDto tenantDto = tenantMapperForMail.toDto(tenant);
        ApartmentSharingDto apartmentSharingDto = apartmentSharingMapperForMail.toDto(tenant.getApartmentSharing());

        // sendCallBack is sent after Commit
        partnerCallBackService.sendCallBack(tenant, PartnerCallBackType.DENIED_ACCOUNT);

        TransactionalUtil.afterCommit(() -> {
            if (apartmentSharingDto.getApplicationType() == ApplicationType.COUPLE) {
                apartmentSharingDto.getTenants().stream()
                        .filter(t -> isNotBlank(t.getEmail()))
                        .forEach(t -> mailService.sendEmailToTenantAfterTenantDenied(t, tenantDto, message));
            } else {
                mailService.sendMailNotificationAfterDeny(tenantDto, message);
            }

        });
    }

    public List<Document> getAllDocumentCategories(Tenant tenant) {

        List<Document> documentList = tenant.getDocuments();

        List<DocumentCategory> listCategories = new ArrayList<>();
        listCategories.add(DocumentCategory.IDENTIFICATION);
        listCategories.add(DocumentCategory.RESIDENCY);
        listCategories.add(DocumentCategory.PROFESSIONAL);
        listCategories.add(DocumentCategory.FINANCIAL);
        listCategories.add(DocumentCategory.TAX);

        List<DocumentCategory> tenantListDocument = new ArrayList<>();
        documentList.forEach(document -> tenantListDocument.add(document.getDocumentCategory()));

        listCategories.forEach(documentCategory -> {
            if (!tenantListDocument.contains(documentCategory)) {
                Document docMissing = new Document();
                docMissing.setDocumentCategory(documentCategory);
                documentList.add(docMissing);
            }
        });

        documentList.sort(Comparator.comparing(Document::getDocumentCategory));
        return documentList;
    }

    public List<Document> getAllDocumentCategoriesGuarantor(Guarantor guarantor) {

        List<Document> documentList = guarantor.getDocuments();
        List<DocumentCategory> listCategories = new ArrayList<>();

        switch (guarantor.getTypeGuarantor().name()) {
            case "NATURAL_PERSON" -> {

                listCategories.add(DocumentCategory.IDENTIFICATION);
                listCategories.add(DocumentCategory.RESIDENCY);
                listCategories.add(DocumentCategory.PROFESSIONAL);
                listCategories.add(DocumentCategory.FINANCIAL);
                listCategories.add(DocumentCategory.TAX);

                documentList = getMissingDocuments(guarantor, listCategories, documentList);
                return documentList;
            }
            case "LEGAL_PERSON" -> {

                listCategories.add(DocumentCategory.IDENTIFICATION);
                listCategories.add(DocumentCategory.IDENTIFICATION_LEGAL_PERSON);
                documentList = getMissingDocuments(guarantor, listCategories, documentList);
                return documentList;
            }
            case "ORGANISM" -> {
                if (guarantor.getDocuments().size() != 1) {
                    Document docMissing = new Document();
                    docMissing.setDocumentCategory(DocumentCategory.IDENTIFICATION);
                    documentList.add(docMissing);
                    return documentList;
                }
            }
        }

        return documentList;
    }

    public List<Document> getMissingDocuments(Guarantor guarantor, List<DocumentCategory> listCategories, List<Document> documentList) {
        List<DocumentCategory> guarantorListDocument = new ArrayList<>();
        guarantor.getDocuments().forEach(document -> guarantorListDocument.add(document.getDocumentCategory()));
        listCategories.forEach(documentCategory -> {
            if (!guarantorListDocument.contains(documentCategory)) {
                Document docMissing = new Document();
                docMissing.setDocumentCategory(documentCategory);
                documentList.add(docMissing);
            }
        });
        documentList.sort(Comparator.comparing(Document::getDocumentCategory));
        return documentList;
    }

    public long countTenantsWithStatusInToProcess() {
        return tenantRepository.countAllToProcessForOperators(TenantFileStatus.TO_PROCESS);
    }

    public List<TenantWaitingTimeBucketProjection> getToProcessFullyWatermarkedTenantWaitingTimeBuckets() {
        return tenantRepository.findToProcessFullyWatermarkedTenantWaitingTimeBuckets();
    }

    public long countTenantsToProcessWithWatermarkPdfGenerationFailed() {
        LocalDateTime threshold = LocalDateTime.now().minusMinutes(watermarkPdfFailureAfterMinutes);
        return tenantRepository.countTenantsToProcessWithWatermarkPdfGenerationFailed(threshold);
    }

    public Tenant getTenantByEmail(String email) {
        return tenantRepository.findByEmail(email).get();
    }

    @Transactional
    public Long dissociateTenant(Tenant tenant, BOUser operator) {
        ApartmentSharing oldApartmentSharing = tenant.getApartmentSharing();
        if (oldApartmentSharing.getApplicationType() == ApplicationType.ALONE) {
            throw new IllegalStateException("Cannot dissociate tenant from an ALONE apartment sharing");
        }
        if (tenant.getTenantType() != TenantType.JOIN) {
            throw new IllegalStateException("Only JOIN tenants can be dissociated");
        }
        if (StringUtils.isBlank(tenant.getEmail())) {
            throw new IllegalStateException("The tenant must have an email to be dissociated");
        }

        List<Tenant> remainingTenantsSnapshot = oldApartmentSharing.getTenants().stream()
                .filter(t -> !t.getId().equals(tenant.getId()))
                .collect(Collectors.toCollection(ArrayList::new));

        ApartmentSharing newApartmentSharing = apartmentSharingService.createApartmentSharingFor(tenant);
        tenant.setTenantType(TenantType.CREATE);
        tenantRepository.save(tenant);

        apartmentSharingService.removeTenant(oldApartmentSharing, tenant);
        apartmentSharingLinkService.revokeAllPartnerAccessForTenant(tenant);

        tenantLogCommonService.saveTenantLog(
                TenantLog.builder()
                        .logType(LogType.ACCOUNT_DISSOCIATED)
                        .tenantId(tenant.getId())
                        .operatorId(operator.getId())
                        .creationDateTime(LocalDateTime.now())
                        .build()
        );

        var dissociatedTenantDto = tenantMapperForMail.toDto(tenant);
        TransactionalUtil.afterCommit(() -> {
            partnerCallBackService.sendCallBack(tenant, PartnerCallBackType.DISSOCIATED_ACCOUNT);
            partnerCallBackService.sendCallBack(remainingTenantsSnapshot, PartnerCallBackType.DISSOCIATED_ACCOUNT);
            mailService.sendEmailTenantDissociated(dissociatedTenantDto);
        });

        return newApartmentSharing.getId();
    }

    @Transactional
    public void regroupTenant(Tenant tenant, ApartmentSharing apartmentSharing, ApplicationType newApplicationType) {
        if (tenant.getStatus() == TenantFileStatus.COMPLETED || apartmentSharing.getStatus() == TenantFileStatus.COMPLETED) {
            throw new IllegalStateException("Cannot regroup a COMPLETED dossier: ask the tenant to request a validation first");
        }
        ApartmentSharing apartmentToDelete = tenant.getApartmentSharing();

        //Associating the tenant to the new apartment and disassociating the tenant from the current apartment
        apartmentSharing.getTenants().add(tenant);
        apartmentToDelete.getTenants().remove(tenant);

        if (apartmentSharing.getApplicationType() != ApplicationType.GROUP) {
            apartmentSharing.setApplicationType(newApplicationType);
        }
        apartmentSharingRepository.save(apartmentSharing);

        tenant.setTenantType(TenantType.JOIN);
        tenant.setApartmentSharing(apartmentSharing);
        // The opt-in choice only makes sense for an ALONE application
        tenant.setValidationRequested(null);
        // Regroup = definitive lottery exit
        lotteryTicketService.cancelActiveTicket(tenant);
        tenantRepository.save(tenant);

        apartmentSharingRepository.delete(apartmentToDelete);

        // invalidates the full pdf to make sure a new version can be lazy generated with both tenants
        apartmentSharingService.resetDossierPdfGenerated(apartmentSharing);
    }

    // Rollback action for the COMPLETED opt-in MVP: sends every COMPLETED dossier back
    // to the operator queue.
    // TODO(completed-optin-rollout-100): remove together with the feature flag check
    //  (CompletedEligibilityServiceImpl) and the BO rollback endpoint
    @Transactional(propagation = Propagation.NEVER)
    public int switchCompletedDossiersBackToProcessing() {
        FeatureFlag featureFlag = featureFlagService.getFeatureFlag(OperatorReviewPolicy.COMPLETED_OPTIN_FEATURE_FLAG);
        if (featureFlag.isActive() && featureFlag.getRolloutPct() > 0) {
            throw new IllegalStateException("Full rollback only: deactivate the feature flag or set its rollout to 0% first");
        }
        List<Tenant> completedTenants = tenantRepository.findAllByStatus(TenantFileStatus.COMPLETED);
        int switchedCount = 0;
        for (Tenant tenant : completedTenants) {
            try {
                // No partner context on rollback: the switch is logged but no mail is sent
                completedDossierService.switchBackToProcessing(tenant, null);
                switchedCount++;
            } catch (Exception e) {
                log.error("Rollback: failed to switch COMPLETED tenant {} back to TO_PROCESS", tenant.getId(), e);
            }
        }
        return switchedCount;
    }

    @Transactional
    public Tenant deleteDocument(Long id, User operator) {
        Document document = documentService.findDocumentById(id);
        Tenant tenant = documentService.deleteDocument(id);
        detachDocumentFromOwner(document);
        tenantLogService.addDeleteDocumentLog(tenant.getId(), operator.getId(), document);
        apartmentSharingService.resetDossierPdfGenerated(tenant.getApartmentSharing());
        updateTenantStatus(tenant, operator);
        return tenant;
    }

    // Keep the in-memory model consistent with the scheduled deletion: the eligibility
    // queries in updateTenantStatus trigger an auto-flush
    private void detachDocumentFromOwner(Document document) {
        List<Document> ownerDocuments;
        if (document.getGuarantor() != null) {
            ownerDocuments = document.getGuarantor().getDocuments();
        } else if (document.getTenant() != null) {
            ownerDocuments = document.getTenant().getDocuments();
        } else {
            return;
        }
        ownerDocuments.removeIf(d -> Objects.equals(d.getId(), document.getId()));
    }

    @Transactional
    public Tenant deleteFile(Long fileId, User operator) {
        File file = sharedFileRepository.findById(fileId)
                .orElseThrow(() -> new NotFoundException("File " + fileId + " not found"));
        Document document = file.getDocument();
        if (document == null) {
            throw new NotFoundException("Document for file " + fileId + " not found");
        }
        Tenant tenant = document.getGuarantor() == null ? document.getTenant() : document.getGuarantor().getTenant();

        tenantLogService.addDeleteFileLog(tenant.getId(), operator.getId(), file);

        document.getFiles().remove(file);
        file.setDocument(null);
        sharedFileRepository.delete(file);

        // A PROFESSIONAL / STUDENT document may hold the MESR statement alone. It stays, and its PDF is rebuilt.
        if (document.getFiles().isEmpty() && !dasStudentStatusRepository.existsByDocumentId(document.getId())) {
            documentService.deleteDocument(document.getId());
            detachDocumentFromOwner(document);
            tenantLogService.addDeleteDocumentLog(tenant.getId(), operator.getId(), document);
        } else {
            document.setDocumentStatus(DocumentStatus.TO_PROCESS);
            documentRepository.save(document);
            documentService.regeneratePdf(document);
        }

        apartmentSharingService.resetDossierPdfGenerated(tenant.getApartmentSharing());
        updateTenantStatus(tenant, operator);
        return tenant;
    }

    @Transactional
    public Tenant changeDocumentStatus(Long id, MessageDTO messageDTO, User operator) {
        Tenant tenant = documentService.changeStatusOfDocument(id, messageDTO);
        apartmentSharingService.resetDossierPdfGenerated(tenant.getApartmentSharing());
        updateTenantStatus(tenant, operator);
        return tenant;
    }

    @Transactional
    public Tenant deleteGuarantor(Long guarantorId, User operator) {
        Guarantor guarantor = guarantorRepository.findById(guarantorId).orElseThrow(() -> new GuarantorNotFoundException(guarantorId));
        Tenant tenant = guarantor.getTenant();
        tenant.getGuarantors().remove(guarantor);
        guarantorRepository.deleteById(guarantorId);
        apartmentSharingService.resetDossierPdfGenerated(tenant.getApartmentSharing());

        updateTenantStatus(tenant, operator);
        return tenant;
    }

    /**
     * Trouve le prochain tenant de la meme dossier COUPLE (apartment sharing) en statut TO_PROCESS
     * pour router les locataires d'un meme dossier COUPLE vers le même opérateur
     */
    public Optional<Tenant> findNextTenantInCouple(Long currentTenantId) {
        Tenant currentTenant = find(currentTenantId);
        if (currentTenant == null) {
            return Optional.empty();
        }

        ApartmentSharing apartmentSharing = currentTenant.getApartmentSharing();
        if (apartmentSharing == null) {
            return Optional.empty();
        }

        if (apartmentSharing.getApplicationType() != ApplicationType.COUPLE) {
            return Optional.empty();
        }

        List<Tenant> allTenants = tenantRepository.findAllByApartmentSharingId(
                currentTenant.getApartmentSharing().getId());

        return allTenants.stream()
                .filter(tenant -> !tenant.getId().equals(currentTenantId))
                .filter(tenant -> tenant.getStatus() == TenantFileStatus.TO_PROCESS)
                .filter(tenant -> !Boolean.TRUE.equals(tenant.getReadyForAutoValidation()))
                .findFirst();
    }
}
