package fr.dossierfacile.common.converter;

import fr.dossierfacile.common.model.document_ia.ResultModel;
import jakarta.persistence.Converter;
import org.springframework.beans.factory.annotation.Value;

/** Document IA results, encrypted with the Document IA key. Rows written before the refactoring keep the {@code v1:} prefix. */
@Converter(autoApply = true)
public class EncryptedResultModelConverter extends EncryptedJsonConverter<ResultModel> {

    static final String PROP_KEY_NAME = "dossierfacile.document.ia.result.encryption.key";
    static final String ENV_KEY_NAME = "DOSSIERFACILE_DOCUMENT_IA_RESULT_ENCRYPTION_KEY";

    @Value("${dossierfacile.document.ia.result.encryption.key}")
    private String encryptionKey;

    public EncryptedResultModelConverter() {
        super(ResultModel.class, "v1", PROP_KEY_NAME, ENV_KEY_NAME);
    }

    @Override
    protected String injectedKey() {
        return encryptionKey;
    }
}
