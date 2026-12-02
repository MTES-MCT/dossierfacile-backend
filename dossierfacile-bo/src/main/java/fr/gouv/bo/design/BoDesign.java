package fr.gouv.bo.design;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.Optional;

@Getter
@RequiredArgsConstructor
public enum BoDesign {
    PAPIER("papier", "Papier"),
    BENTO("bento", "Bento"),
    VERRE("verre", "Verre"),
    CALME("calme", "Calme"),
    DSFR("dsfr", "DSFR");

    private final String key;
    private final String label;

    public static Optional<BoDesign> fromKey(String key) {
        return Arrays.stream(values())
                .filter(design -> design.key.equals(key))
                .findFirst();
    }
}
