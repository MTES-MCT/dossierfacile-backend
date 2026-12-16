package fr.dossierfacile.common.converter;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Converter;
import org.springframework.beans.factory.annotation.Value;

/** A "dossier à la source" API response kept as received, encrypted with the {@link DasEncryptionKey DAS key}. */
@Converter
public class EncryptedDasRawResponseConverter extends EncryptedJsonConverter<JsonNode> {

    @Value("${" + DasEncryptionKey.PROP_KEY_NAME + ":}")
    private String encryptionKey;

    public EncryptedDasRawResponseConverter() {
        super(JsonNode.class, DasEncryptionKey.KEY_ID, DasEncryptionKey.PROP_KEY_NAME, DasEncryptionKey.ENV_KEY_NAME);
    }

    @Override
    protected String injectedKey() {
        return encryptionKey;
    }
}
