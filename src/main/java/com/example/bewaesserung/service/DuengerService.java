package com.example.bewaesserung.service;

import com.example.bewaesserung.dto.*;
import com.example.bewaesserung.model.Messwert;
import com.example.bewaesserung.model.Platz;
import com.example.bewaesserung.repository.MesswertRepository;
import com.example.bewaesserung.repository.PlatzRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DuengerService {

    public static final String DEFAULT_LOCATION = "Durian Area";

    private final PlatzRepository platzRepository;
    private final MesswertRepository messwertRepository;

    public DuengerService(PlatzRepository platzRepository, MesswertRepository messwertRepository) {
        this.platzRepository = platzRepository;
        this.messwertRepository = messwertRepository;
    }

    public record PlatzPosition(int column, long platzId) {}

    public Map<Integer, List<PlatzPosition>> getReihenUndPlaetzeByLocation(String location) {
        String zielLocation = (location == null || location.isBlank()) ? DEFAULT_LOCATION : location.trim();

        return getAktivePlaetzeByLocation(zielLocation).stream()
                .collect(Collectors.groupingBy(
                        Platz::getRow,
                        TreeMap::new,
                        Collectors.mapping(
                                p -> new PlatzPosition(p.getColumn(), p.getId()),
                                Collectors.toList()
                        )
                ));
    }

    public List<DuengerMittelDto> getAktiveMittel() {
        // TODO: Aus Repository/DB laden; Start-Einträge sichern sofortiges Laden in mobil.html
        return List.of(
                new DuengerMittelDto(1L, "XYZ", "Dünger XYZ", "Tablette"),
                new DuengerMittelDto(2L, "ZYX", "Dünger ZYX", "g"),
                new DuengerMittelDto(3L, "LIQ", "Flüssigdünger", "Liter")
        );
    }

    public DuengerTagesplanDto erstelleTagesplan(Long duengerId) {
        return erstelleTagesplan(duengerId, DEFAULT_LOCATION);
    }

    public DuengerTagesplanDto erstelleTagesplan(Long duengerId, String location) {
        DuengerMittelDto mittel = getAktiveMittel().stream()
                .filter(m -> m.id().equals(duengerId))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Düngemittel nicht gefunden: " + duengerId));

        String zielLocation = (location == null || location.isBlank()) ? DEFAULT_LOCATION : location.trim();
        List<Platz> aktivePlaetze = getAktivePlaetzeByLocation(zielLocation);
        if (aktivePlaetze.isEmpty()) {
            return new DuengerTagesplanDto(
                    mittel.id(), mittel.name(), mittel.einheit(),
                    true, BigDecimal.ZERO, List.of(), List.of()
            );
        }

        Map<Long, Platz> platzById = aktivePlaetze.stream()
                .collect(Collectors.toMap(Platz::getId, Function.identity(), (a, b) -> a));

        Map<Integer, List<PlatzPosition>> struktur = getReihenUndPlaetzeByLocation(zielLocation);

        List<Long> platzIds = struktur.values().stream()
                .flatMap(List::stream)
                .map(PlatzPosition::platzId)
                .toList();

        Map<Long, Messwert> neuesteMesswerte = messwertRepository.findLatestByPlatzIds(platzIds)
                .stream()
                .collect(Collectors.toMap(Messwert::getPlatzId, Function.identity(), (a, b) -> a));

        List<DuengerPlatzEintragDto> plaetze = new ArrayList<>();
        List<DuengerReiheDto> reihen = new ArrayList<>();

        for (Map.Entry<Integer, List<PlatzPosition>> entry : struktur.entrySet()) {
            int rowNr = entry.getKey();
            List<DuengerPlatzEintragDto> inReihe = new ArrayList<>();

            for (PlatzPosition pos : entry.getValue()) {
                Platz platz = platzById.get(pos.platzId());
                Messwert mw = neuesteMesswerte.get(pos.platzId());
                Empfehlung berechnung = berechneEmpfehlung(mittel, mw);

                String bezeichnung = (platz != null && platz.getName() != null && !platz.getName().isBlank())
                        ? platz.getName()
                        : zielLocation + " - Reihe " + rowNr + " - Platz " + pos.column();

                DuengerPlatzEintragDto eintrag = new DuengerPlatzEintragDto(
                        pos.platzId(),
                        rowNr,
                        pos.column(),
                        bezeichnung,
                        berechnung.menge(),
                        mittel.einheit(),
                        berechnung.grund(),
                        "OFFEN",
                        mw != null ? mw.getFeuchte35cm() : null,
                        mw != null ? mw.getTemp35cm() : null,
                        mw != null ? mw.getEcWert() : null,
                        mw != null ? mw.getPhWert() : null,
                        mw != null ? mw.getStickstoff() : null,
                        mw != null ? mw.getPhosphor() : null,
                        mw != null ? mw.getKalium() : null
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
                    rowNr, gleich, gleich ? first : null, min, max,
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
        Map<Integer, List<PlatzPosition>> struktur = getReihenUndPlaetzeByLocation(DEFAULT_LOCATION);

        int count = switch (scope) {
            case "ALLE" -> struktur.values().stream().mapToInt(List::size).sum();
            case "REIHE" -> {
                Integer reiheNr = extractReihe(req);
                yield reiheNr != null && struktur.containsKey(reiheNr)
                        ? struktur.get(reiheNr).size()
                        : struktur.values().stream().findFirst().map(List::size).orElse(0);
            }
            default -> 1;
        };

        // TODO: In DUENGER_PROTOKOLL / Repository persistieren und erledigt-Zustand zurückgeben
        return new DuengerQuittierenResponse(count, scope);
    }

    private List<Platz> getAktivePlaetzeByLocation(String location) {
        return platzRepository.findByLocationOrderByRowAscColumnAsc(location).stream()
                .filter(p -> p.getRow() != null && p.getColumn() != null)
                .filter(p -> p.getAnzahlBaeume() > 0)
                .toList();
    }

    private Integer extractReihe(DuengerQuittierenRequest req) {
        // Falls dein Request-Record ein Feld wie reihe() / row() hat, hier auslesen; sonst null
        return null;
    }

    private Empfehlung berechneEmpfehlung(DuengerMittelDto mittel, Messwert mw) {
        if (mw == null) {
            return new Empfehlung(basisMenge(mittel), "Standardvorgabe (kein Messwert)");
        }

        double faktor = 1.0;
        List<String> gruende = new ArrayList<>();

        if (mw.getStickstoff() != null) {
            if (mw.getStickstoff() < 35.0) {
                faktor += 0.25;
                gruende.add("N niedrig (" + mw.getStickstoff() + ")");
            } else if (mw.getStickstoff() > 60.0) {
                faktor -= 0.25;
                gruende.add("N hoch (" + mw.getStickstoff() + ")");
            }
        }

        if (mw.getKalium() != null && mw.getKalium() < 45.0) {
            faktor += 0.15;
            gruende.add("K niedrig (" + mw.getKalium() + ")");
        }

        if (mw.getPhWert() != null && (mw.getPhWert() < 5.5 || mw.getPhWert() > 7.2)) {
            faktor *= 0.8;
            gruende.add("pH " + mw.getPhWert() + " prüfen");
        }

        Double feuchte = mw.getFeuchte35cm() != null ? mw.getFeuchte35cm() : mw.getFeuchte10cm();
        if (feuchte != null && feuchte < 20.0) {
            faktor *= 0.85;
            gruende.add("Boden trocken (" + feuchte + "%)");
        }

        faktor = Math.max(0.5, Math.min(1.5, faktor));

        BigDecimal menge = basisMenge(mittel)
                .multiply(BigDecimal.valueOf(faktor))
                .setScale(2, RoundingMode.HALF_UP);

        if ("Tablette".equalsIgnoreCase(mittel.einheit())) {
            // Auf halbe Tabletten (0.5) abrunden, damit z. B. 0.85 -> 0.5 ergibt (Minimum 0.5)
            BigDecimal halbeSchritte = menge.multiply(BigDecimal.valueOf(2))
                    .setScale(0, RoundingMode.FLOOR);
            menge = halbeSchritte
                    .divide(BigDecimal.valueOf(2), 1, RoundingMode.HALF_UP)
                    .max(BigDecimal.valueOf(0.5));
        }

        String grundText = gruende.isEmpty()
                ? "7-in-1 im Normbereich"
                : "7-in-1: " + String.join(", ", gruende);

        return new Empfehlung(menge, grundText);
    }

    private BigDecimal basisMenge(DuengerMittelDto mittel) {
        return "Tablette".equalsIgnoreCase(mittel.einheit())
                ? BigDecimal.ONE
                : BigDecimal.valueOf(10);
    }

    private record Empfehlung(BigDecimal menge, String grund) {}
}