package org.example.fiskeexperten;

import org.example.fiskeexperten.service.BildRensare;
import org.junit.jupiter.api.Test;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Uppladdade bilder ska inte avslöja vem som fångade fisken: GPS, namn, kamera och kommentarer
 * tas bort. Själva bilden ska vara orörd (samma pixlar) och mobilbildens rotation finnas kvar.
 */
class BildRensareTest {

    private static BufferedImage bild() {
        BufferedImage img = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 40; x++) {
            for (int y = 0; y < 20; y++) {
                img.setRGB(x, y, (x * 6) << 16 | (y * 12) << 8 | 90);
            }
        }
        return img;
    }

    static byte[] skriv(String format) throws Exception {
        ByteArrayOutputStream ut = new ByteArrayOutputStream();
        ImageIO.write(bild(), format, ut);
        return ut.toByteArray();
    }

    private static BufferedImage las(byte[] data) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(data));
    }

    static boolean innehaller(byte[] b, String text) {
        return new String(b, StandardCharsets.ISO_8859_1).contains(text);
    }

    /** Ett EXIF-block med rotation 6, fotografens namn och en GPS-del – som från en mobil. */
    private static byte[] exifFranMobil() {
        ByteBuffer t = ByteBuffer.allocate(90);
        t.put(new byte[]{'M', 'M', 0, 42}).putInt(8);
        t.putShort((short) 3);
        t.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) 6).putShort((short) 0);
        t.putShort((short) 0x013B).putShort((short) 2).putInt(6).putInt(50);
        t.putShort((short) 0x8825).putShort((short) 4).putInt(1).putInt(60);
        t.putInt(0);
        t.position(50);
        t.put("Pauli\0".getBytes(StandardCharsets.US_ASCII));
        t.position(60);
        t.put("GPSLAT59.585N16.585E".getBytes(StandardCharsets.US_ASCII));
        ByteArrayOutputStream ut = new ByteArrayOutputStream();
        int langd = 2 + 6 + 90;
        ut.write(0xFF);
        ut.write(0xE1);
        ut.write(langd >> 8);
        ut.write(langd & 0xFF);
        ut.writeBytes("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
        ut.writeBytes(t.array());
        return ut.toByteArray();
    }

    /** En JPEG med EXIF (GPS, namn, rotation) och en kommentar – som en orensad bild från mobilen. */
    static byte[] jpegFranMobil(byte[] jpeg) {
        ByteArrayOutputStream ut = new ByteArrayOutputStream();
        ut.write(jpeg, 0, 2);
        ut.writeBytes(exifFranMobil());
        ut.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xFE, 0, 12});
        ut.writeBytes("Kommentar!".getBytes(StandardCharsets.US_ASCII));
        ut.write(jpeg, 2, jpeg.length - 2);
        return ut.toByteArray();
    }

    @Test
    void jpegFarIngenPositionNamnEllerKommentar() throws Exception {
        byte[] smutsig = jpegFranMobil(skriv("jpg"));
        assertThat(innehaller(smutsig, "GPSLAT")).isTrue();

        BildRensare.RensadBild ren = BildRensare.rensa(smutsig);

        assertThat(ren.contentType()).isEqualTo("image/jpeg");
        assertThat(innehaller(ren.data(), "GPSLAT")).isFalse();
        assertThat(innehaller(ren.data(), "Pauli")).isFalse();
        assertThat(innehaller(ren.data(), "Kommentar")).isFalse();
    }

    @Test
    void jpegBehallerPixlarOchRotation() throws Exception {
        byte[] original = skriv("jpg");
        byte[] ren = BildRensare.rensa(jpegFranMobil(original)).data();

        BufferedImage fore = las(original);
        BufferedImage efter = las(ren);
        assertThat(efter.getWidth()).isEqualTo(40);
        for (int x = 0; x < 40; x++) {
            for (int y = 0; y < 20; y++) {
                assertThat(efter.getRGB(x, y)).isEqualTo(fore.getRGB(x, y));
            }
        }
        // Minimalt EXIF med bara Orientation = 6 finns kvar
        int exif = new String(ren, StandardCharsets.ISO_8859_1).indexOf("Exif\0\0");
        assertThat(exif).isPositive();
        assertThat(ren[exif + 6 + 8 + 2 + 8 + 1]).isEqualTo((byte) 6);
        // Att rensa en gång till ändrar inget
        assertThat(BildRensare.rensa(ren).data()).isEqualTo(ren);
    }

    @Test
    void progressivJpegRensasMellanScansOchEfterSlutet() throws Exception {
        ImageWriter skrivare = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = skrivare.getDefaultWriteParam();
        param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(bos)) {
            skrivare.setOutput(ios);
            skrivare.write(null, new IIOImage(bild(), null, null), param);
        }
        byte[] ren = bos.toByteArray();
        // Hitta andra scan (FF DA) och lägg en kommentar + XMP framför den, och text efter slutet
        int forsta = -1;
        int andra = -1;
        for (int i = 0; i + 1 < ren.length; i++) {
            if ((ren[i] & 0xFF) == 0xFF && (ren[i + 1] & 0xFF) == 0xDA) {
                if (forsta < 0) {
                    forsta = i;
                } else {
                    andra = i;
                    break;
                }
            }
        }
        assertThat(andra).isPositive();
        ByteArrayOutputStream smutsig = new ByteArrayOutputStream();
        smutsig.write(ren, 0, andra);
        smutsig.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xFE, 0, 14});
        smutsig.writeBytes("Pauli GPSLAT".getBytes(StandardCharsets.US_ASCII));
        smutsig.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xE1, 0, 12});
        smutsig.writeBytes("XMPGPSLAT2".getBytes(StandardCharsets.US_ASCII));
        smutsig.write(ren, andra, ren.length - andra);
        smutsig.writeBytes("EFTER-SLUTET GPSLAT".getBytes(StandardCharsets.US_ASCII));

        byte[] rensad = BildRensare.rensa(smutsig.toByteArray()).data();

        assertThat(innehaller(rensad, "GPSLAT")).isFalse();
        assertThat(innehaller(rensad, "Pauli")).isFalse();
        assertThat(rensad).isEqualTo(ren); // exakt samma som den ursprungliga, rena filen
    }

    @Test
    void pngFarIngenTextEllerExif() throws Exception {
        byte[] png = skriv("png");
        ByteArrayOutputStream smutsig = new ByteArrayOutputStream();
        smutsig.write(png, 0, 33); // signatur + IHDR
        smutsig.writeBytes(pngBit("tEXt", "Author\0Pauli"));
        smutsig.writeBytes(pngBit("eXIf", "GPSLAT59"));
        smutsig.write(png, 33, png.length - 33);

        byte[] ren = BildRensare.rensa(smutsig.toByteArray()).data();

        assertThat(innehaller(ren, "Pauli")).isFalse();
        assertThat(innehaller(ren, "GPSLAT")).isFalse();
        assertThat(las(ren).getRGB(5, 5)).isEqualTo(bild().getRGB(5, 5));
    }

    @Test
    void gifFarIngenKommentarEllerXmp() throws Exception {
        byte[] gif = skriv("gif");
        int start = 13 + ((gif[10] & 0x80) != 0 ? 3 * (1 << ((gif[10] & 7) + 1)) : 0);
        ByteArrayOutputStream smutsig = new ByteArrayOutputStream();
        smutsig.write(gif, 0, start);
        smutsig.writeBytes(new byte[]{0x21, (byte) 0xFE, 5});
        smutsig.writeBytes("Pauli".getBytes(StandardCharsets.US_ASCII));
        smutsig.write(0);
        smutsig.writeBytes(new byte[]{0x21, (byte) 0xFF, 11});
        smutsig.writeBytes("XMP DataXMP".getBytes(StandardCharsets.US_ASCII));
        smutsig.write(6);
        smutsig.writeBytes("GPSLAT".getBytes(StandardCharsets.US_ASCII));
        smutsig.write(0);
        smutsig.write(gif, start, gif.length - start);

        byte[] ren = BildRensare.rensa(smutsig.toByteArray()).data();

        assertThat(innehaller(ren, "Pauli")).isFalse();
        assertThat(innehaller(ren, "GPSLAT")).isFalse();
        assertThat(las(ren)).isNotNull();
    }

    @Test
    void webpFarIngenExifEllerXmp() {
        ByteArrayOutputStream w = new ByteArrayOutputStream();
        w.writeBytes("RIFF\0\0\0\0WEBP".getBytes(StandardCharsets.US_ASCII));
        webpBit(w, "VP8X", new byte[]{0x0C, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        webpBit(w, "VP8L", new byte[]{0x2F, 1, 2, 3, 4});
        webpBit(w, "EXIF", "Pauli GPSLAT".getBytes(StandardCharsets.US_ASCII));
        webpBit(w, "XMP ", "<x>Pauli</x>".getBytes(StandardCharsets.US_ASCII));
        byte[] webp = w.toByteArray();
        ByteBuffer.wrap(webp, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(webp.length - 8);

        byte[] ren = BildRensare.rensa(webp).data();

        assertThat(innehaller(ren, "Pauli")).isFalse();
        assertThat(innehaller(ren, "GPSLAT")).isFalse();
        assertThat(innehaller(ren, "VP8L")).isTrue();
        assertThat(ren[20] & 0x0C).isZero(); // flaggorna för EXIF/XMP
        assertThat(ByteBuffer.wrap(ren, 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt()).isEqualTo(ren.length - 8);
    }

    @Test
    void heicOchTrasigaFilerNekas() throws Exception {
        assertThatThrownBy(() -> BildRensare.rensa("\0\0\0\u0018ftypheic\0\0\0\0".getBytes(StandardCharsets.ISO_8859_1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HEIC");
        byte[] avklippt = Arrays.copyOf(jpegFranMobil(skriv("jpg")), 30);
        assertThatThrownBy(() -> BildRensare.rensa(avklippt)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BildRensare.rensa("<svg onload=alert(1)>".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] pngBit(String typ, String data) {
        byte[] d = data.getBytes(StandardCharsets.ISO_8859_1);
        ByteBuffer b = ByteBuffer.allocate(12 + d.length);
        b.putInt(d.length).put(typ.getBytes(StandardCharsets.US_ASCII)).put(d);
        CRC32 crc = new CRC32();
        crc.update(typ.getBytes(StandardCharsets.US_ASCII));
        crc.update(d);
        b.putInt((int) crc.getValue());
        return b.array();
    }

    private static void webpBit(ByteArrayOutputStream ut, String typ, byte[] data) {
        ut.writeBytes(typ.getBytes(StandardCharsets.US_ASCII));
        ut.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(data.length).array());
        ut.writeBytes(data);
        if ((data.length & 1) == 1) {
            ut.write(0);
        }
    }
}
