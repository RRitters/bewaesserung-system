package com.example.bewaesserung.service;

import com.example.bewaesserung.dto.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

@Service
public class DuengerService {

    public List<DuengerMittelDto> getAktiveMittel() {
        // TODO: Aus Repository/DB laden; Start-Einträge sichern sofortiges Laden in mobil.html
        return List.of(
                new DuengerMittelDto(1L, "XYZ", "Dünger XYZ", "Tablette"),
                new DuengerMittelDto(2L, "ZYX", "Dünger ZYX", "g"),
                new DuengerMittelDto(3L, "LIQ", "Flüssigdünger", "Liter")
        );
    }

    public DuengerTagesplanDto erstelleTagesplan(Long duengerId) {
        DuengerMittelDto mittel = getAktiveMittel().stream()
                .filter(m -> m.id().equals(duengerId))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Düngemittel nicht gefunden: " + duengerId));

        List<DuengerPlatzEintragDto> plaetze = new ArrayList<>();
        List<DuengerReiheDto> reihen = new ArrayList<>();

        for (int r = 1; r <= 11; r++) {
            List<DuengerPlatzEintragDto> inReihe = new ArrayList<>();
            for (int p = 1; p <= 7; p++) {
                // Platz-ID-Schema ggf. an eure PLATZ-Tabelle anpassen
                long platzId = (r - 1L) * 7L + p;
                BigDecimal menge = BigDecimal.ONE; // später aus Vorgabe + 7-in-1-Messwerten berechnen
                DuengerPlatzEintragDto eintrag = new DuengerPlatzEintragDto(
                        platzId, r, p, "Reihe " + r + " - Platz " + p,
                        menge, mittel.einheit(), "Standardvorgabe", "OFFEN"
                );
                plaetze.add(eintrag);
                inReihe.add(eintrag);
            }
            BigDecimal first = inReihe.get(0).empfohleneMenge();
            boolean gleich = inReihe.stream().allMatch(x -> x.empfohleneMenge().compareTo(first) == 0);
            BigDecimal min = inReihe.stream().map(DuengerPlatzEintragDto::empfohleneMenge).min(BigDecimal::compareTo).orElse(first);
            BigDecimal max = inReihe.stream().map(DuengerPlatzEintragDto::empfohleneMenge).max(BigDecimal::compareTo).orElse(first);
            int erledigt = (int) inReihe.stream().filter(x -> "ERLEDIGT".equals(x.status())).count();

            reihen.add(new DuengerReiheDto(
                    r, gleich, gleich ? first : null, min, max,
                    mittel.einheit(), erledigt, erledigt == inReihe.size()
            ));
        }

        BigDecimal ersteMenge = plaetze.get(0).empfohleneMenge();
        boolean alleReihenGleich = plaetze.stream().allMatch(x -> x.empfohleneMenge().compareTo(ersteMenge) == 0);

        return new DuengerTagesplanDto(
                mittel.id(), mittel.name(), mittel.einheit(),
                alleReihenGleich, alleReihenGleich ? ersteMenge : null,
                plaetze, reihen
        );
    }

    public DuengerQuittierenResponse quittieren(DuengerQuittierenRequest req) {
        String scope = req.scope() == null ? "PLATZ" : req.scope().toUpperCase(Locale.ROOT);
        int count = switch (scope) {
            case "ALLE" -> 77;
            case "REIHE" -> 7;
            default -> 1;
        };
        // TODO: In DUENGER_PROTOKOLL / Repository persistieren und erledigt-Zustand zurückgeben
        return new DuengerQuittierenResponse(count, scope);
    }
}