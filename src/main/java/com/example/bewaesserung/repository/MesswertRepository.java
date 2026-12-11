package com.example.bewaesserung.repository;

import com.example.bewaesserung.model.Messwert;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface MesswertRepository extends JpaRepository<Messwert, Long> {

    // Den allerletzten Messwert für einen bestimmten Platz holen (für die Steuerung)
    Optional<Messwert> findFirstByPlatzIdOrderByGemessenAmDesc(Long platzId);

    // Die letzten N Messwerte für einen Platz holen (z.B. für Trend / gleitenden Mittelwert)
    List<Messwert> findTop5ByPlatzIdOrderByGemessenAmDesc(Long platzId);

    // Jeweils den neuesten Messwert für mehrere Plätze auf einmal holen (Oracle-kompatibel)
    @Query(value = """
            SELECT *
            FROM (
                SELECT m.*,
                       ROW_NUMBER() OVER (
                           PARTITION BY m.PLATZ_ID
                           ORDER BY m.GEMESSEN_AM DESC NULLS LAST, m.ID DESC
                       ) AS rn
                FROM MESSWERTE m
                WHERE m.PLATZ_ID IN (:platzIds)
            )
            WHERE rn = 1
            """, nativeQuery = true)
    List<Messwert> findLatestByPlatzIds(@Param("platzIds") Collection<Long> platzIds);
}