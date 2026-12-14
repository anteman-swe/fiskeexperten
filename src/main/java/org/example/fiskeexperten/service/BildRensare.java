package org.example.fiskeexperten.service;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Tar bort dold information (metadata) ur uppladdade bilder innan de sparas.
 *
 * Bilder från mobilen innehåller ofta EXIF/XMP/IPTC: exakt GPS-position, när bilden togs,
 * telefonmodell och ibland ägarens namn. Andra användare ser fångstbilderna, så den informationen
 * får inte följa med – annars är fångsterna inte anonyma.
 *
 * Bilden kodas inte om: bara metadata-delarna plockas bort, så kvaliteten blir densamma.
 * För JPEG behålls bara bildens rotation (annars hamnar mobilbilder på sidan).
 * HEIC/HEIF går inte att rensa säkert här och nekas därför.
 */
public final class BildRensare {

    /** Resultatet: rensade byte och bildens typ. */
    public record RensadBild(byte[] data, String contentType) {
    }

    private BildRensare() {
    }

    /**
     * Rensar bilden. Kastar IllegalArgumentException om formatet inte stöds eller filen är trasig.
     */
    public static RensadBild rensa(byte[] data) {
        String typ = BildTyp.identifiera(data)
                .orElseThrow(() -> new IllegalArgumentException("Filen måste vara en bild (jpg, png, webp eller gif)"));
        try {
            return switch (typ) {
                case "image/jpeg" -> new RensadBild(rensaJpeg(data), typ);
                case "image/png" -> new RensadBild(rensaPng(data), typ);
                case "image/webp" -> new RensadBild(rensaWebp(data), typ);
                case "image/gif" -> new RensadBild(rensaGif(data), typ);
                default -> throw new IllegalArgumentException(
                        "HEIC-bilder stöds inte – välj en JPG- eller PNG-bild");
            };
        } catch (IndexOutOfBoundsException e) {
            throw new IllegalArgumentException("Bilden verkar vara trasig", e);
        }
    }

    // ---------------------------------------------------------------- JPEG

    /**
     * JPEG består av segment (FF xx + längd). Metadata ligger i APP1 (EXIF/XMP), APP13 (IPTC) och
     * kommentarer (COM). Vi behåller bara det som behövs för att visa bilden: APP0 (JFIF),
     * APP2 med färgprofil (ICC) och APP14 (Adobe, behövs för vissa färgformat).
     * Rotationen läses ur EXIF och skrivs tillbaka som ett minimalt EXIF med bara den uppgiften.
     * Progressiva JPEG har flera "scans" med segment emellan – de gås igenom allihop, och allt
     * som ligger efter bildens slut (EOI) kastas.
     */
    private static byte[] rensaJpeg(byte[] in) {
        ByteArrayOutputStream ut = new ByteArrayOutputStream(in.length);
        ut.write(0xFF);
        ut.write(0xD8);
        int rotation = 1;
        boolean rotationSkriven = false;
        int i = 2;
        while (i < in.length) {
            if ((in[i] & 0xFF) != 0xFF) {
                throw new IllegalArgumentException("Bilden verkar vara trasig");
            }
            int markor = in[i + 1] & 0xFF;
            if (markor == 0xFF) { // utfyllnad
                i++;
                continue;
            }
            if (markor == 0xD9) { // EOI: bildens slut – allt efter kastas
                ut.write(0xFF);
                ut.write(0xD9);
                return ut.toByteArray();
            }
            if (markor >= 0xD0 && markor <= 0xD7 || markor == 0x01) { // RST/TEM saknar längd
                ut.write(in, i, 2);
                i += 2;
                continue;
            }
            if (markor == 0xDA && !rotationSkriven && rotation != 1) {
                skrivRotation(ut, rotation);
                rotationSkriven = true;
            }
            int langd = ((in[i + 2] & 0xFF) << 8) | (in[i + 3] & 0xFF);
            int slut = i + 2 + langd;
            if (langd < 2 || slut > in.length) {
                throw new IllegalArgumentException("Bilden verkar vara trasig");
            }
            boolean behall;
            if (markor == 0xE1) { // APP1: EXIF eller XMP – kastas, men rotationen sparas
                if (startarMed(in, i + 4, "Exif\0\0")) {
                    rotation = lasRotation(in, i + 10, slut);
                }
                behall = false;
            } else if (markor == 0xE2) { // APP2: behåll bara färgprofilen
                behall = startarMed(in, i + 4, "ICC_PROFILE\0");
            } else if (markor == 0xE0 || markor == 0xEE) { // APP0 (JFIF), APP14 (Adobe)
                behall = true;
            } else if ((markor >= 0xE3 && markor <= 0xED) || markor == 0xEF || markor == 0xFE) {
                behall = false; // övriga APPn (IPTC m.m.) och kommentarer
            } else {
                behall = true; // tabeller och bildhuvud (DQT, DHT, SOF ...)
            }
            if (!behall && !rotationSkriven && rotation != 1 && markor == 0xE1) {
                // Lägg rotationen direkt efter JFIF/ICC, där EXIF annars brukar ligga
                skrivRotation(ut, rotation);
                rotationSkriven = true;
            }
            if (behall) {
                ut.write(in, i, slut - i);
            }
            i = slut;
            if (markor == 0xDA) {
                // Start of scan: komprimerad bilddata fram till nästa riktiga markör.
                // FF 00 (en vanlig FF-byte) och FF D0–D7 (omstartsmarkörer) hör till datan.
                int j = i;
                while (j + 1 < in.length) {
                    if ((in[j] & 0xFF) == 0xFF) {
                        int nasta = in[j + 1] & 0xFF;
                        if (nasta != 0x00 && !(nasta >= 0xD0 && nasta <= 0xD7)) {
                            break;
                        }
                        j += 2;
                    } else {
                        j++;
                    }
                }
                ut.write(in, i, j - i);
                i = j;
            }
        }
        throw new IllegalArgumentException("Bilden verkar vara trasig");
    }

