package fr.dossierfacile.common.repository;

import fr.dossierfacile.common.entity.DasStudentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface DasStudentStatusRepository extends JpaRepository<DasStudentStatus, Long> {

    /** The clear columns shown to the tenant, read without decrypting the data. */
    interface Summary {
        LocalDateTime getRetrievedAt();

        int getAdmissionCount();
    }

    Optional<DasStudentStatus> findByDocumentId(Long documentId);

    @Query("select s.retrievedAt as retrievedAt, s.admissionCount as admissionCount from DasStudentStatus s where s.document.id = :documentId")
    Optional<Summary> findSummaryByDocumentId(@Param("documentId") Long documentId);

    boolean existsByDocumentId(Long documentId);

    void deleteByDocumentId(Long documentId);
}
