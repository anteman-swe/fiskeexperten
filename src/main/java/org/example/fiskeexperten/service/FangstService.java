package org.example.fiskeexperten.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.example.fiskeexperten.model.Fangst;
import org.example.fiskeexperten.repository.FangstRepository;
import org.example.fiskeexperten.controller.FangstForm;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Fångster i databasen (PostgreSQL/PostGIS). Varje fångst tillhör en användare:
 * metoderna tar emot ägarens id, så ingen kan se eller ändra någon annans fångster.
 * Undantaget är fångster som ägaren valt att dela: de kan andra läsa (deladeInom, hittaDelad),
 * men aldrig ändra eller radera.
 */
@Service
public class FangstService {

    private final FangstRepository repository;

    public FangstService(FangstRepository repository) {
        this.repository = repository;
    }

    /** Användarens fångster, nyast först. Filtrerar på art eller plats om sökord finns. */
    @Transactional(readOnly = true)
    public List<Fangst> sok(Long agareId, String sokord) {
        String q = sokord == null ? "" : sokord.trim().toLowerCase(Locale.ROOT);
        return repository.sok(agareId, q);
    }

    @Transactional(readOnly = true)
    public Optional<Fangst> hitta(Long agareId, Long id) {
        return repository.findByIdAndAgareId(id, agareId);
    }

    /** Största område (i grader) som kartan får fråga efter på en gång. Motsvarar ungefär zoomnivå 7–8. */
    public static final double MAX_LAT_SPANN = 10;
    public static final double MAX_LNG_SPANN = 20;

    /**
     * Andra användares delade fångster inom rektangeln syd–nord, väst–öst (grader, WGS 84).
     * Kastar IllegalArgumentException om rektangeln är ogiltig eller för stor.
     */
    @Transactional(readOnly = true)
    public List<Fangst> deladeInom(Long agareId, double syd, double vast, double nord, double ost) {
        if (!(syd < nord) || !(vast < ost) || syd < -90 || nord > 90 || vast < -180 || ost > 180) {
            throw new IllegalArgumentException("Ogiltigt kartområde");
        }
        if (nord - syd > MAX_LAT_SPANN || ost - vast > MAX_LNG_SPANN) {
            throw new IllegalArgumentException("Området är för stort – zooma in på kartan");
        }
        return repository.deladeInom(agareId, syd, vast, nord, ost);
    }

    /** En fångst som ägaren har delat (oavsett vem som frågar). */
    @Transactional(readOnly = true)
    public Optional<Fangst> hittaDelad(Long id) {
        return repository.findByIdAndDeladTrue(id);
    }

    /** Ny fångst. bildNyckel får vara null. */
    @Transactional
    public Fangst spara(Long agareId, FangstForm form, String bildNyckel) {
        return repository.save(franForm(null, agareId, form, bildNyckel));
    }

    /** Uppdaterar en fångst. Är bildNyckel null behålls den gamla bilden. */
    @Transactional
    public Optional<Fangst> uppdatera(Long agareId, Long id, FangstForm form, String bildNyckel) {
        return repository.findByIdAndAgareId(id, agareId).map(gammal -> {
            String nyckel = bildNyckel != null ? bildNyckel : gammal.getBildNyckel();
            // save() med befintligt id uppdaterar raden
            return repository.save(franForm(id, agareId, form, nyckel));
        });
    }

    /** Tar bort fångsten och returnerar den (så att bilden kan raderas). */
    @Transactional
    public Optional<Fangst> radera(Long agareId, Long id) {
        Optional<Fangst> fangst = repository.findByIdAndAgareId(id, agareId);
        fangst.ifPresent(repository::delete);
        return fangst;
    }

    private Fangst franForm(Long id, Long agareId, FangstForm form, String bildNyckel) {
        String plats = form.getPlats() == null || form.getPlats().isBlank()
                ? String.format(Locale.ROOT, "%.4f, %.4f", form.getLat(), form.getLng())
                : form.getPlats().trim();
        return new Fangst(id, agareId, form.getArt().trim(), form.getVikt(), form.getLangd(), plats,
                form.getDatum(), form.getLat(), form.getLng(), bildNyckel, form.isDelad());
    }
}
