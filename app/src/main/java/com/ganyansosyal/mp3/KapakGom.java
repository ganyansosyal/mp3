package com.ganyansosyal.mp3;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** MP4/M4A dosyasının içine JPEG kapak ve şarkı adı yazar (moov/udta/meta/ilst). Ses verisi değişmez. */
final class KapakGom {
    private KapakGom() {}

    /** Başarısızsa (m4a değil, bozuk dosya) false döner ve dosyaya dokunmaz. */
    static boolean gom(File dosya, byte[] jpeg, String baslik) {
        File gecici = new File(dosya.getPath() + ".kapak");
        try (RandomAccessFile r = new RandomAccessFile(dosya, "r")) {
            long konum = 0, moovBas = -1, moovBoy = 0;
            boolean mp4 = false;
            while (konum + 8 <= r.length()) {
                r.seek(konum);
                long boy = r.readInt() & 0xffffffffL;
                int tur = r.readInt();
                if (boy == 1) boy = r.readLong();
                else if (boy == 0) boy = r.length() - konum;
                if (boy < 8) return false;
                if (tur == ad("ftyp")) mp4 = true;
                if (tur == ad("moov")) { moovBas = konum; moovBoy = boy; }
                konum += boy;
            }
            if (!mp4 || moovBas < 0 || moovBoy > 20_000_000) return false;
            byte[] moov = new byte[(int) moovBoy];
            r.seek(moovBas);
            r.readFully(moov);
            ByteBuffer m = ByteBuffer.wrap(moov);
            if (m.getInt(0) != moov.length) return false;
            for (int i = 8; i + 8 <= moov.length; i += m.getInt(i)) {
                if (m.getInt(i) < 8) return false;
                // Dosyada eski etiket bölümü varsa boş alana çevrilir (boyut aynı kalır), yenisi sona eklenir
                if (m.getInt(i + 4) == ad("udta")) m.putInt(i + 4, ad("free"));
            }

            byte[] veri = kutu("data", birlestir(new byte[]{0, 0, 0, 13, 0, 0, 0, 0}, jpeg));
            byte[] hdlr = kutu("hdlr", birlestir(new byte[8], "mdirappl".getBytes(StandardCharsets.US_ASCII), new byte[9]));
            byte[] meta = kutu("meta", birlestir(new byte[4], hdlr, kutu("ilst", birlestir(
                    kutu("\u00a9nam", kutu("data", birlestir(new byte[]{0, 0, 0, 1, 0, 0, 0, 0}, baslik.getBytes(StandardCharsets.UTF_8)))),
                    kutu("covr", veri)))));
            byte[] udta = kutu("udta", meta);
            long eskiSon = moovBas + moovBoy;
            // moov büyüyünce arkasındaki ses verisini gösteren adresler de kayar
            kaydir(m, 8, moov.length, eskiSon, udta.length);
            m.putInt(0, moov.length + udta.length);

            try (OutputStream c = new BufferedOutputStream(new FileOutputStream(gecici))) {
                kopyala(r, c, 0, moovBas);
                c.write(moov);
                c.write(udta);
                // moov'dan sonraki kutular; moof içindeki mutlak adresler varsa düzeltilir
                long k = eskiSon;
                while (k + 8 <= r.length()) {
                    r.seek(k);
                    long boy = r.readInt() & 0xffffffffL;
                    int tur = r.readInt();
                    if (boy == 1) boy = r.readLong();
                    else if (boy == 0) boy = r.length() - k;
                    if (boy < 8) return false;
                    if (tur == ad("moof") && boy < 20_000_000) {
                        byte[] f = new byte[(int) boy];
                        r.seek(k);
                        r.readFully(f);
                        kaydir(ByteBuffer.wrap(f), 8, f.length, eskiSon, udta.length);
                        c.write(f);
                    } else if (tur != ad("mfra")) { // mfra yalnızca hızlı sarma dizini; adresleri eskiyeceği için atılır
                        kopyala(r, c, k, Math.min(boy, r.length() - k));
                    }
                    k += boy;
                }
            }
            return gecici.renameTo(dosya);
        } catch (Exception e) {
            return false;
        } finally {
            gecici.delete();
        }
    }

    private static void kaydir(ByteBuffer b, int bas, int son, long esik, int fark) {
        for (int i = bas; i + 8 <= son; ) {
            int boy = b.getInt(i), tur = b.getInt(i + 4);
            if (boy < 8 || i + boy > son) return;
            if (tur == ad("trak") || tur == ad("mdia") || tur == ad("minf") || tur == ad("stbl") || tur == ad("traf")) {
                kaydir(b, i + 8, i + boy, esik, fark);
            } else if (tur == ad("stco")) {
                for (int j = 0, n = b.getInt(i + 12); j < n; j++) {
                    long v = b.getInt(i + 16 + j * 4) & 0xffffffffL;
                    if (v >= esik) b.putInt(i + 16 + j * 4, (int) (v + fark));
                }
            } else if (tur == ad("co64")) {
                for (int j = 0, n = b.getInt(i + 12); j < n; j++) {
                    long v = b.getLong(i + 16 + j * 8);
                    if (v >= esik) b.putLong(i + 16 + j * 8, v + fark);
                }
            } else if (tur == ad("tfhd") && (b.getInt(i + 8) & 1) != 0) {
                long v = b.getLong(i + 16);
                if (v >= esik) b.putLong(i + 16, v + fark);
            }
            i += boy;
        }
    }

    private static void kopyala(RandomAccessFile r, OutputStream c, long bas, long boy) throws IOException {
        byte[] t = new byte[65536];
        r.seek(bas);
        while (boy > 0) {
            int n = r.read(t, 0, (int) Math.min(t.length, boy));
            if (n < 0) throw new EOFException();
            c.write(t, 0, n);
            boy -= n;
        }
    }

    private static int ad(String s) {
        return ByteBuffer.wrap(s.getBytes(StandardCharsets.ISO_8859_1)).getInt();
    }

    private static byte[] kutu(String tur, byte[] ic) {
        return ByteBuffer.allocate(8 + ic.length).putInt(8 + ic.length).putInt(ad(tur)).put(ic).array();
    }

    private static byte[] birlestir(byte[]... p) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] x : p) o.write(x, 0, x.length);
        return o.toByteArray();
    }
}
