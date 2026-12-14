package org.example.fiskeexperten.controller;

import org.example.fiskeexperten.model.Fangst;

import java.time.LocalDate;

/**
 * En annan användares delade fångst, som JSON till kartan.
 * Innehåller medvetet inget om ägaren (varken id, namn eller e-post), så fångsten är anonym.
 *
 * @param bildUrl adress till bilden, eller null om fångsten saknar bild
 */
public record DeladFangstSvar(
        Long id,
        String art,
        Double viktKg,
        Integer langdCm,
        String matt,
        LocalDate datum,
        String datumText,
        String plats,
        double lat,
        double lng,
        String bildUrl) {

    static DeladFangstSvar fran(Fangst f) {
        return new DeladFangstSvar(
                f.getId(),
                f.getArt(),
                f.getViktKg(),
                f.getLangdCm(),
                f.getMatt(),
                f.getDatum(),
                f.getDatumMedAr(),
                f.getPlats(),
                f.getLat(),
                f.getLng(),
                f.isHarBild() ? "/delade-fangster/" + f.getId() + "/bild" : null);
    }
}
