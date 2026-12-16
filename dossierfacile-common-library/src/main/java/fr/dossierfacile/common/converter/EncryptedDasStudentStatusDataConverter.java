package fr.dossierfacile.common.converter;

import fr.dossierfacile.common.model.das.DasStudentStatusData;
import jakarta.persistence.Converter;
import org.springframework.beans.factory.annotation.Value;

/** Student status data, encrypted with the {@link DasEncryptionKey DAS key}. */
@Converter
public class EncryptedDasStudentStatusDataConverter extends EncryptedJsonConverter<DasStudentStatusData> {

    @Value("${" + DasEncryptionKey.PROP_KEY_NAME + ":}")
    private String encryptionKey;

    public EncryptedDasStudentStatusDataConverter() {
        super(DasStudentStatusData.class, DasEncryptionKey.KEY_ID, DasEncryptionKey.PROP_KEY_NAME, DasEncryptionKey.ENV_KEY_NAME);
    }

    @Override
    protected String injectedKey() {
        return encryptionKey;
    }
}
