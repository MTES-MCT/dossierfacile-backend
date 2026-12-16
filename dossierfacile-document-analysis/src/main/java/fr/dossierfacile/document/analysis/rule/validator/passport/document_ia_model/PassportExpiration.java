package fr.dossierfacile.document.analysis.rule.validator.passport.document_ia_model;

import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAField;
import fr.dossierfacile.document.analysis.rule.validator.document_ia.mapper.DocumentIAModel;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Setter
@NoArgsConstructor
@DocumentIAModel(documentCategory = DocumentCategory.IDENTIFICATION, documentSubCategory = DocumentSubCategory.FRENCH_PASSPORT)
public class PassportExpiration {

    @DocumentIAField(extractionName = "date_expiration")
    public LocalDate expirationDate;
}
