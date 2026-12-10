package fr.dossierfacile.common.converter;

/**
 * The key shared by every "dossier à la source" column (student status today, tax notice later).
 */
public final class DasEncryptionKey {

    public static final String PROP_KEY_NAME = "dossierfacile.das.encryption.key";
    public static final String ENV_KEY_NAME = "DOSSIERFACILE_DAS_ENCRYPTION_KEY";
    /**
     * Prefix of every DAS ciphertext. {@link EncryptedJsonConverter} refuses a row with another prefix, so changing
     * this value makes the rows already stored unreadable. To rotate the key, first make the converter read both
     * keys, then encrypt the stored rows again.
     */
    public static final String KEY_ID = "das-k1";

    private DasEncryptionKey() {}
}
