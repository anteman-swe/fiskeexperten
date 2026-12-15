package org.example.fiskeexperten.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.example.fiskeexperten.model.Anvandare;
import org.example.fiskeexperten.model.Fangst;
import org.example.fiskeexperten.repository.FangstRepository;
import org.example.fiskeexperten.service.AnvandarService;

import java.time.LocalDate;

/**
 * Lägger in ett demokonto med fyra exempelfångster första gången appen startar mot en tom databas
 * (så att kartan inte är tom under utveckling). Görs ingenting om kontot redan finns.
 * Lägger också in en "granne" (granne@fiskeexperten.se, samma lösenord) med fångster nära
 * demokontots, så att man ser hur andras fångster visas anonymt på kartan.
 * Avstängt som standard (fiskeexperten.demo.email och .losenord är tomma i application.properties);
 * slås på med miljövariablerna FISKEEXPERTEN_DEMO_EMAIL och FISKEEXPERTEN_DEMO_LOSENORD.
 * Varje konto skapas i en egen transaktion: går något fel skapas varken kontot eller dess fångster,
 * så nästa start försöker igen i stället för att lämna ett konto utan fångster.
 */
@Component
public class DemoData implements ApplicationRunner {

    static final String GRANNE = "granne@fiskeexperten.se";

    private final AnvandarService anvandare;
    private final FangstRepository fangster;
    private final PasswordEncoder losenordsKodare;
    private final TransactionTemplate transaktion;
    private final String epost;
    private final String losenord;

    public DemoData(AnvandarService anvandare,
                    FangstRepository fangster,
                    PasswordEncoder losenordsKodare,
                    TransactionTemplate transaktion,
                    @Value("${fiskeexperten.demo.email:}") String epost,
                    @Value("${fiskeexperten.demo.losenord:}") String losenord) {
        this.anvandare = anvandare;
        this.fangster = fangster;
        this.losenordsKodare = losenordsKodare;
        this.transaktion = transaktion;
        this.epost = epost;
        this.losenord = losenord;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (epost.isBlank() || losenord.isBlank()) {
            return;
        }
        transaktion.executeWithoutResult(status -> {
            if (!anvandare.finns(epost)) {
                skapaDemokonto();
            }
        });
        transaktion.executeWithoutResult(status -> {
            if (!anvandare.finns(GRANNE)) {
                skapaGranne();
            }
        });
    }

    private void skapaDemokonto() {
        Anvandare demo = anvandare.skapa(epost, losenordsKodare.encode(losenord));
        Long id = demo.getId();

        // Samma exempelfångster som i Lovable-versionen, med riktiga koordinater
        fangster.save(new Fangst(null, id, "Gädda", 4.2, 82, "Mälaren, Västerås", LocalDate.of(2026, 11, 12), 59.585, 16.585, null));
        fangster.save(new Fangst(null, id, "Abborre", 0.9, 38, "Vättern, Hjo", LocalDate.of(2026, 11, 8), 58.305, 14.245, null));
        fangster.save(new Fangst(null, id, "Gös", 2.7, 64, "Hjälmaren", LocalDate.of(2026, 11, 2), 59.230, 15.700, null));
        fangster.save(new Fangst(null, id, "Öring", 1.6, 51, "Klarälven", LocalDate.of(2026, 10, 28), 60.170, 13.470, null));
    }

    /** Grannens fångster nära demokontots, så att de syns när man zoomar in. */
    private void skapaGranne() {
        Long id = anvandare.skapa(GRANNE, losenordsKodare.encode(losenord)).getId();
        fangster.save(new Fangst(null, id, "Gädda", 6.1, 95, "Mälaren, Kungsör", LocalDate.of(2026, 11, 10), 59.420, 16.100, null));
        fangster.save(new Fangst(null, id, "Abborre", 1.2, 41, "Mälaren, Köping", LocalDate.of(2026, 11, 5), 59.510, 15.990, null));
        fangster.save(new Fangst(null, id, "Gös", 3.4, 70, "Vättern, Karlsborg", LocalDate.of(2026, 10, 30), 58.530, 14.510, null));
    }
}
