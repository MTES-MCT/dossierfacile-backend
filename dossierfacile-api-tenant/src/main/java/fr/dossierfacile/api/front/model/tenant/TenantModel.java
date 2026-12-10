package fr.dossierfacile.api.front.model.tenant;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.dossierfacile.common.enums.LotteryPublicStatus;
import fr.dossierfacile.common.enums.TenantFileStatus;
import fr.dossierfacile.common.enums.TenantOwnerType;
import fr.dossierfacile.common.enums.TenantType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TenantModel {
    private Long id;
    private String firstName;
    private String lastName;
    private String preferredName;
    private TenantOwnerType ownerType;
    private String beneficiaryEmail;
    private String zipCode;
    private Boolean abroad;
    private String email;
    private TenantType tenantType;
    private TenantFileStatus status;
    // Explicit answer to the opt-in question: null (absent) = never answered
    private Boolean validationRequested;
    // Whether the opt-in question must be displayed (primitive: always serialized)
    private boolean optInEligible;
    /** The tenant can fetch their student status from the MESR (see DasStudentStatusEligibility). Never shown to partners. */
    private boolean dasStudentStatusEligible;
    // Verification lottery state;
    private LotteryPublicStatus lotteryStatus;
    // Only set with lotteryStatus COOLDOWN: date from which a new application is allowed
    private LocalDate nextEligibleDate;
    private boolean honorDeclaration;
    private LocalDateTime lastUpdateDate;
    private String clarification;
    private ApartmentSharingModel apartmentSharing;
    private List<DocumentModel> documents;
    private List<GuarantorModel> guarantors;
    private boolean franceConnect;
    private String warningMessage;
    private FranceConnectIdentity franceConnectIdentity;
}
