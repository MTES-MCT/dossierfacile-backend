package fr.dossierfacile.document.analysis;

import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.Guarantor;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.enums.TypeGuarantor;
import fr.dossierfacile.common.service.interfaces.FeatureFlagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentIAConfigTest {

    @Mock
    private FeatureFlagService featureFlagService;

    @InjectMocks
    private DocumentIAConfig documentIAConfig;

    private static final long TENANT_ID = 123L;

    @ParameterizedTest
    @EnumSource(value = DocumentSubCategory.class, names = {"CDI", "CDD", "ALTERNATION", "INTERNSHIP", "INTERMITTENT"})
    void should_send_for_analysis_when_professional_feature_flag_is_enabled(DocumentSubCategory subCategory) {
        Document document = Document.builder().documentSubCategory(subCategory).build();
        when(featureFlagService.isFeatureEnabledForUser(TENANT_ID, "document-ia-professional-analysis")).thenReturn(true);

        boolean result = documentIAConfig.hasToSendFileForAnalysis(document, TENANT_ID);

        assertThat(result).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = DocumentSubCategory.class, names = {"CDI", "CDD", "ALTERNATION", "INTERNSHIP", "INTERMITTENT"})
    void should_not_send_for_analysis_when_professional_feature_flag_is_disabled(DocumentSubCategory subCategory) {
        Document document = Document.builder().documentSubCategory(subCategory).build();
        when(featureFlagService.isFeatureEnabledForUser(TENANT_ID, "document-ia-professional-analysis")).thenReturn(false);

        boolean result = documentIAConfig.hasToSendFileForAnalysis(document, TENANT_ID);

        assertThat(result).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = DocumentSubCategory.class, names = {"CDI", "CDD", "ALTERNATION", "INTERNSHIP", "INTERMITTENT", "MY_NAME"})
    void should_return_barcode_workflow_for_professional_and_tax_documents(DocumentSubCategory subCategory) {
        Document document = Document.builder().documentSubCategory(subCategory).build();

        DocumentIAConfig.WorkflowConfig workflowConfig = documentIAConfig.getWorkflowConfig(document);

        assertThat(workflowConfig.getWorkflowId()).isEqualTo("document-barcode-extraction-v2");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void should_follow_identity_card_feature_flag_for_tenant(boolean enabled) {
        Document document = Document.builder()
                .documentSubCategory(DocumentSubCategory.FRENCH_IDENTITY_CARD)
                .tenant(new Tenant())
                .build();
        when(featureFlagService.isFeatureEnabledForUser(TENANT_ID, "document-ia-identity-card-analysis")).thenReturn(enabled);

        assertThat(documentIAConfig.hasToSendFileForAnalysis(document, TENANT_ID)).isEqualTo(enabled);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void should_follow_identity_card_feature_flag_for_natural_person_guarantor(boolean enabled) {
        Document document = identityCardOfGuarantor(TypeGuarantor.NATURAL_PERSON);
        when(featureFlagService.isFeatureEnabledForUser(TENANT_ID, "document-ia-identity-card-analysis")).thenReturn(enabled);

        assertThat(documentIAConfig.hasToSendFileForAnalysis(document, TENANT_ID)).isEqualTo(enabled);
    }

    @Test
    void should_not_send_identity_card_of_legal_person_representative() {
        Document document = identityCardOfGuarantor(TypeGuarantor.LEGAL_PERSON);

        assertThat(documentIAConfig.hasToSendFileForAnalysis(document, TENANT_ID)).isFalse();
        // Checking the flag would assign the user to the rollout
        verifyNoInteractions(featureFlagService);
    }

    @ParameterizedTest
    @EnumSource(value = DocumentSubCategory.class, names = {"FRENCH_PASSPORT", "FRENCH_RESIDENCE_PERMIT", "DRIVERS_LICENSE"})
    void should_not_send_other_identity_documents(DocumentSubCategory subCategory) {
        Document document = Document.builder().documentSubCategory(subCategory).build();

        assertThat(documentIAConfig.hasToSendFileForAnalysis(document, TENANT_ID)).isFalse();
        verifyNoInteractions(featureFlagService);
    }

    private static Document identityCardOfGuarantor(TypeGuarantor typeGuarantor) {
        return Document.builder()
                .documentSubCategory(DocumentSubCategory.FRENCH_IDENTITY_CARD)
                .guarantor(Guarantor.builder().typeGuarantor(typeGuarantor).build())
                .build();
    }
}
