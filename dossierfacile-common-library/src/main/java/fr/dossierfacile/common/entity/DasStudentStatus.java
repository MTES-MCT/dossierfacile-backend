package fr.dossierfacile.common.entity;

import com.fasterxml.jackson.databind.JsonNode;
import fr.dossierfacile.common.converter.EncryptedDasRawResponseConverter;
import fr.dossierfacile.common.converter.EncryptedDasStudentStatusDataConverter;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * Student status fetched from the MESR for a PROFESSIONAL / STUDENT document ("dossier à la source").
 * The row is deleted with its document (database cascade) and when the tenant removes the statement.
 * {@link Document} has no mapping back to this entity. Look it up through {@code DasStudentStatusRepository}.
 */
@Getter
@Setter
@Builder
@Entity
@Table(name = "das_student_status")
@AllArgsConstructor
@NoArgsConstructor
public class DasStudentStatus implements Serializable {

    @Serial
    private static final long serialVersionUID = 7021486713402539120L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_id", nullable = false, unique = true)
    private Document document;

    @Column(name = "retrieved_at", nullable = false)
    private LocalDateTime retrievedAt;

    /** FranceConnect scopes carried by the token used for the call, as a space separated list. */
    @Column(name = "fc_scope")
    private String fcScope;

    @Column(name = "source_url")
    private String sourceUrl;

    @Column(name = "recipient_siret")
    private String recipientSiret;

    @Column(name = "admission_count", nullable = false)
    private int admissionCount;

    @Convert(converter = EncryptedDasStudentStatusDataConverter.class)
    @Column(name = "data", columnDefinition = "text", nullable = false)
    private DasStudentStatusData data;

    /**
     * The whole API Particulier answer, kept while the feature is being tested to see what the API really sends.
     * No code reads it. The column can be dropped without touching {@link #data}.
     */
    @Convert(converter = EncryptedDasRawResponseConverter.class)
    @Column(name = "raw_response", columnDefinition = "text")
    private JsonNode rawResponse;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Override
    public String toString() {
        return "DasStudentStatus{id=" + id + ", document=" + (document != null ? document.getId() : null)
                + ", retrievedAt=" + retrievedAt + ", admissionCount=" + admissionCount + '}';
    }
}
