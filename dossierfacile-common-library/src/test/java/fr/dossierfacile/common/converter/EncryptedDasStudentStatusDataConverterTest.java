package fr.dossierfacile.common.converter;

import fr.dossierfacile.common.exceptions.ParsingException;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EncryptedDasStudentStatusDataConverterTest {

    private final EncryptedDasStudentStatusDataConverter converter = new EncryptedDasStudentStatusDataConverter();

    @BeforeEach
    void setUp() {
        byte[] keyBytes = "fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.UTF_8);
        System.setProperty(DasEncryptionKey.PROP_KEY_NAME, Base64.getEncoder().encodeToString(keyBytes));
    }

    @AfterEach
    void tearDown() {
        System.clearProperty(DasEncryptionKey.PROP_KEY_NAME);
    }

    @Test
    void encryptsTheStatementUnderTheDasKeyAndReadsItBack() {
        DasStudentStatusData input = new DasStudentStatusData(
                new DasStudentStatusData.Identity("Martin", "Jacques", "2004-01-01"),
                List.of(new DasStudentStatusData.Admission("2024-10-01", "2025-08-31", true, "RF1", "formation initiale",
                        "75056", "0751717J", "Université Paris Cité"),
                        new DasStudentStatusData.Admission("2025-09-01", null, null, null, null, null, null, null)));

        String encrypted1 = converter.convertToDatabaseColumn(input);
        String encrypted2 = converter.convertToDatabaseColumn(input);

        assertThat(encrypted1).startsWith("das-k1:").doesNotContain("Martin").doesNotContain("Paris");
        assertThat(encrypted2).startsWith("das-k1:").isNotEqualTo(encrypted1);
        assertThat(converter.convertToEntityAttribute(encrypted1)).isEqualTo(input);
        assertThat(converter.convertToEntityAttribute(encrypted2)).isEqualTo(input);
    }

    @Test
    void nullAndBlankMapToNull() {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
        assertThat(converter.convertToEntityAttribute(" ")).isNull();
    }

    // A Document IA row must not decrypt with the DAS converter, even with the same key
    @Test
    void rejectsAnotherKeyPrefix() {
        assertThatThrownBy(() -> converter.convertToEntityAttribute("v1:AAAAAAAAAAAAAAAA:AAAA"))
                .isInstanceOf(ParsingException.class);
    }
}
