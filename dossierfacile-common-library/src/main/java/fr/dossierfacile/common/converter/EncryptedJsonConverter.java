package fr.dossierfacile.common.converter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.dossierfacile.common.exceptions.ParsingException;
import fr.dossierfacile.common.utils.MapperUtil;
import jakarta.persistence.AttributeConverter;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Serializes an attribute as JSON and stores it AES/GCM encrypted as {@code <keyId>:<iv base64>:<ciphertext base64>}.
 * The key id names the key the row was written with. The converter knows a single key and refuses a row written
 * with another id.
 * <p>
 * Subclasses name the key property. Spring injects it, unit tests may set it as a System property, and the
 * environment variable is the last resort.
 */
public abstract class EncryptedJsonConverter<T> implements AttributeConverter<T, String> {

    private static final ObjectMapper OBJECT_MAPPER = MapperUtil.newObjectMapper();
    private static final String CIPHER_ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int IV_LENGTH_BYTES = 12;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final Class<T> type;
    private final String keyId;
    private final String propertyName;
    private final String envName;

    private volatile SecretKey cachedKey;

    protected EncryptedJsonConverter(Class<T> type, String keyId, String propertyName, String envName) {
        this.type = type;
        this.keyId = keyId;
        this.propertyName = propertyName;
        this.envName = envName;
    }

    /** The key Spring injected from {@code propertyName}, or null when the property is empty. */
    protected abstract String injectedKey();

    @Override
    public String convertToDatabaseColumn(T attribute) {
        if (attribute == null) {
            return null;
        }
        try {
            return encrypt(OBJECT_MAPPER.writeValueAsString(attribute));
        } catch (JsonProcessingException e) {
            throw new ParsingException("Failed to serialize " + type.getSimpleName(), e);
        }
    }

    @Override
    public T convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.readValue(decrypt(dbData), type);
        } catch (Exception e) {
            throw new ParsingException("Failed to deserialize " + type.getSimpleName(), e);
        }
    }

    private String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            SECURE_RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, getSecretKey(), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            return keyId + ":" + Base64.getEncoder().encodeToString(iv)
                    + ":" + Base64.getEncoder().encodeToString(ciphertext);
        } catch (GeneralSecurityException e) {
            throw new ParsingException("Failed to encrypt " + type.getSimpleName(), e);
        }
    }

    private String decrypt(String encrypted) {
        String[] parts = encrypted.split(":", 3);
        if (parts.length != 3 || !keyId.equals(parts[0])) {
            throw new IllegalArgumentException("Unsupported encrypted payload format");
        }
        try {
            byte[] iv = Base64.getDecoder().decode(parts[1]);
            byte[] ciphertext = Base64.getDecoder().decode(parts[2]);

            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            throw new ParsingException("Failed to decrypt " + type.getSimpleName(), e);
        }
    }

    private SecretKey getSecretKey() {
        SecretKey localKey = cachedKey;
        if (localKey != null) {
            return localKey;
        }
        synchronized (this) {
            if (cachedKey == null) {
                cachedKey = loadSecretKey();
            }
            return cachedKey;
        }
    }

    private SecretKey loadSecretKey() {
        String keyValue = injectedKey();
        if (keyValue == null || keyValue.isBlank()) {
            keyValue = System.getProperty(propertyName);
        }
        if (keyValue == null || keyValue.isBlank()) {
            keyValue = System.getenv(envName);
        }
        if (keyValue == null || keyValue.isBlank()) {
            throw new IllegalStateException("Missing encryption key " + propertyName + " (env " + envName + ")");
        }

        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(keyValue);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Encryption key " + propertyName + " must be base64", e);
        }
        if (keyBytes.length != 16 && keyBytes.length != 24 && keyBytes.length != 32) {
            throw new IllegalStateException("Invalid AES key length for " + propertyName + ": " + keyBytes.length + " bytes");
        }
        return new SecretKeySpec(keyBytes, "AES");
    }
}
