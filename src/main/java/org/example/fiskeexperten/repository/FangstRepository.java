package org.example.fiskeexperten.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.example.fiskeexperten.model.Fangst;

import java.util.List;
import java.util.Optional;

public interface FangstRepository extends JpaRepository<Fangst, Long> {

    /** Hämtar bara om fångsten tillhör den angivna användaren. */
    Optional<Fangst> findByIdAndAgareId(Long id, Long agareId);

    /**
     * Användarens fångster, nyast först. Sökordet (gemener) matchas mot art och plats.
     * locate() letar efter en bokstavlig delsträng, så % och _ i sökordet blir inga jokertecken,
     * och ett tomt sökord matchar allt.
     */
    @Query("""
            select f from Fangst f
            where f.agareId = :agareId
              and (locate(:sokord, lower(f.art)) > 0 or locate(:sokord, lower(f.plats)) > 0)
            order by f.datum desc, f.id desc
            """)
    List<Fangst> sok(@Param("agareId") Long agareId, @Param("sokord") String sokord);

    /**
     * Andras delade fångster inom en rektangel (det som syns på kartan), nyast först.
     * Den egna användarens fångster tas inte med – de visas redan. Högst 200 åt gången.
     * && jämför punkten mot rektangeln med GIST-indexet fangst_delad_punkt_gist_idx.
     */
    @Query(value = """
            select f.* from fangst f
            where f.delad
              and f.agare_id <> :agareId
              and f.punkt && ST_MakeEnvelope(:vast, :syd, :ost, :nord, 4326)
            order by f.datum desc, f.id desc
            limit 200
            """, nativeQuery = true)
    List<Fangst> deladeInom(@Param("agareId") Long agareId,
                            @Param("syd") double syd, @Param("vast") double vast,
                            @Param("nord") double nord, @Param("ost") double ost);

    /** En fångst, men bara om ägaren har valt att dela den. */
    Optional<Fangst> findByIdAndDeladTrue(Long id);
}