    /** Läser Orientation (tagg 0x0112) ur ett EXIF/TIFF-block. 1 = normal, 1–8 giltiga. */
    private static int lasRotation(byte[] b, int tiff, int slut) {
        if (tiff + 8 > slut) return 1;
        ByteOrder ordning;
        if (b[tiff] == 'I' && b[tiff + 1] == 'I') ordning = ByteOrder.LITTLE_ENDIAN;
        else if (b[tiff] == 'M' && b[tiff + 1] == 'M') ordning = ByteOrder.BIG_ENDIAN;
        else return 1;
        ByteBuffer buf = ByteBuffer.wrap(b, 0, slut).order(ordning);
        long ifd = tiff + Integer.toUnsignedLong(buf.getInt(tiff + 4));
        if (ifd + 2 > slut) return 1;
        int antal = buf.getShort((int) ifd) & 0xFFFF;
        for (int n = 0; n < antal; n++) {
            int post = (int) ifd + 2 + n * 12;
            if (post + 12 > slut) return 1;
            if ((buf.getShort(post) & 0xFFFF) == 0x0112) {
                int varde = buf.getShort(post + 8) & 0xFFFF;
                return varde >= 1 && varde <= 8 ? varde : 1;
            }
        }
        return 1;
    }

    /** Ett minimalt APP1/EXIF-segment med bara Orientation – ingen position, tid eller kamera. */
    private static void skrivRotation(ByteArrayOutputStream ut, int rotation) {
        byte[] tiff = {
                'M', 'M', 0, 42, 0, 0, 0, 8,      // TIFF-huvud, första IFD på position 8
                0, 1,                             // en post
                0x01, 0x12, 0, 3, 0, 0, 0, 1,     // Orientation, typ SHORT, antal 1
                0, (byte) rotation, 0, 0,         // värdet
                0, 0, 0, 0                        // ingen nästa IFD
        };
        byte[] exif = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
        int langd = 2 + exif.length + tiff.length;
        ut.write(0xFF);
        ut.write(0xE1);
        ut.write(langd >> 8);
        ut.write(langd & 0xFF);
        ut.write(exif, 0, exif.length);
        ut.write(tiff, 0, tiff.length);
    }

    // ---------------------------------------------------------------- PNG

    /** Bitar (chunks) som behövs för att visa en PNG. Text, eXIf, tid m.m. kastas. */
    private static final Set<String> PNG_BEHALL = Set.of(
            "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "sBIT", "pHYs", "bKGD",
            "acTL", "fcTL", "fdAT" // animerad PNG
    );

