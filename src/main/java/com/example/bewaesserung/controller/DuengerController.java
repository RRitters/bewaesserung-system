package com.example.bewaesserung.controller;

import com.example.bewaesserung.dto.*;
import com.example.bewaesserung.service.DuengerService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/duenger")
public class DuengerController {

    private final DuengerService duengerService;

    public DuengerController(DuengerService duengerService) {
        this.duengerService = duengerService;
    }

    @GetMapping("/mittel")
    public List<DuengerMittelDto> getMittel() {
        return duengerService.getAktiveMittel();
    }

    @GetMapping("/tagesplan")
    public DuengerTagesplanDto getTagesplan(@RequestParam Long duengerId) {
        return duengerService.erstelleTagesplan(duengerId);
    }

    @PostMapping("/quittieren")
    public DuengerQuittierenResponse quittieren(@RequestBody DuengerQuittierenRequest req) {
        return duengerService.quittieren(req);
    }
}