    private static byte[] rensaPng(byte[] in) {
        ByteArrayOutputStream ut = new ByteArrayOutputStream(in.length);
        ut.write(in, 0, 8); // signaturen
        int i = 8;
        while (i + 12 <= in.length) {
            int langd = ByteBuffer.wrap(in, i, 4).getInt();
            if (langd < 0 || i + 12L + langd > in.length) {
                throw new IllegalArgumentException("Bilden verkar vara trasig");
            }
            String typ = new String(in, i + 4, 4, StandardCharsets.US_ASCII);
            int slut = i + 12 + langd; // längd + typ + data + CRC
            if (PNG_BEHALL.contains(typ)) {
                ut.write(in, i, slut - i);
            }
            i = slut;
            if (typ.equals("IEND")) {
                return ut.toByteArray();
            }
        }
        throw new IllegalArgumentException("Bilden verkar vara trasig");
    }

    // ---------------------------------------------------------------- WebP

    /** WebP är en RIFF-fil med bitar. EXIF och XMP kastas, och flaggorna för dem nollas i VP8X. */
    private static byte[] rensaWebp(byte[] in) {
        ByteArrayOutputStream ut = new ByteArrayOutputStream(in.length);
        ut.write(in, 0, 12); // "RIFF" + storlek (rättas nedan) + "WEBP"
        int i = 12;
        while (i + 8 <= in.length) {
            String typ = new String(in, i, 4, StandardCharsets.US_ASCII);
            int langd = ByteBuffer.wrap(in, i + 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
            int slut = i + 8 + langd + (langd & 1); // udda längd har en utfyllnadsbyte
            if (langd < 0 || slut > in.length) {
                throw new IllegalArgumentException("Bilden verkar vara trasig");
            }
            if (typ.equals("VP8X")) {
                byte[] bit = java.util.Arrays.copyOfRange(in, i, slut);
                bit[8] &= (byte) ~0x0C; // nolla EXIF- (0x08) och XMP-flaggan (0x04)
                ut.write(bit, 0, bit.length);
            } else if (!typ.equals("EXIF") && !typ.equals("XMP ")) {
                ut.write(in, i, slut - i);
            }
            i = slut;
        }
        byte[] resultat = ut.toByteArray();
        ByteBuffer.wrap(resultat, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(resultat.length - 8);
        return resultat;
    }

    // ---------------------------------------------------------------- GIF

    /**
     * GIF kan ha kommentarer och "application extensions" (t.ex. XMP). Bara NETSCAPE2.0 behålls,
     * eftersom den styr att animationer upprepas.
     */
    private static byte[] rensaGif(byte[] in) {
        ByteArrayOutputStream ut = new ByteArrayOutputStream(in.length);
        int i = 13; // huvud (6) + skärmbeskrivning (7)
        int flaggor = in[10] & 0xFF;
        if ((flaggor & 0x80) != 0) {
            i += 3 * (1 << ((flaggor & 0x07) + 1)); // global färgtabell
        }
        ut.write(in, 0, i);
        while (i < in.length) {
            int block = in[i] & 0xFF;
            if (block == 0x3B) { // slut
                ut.write(0x3B);
                return ut.toByteArray();
            }
            int start = i;
            if (block == 0x21) { // tillägg
                int etikett = in[i + 1] & 0xFF;
                i = hoppaUnderblock(in, i + 2);
                boolean behall = etikett == 0xF9 || etikett == 0x01 // grafikstyrning, text i bilden
                        || (etikett == 0xFF && startarMed(in, start + 3, "NETSCAPE2.0"));
                if (behall) {
                    ut.write(in, start, i - start);
                }
            } else if (block == 0x2C) { // en bild
                int lokal = in[i + 9] & 0xFF;
                i += 10;
                if ((lokal & 0x80) != 0) {
                    i += 3 * (1 << ((lokal & 0x07) + 1));
                }
                i = hoppaUnderblock(in, i + 1); // LZW-storlek + data
                ut.write(in, start, i - start);
            } else {
                throw new IllegalArgumentException("Bilden verkar vara trasig");
            }
        }
        throw new IllegalArgumentException("Bilden verkar vara trasig");
    }

    /** Hoppar över en följd av underblock (storlek + data) som slutar med ett block av storlek 0. */
    private static int hoppaUnderblock(byte[] in, int i) {
        while (true) {
            int storlek = in[i] & 0xFF;
            i += 1 + storlek;
            if (storlek == 0) {
                return i;
            }
        }
    }

    private static boolean startarMed(byte[] b, int fran, String text) {
        byte[] t = text.getBytes(StandardCharsets.ISO_8859_1);
        if (fran < 0 || fran + t.length > b.length) return false;
        for (int n = 0; n < t.length; n++) {
            if (b[fran + n] != t[n]) return false;
        }
        return true;
    }
}
