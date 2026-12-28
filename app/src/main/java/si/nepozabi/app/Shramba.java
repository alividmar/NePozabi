package si.nepozabi.app;

import android.content.Context;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Podatki: files/podatki.json (seznami, stvari, nastavitve) in files/slike/*.jpg. Uporablja se samo na glavni niti. */
final class Shramba {
    static final Pattern IME = Pattern.compile("[a-z0-9]{1,24}(_t)?\\.jpg");
    private static final long NAJVEC_SLIKA = 20_000_000L;

    private Shramba() { }

    static File slike(Context c) {
        File d = new File(c.getFilesDir(), "slike");
        d.mkdirs();
        return d;
    }

    private static File datoteka(Context c) { return new File(c.getFilesDir(), "podatki.json"); }

    /** Vrne null, če podatkov še ni ali so poškodovani. */
    static JSONObject beri(Context c) {
        try {
            return new JSONObject(new String(new AtomicFile(datoteka(c)).readFully(), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) { return null; }
    }

    static boolean pisi(Context c, JSONObject o) {
        AtomicFile f = new AtomicFile(datoteka(c));
        FileOutputStream s = null;
        try {
            s = f.startWrite();
            s.write(o.toString().getBytes(StandardCharsets.UTF_8));
            f.finishWrite(s);
            return true;
        } catch (IOException e) {
            if (s != null) f.failWrite(s);
            return false;
        }
    }

    static JSONArray stvari(JSONObject d) { JSONArray a = d == null ? null : d.optJSONArray("items"); return a == null ? new JSONArray() : a; }

    static JSONObject stvar(JSONObject d, String id) {
        JSONArray a = stvari(d);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optString("id").equals(id)) return o;
        }
        return null;
    }

    static JSONObject seznam(JSONObject d, String id) {
        JSONArray a = d.optJSONArray("lists");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optString("id").equals(id)) return o;
        }
        return new JSONObject();
    }

    static JSONObject nast(JSONObject d) { JSONObject s = d == null ? null : d.optJSONObject("set"); return s == null ? new JSONObject() : s; }

    static boolean slovensko(JSONObject d) {
        String l = nast(d).optString("lang");
        return l.isEmpty() ? Locale.getDefault().getLanguage().equals("sl") : l.equals("sl");
    }

    static void shraniSliko(Context c, String ime, byte[] b) throws IOException {
        if (!IME.matcher(ime).matches()) throw new IOException("ime");
        try (FileOutputStream o = new FileOutputStream(new File(slike(c), ime))) { o.write(b); }
    }

    /** Pobriše slike, ki jih ne uporablja nobena stvar (starejše od enega dne, da ne moti ravnokar posnetih). */
    static void pocisti(Context c, JSONObject d) {
        if (d == null) return;
        Set<String> rabi = new HashSet<>();
        JSONArray a = stvari(d);
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) rabi.add(o.optString("id")); }
        File[] f = slike(c).listFiles();
        if (f == null) return;
        for (File x : f) {
            String id = x.getName().replace("_t.jpg", "").replace(".jpg", "");
            if (!rabi.contains(id) && System.currentTimeMillis() - x.lastModified() > 86_400_000L) x.delete();
        }
    }

    static void izvozi(Context c, OutputStream out) throws IOException {
        JSONObject d = beri(c);
        if (d == null) throw new IOException("prazno");
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry("podatki.json"));
            z.write(d.toString().getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            File[] f = slike(c).listFiles();
            for (File x : f == null ? new File[0] : f) {
                if (!IME.matcher(x.getName()).matches()) continue;
                z.putNextEntry(new ZipEntry("slike/" + x.getName()));
                try (InputStream in = new FileInputStream(x)) { prepisi(in, z, NAJVEC_SLIKA); }
                z.closeEntry();
            }
        }
    }

    /** Uvozi izvoženo datoteko. Obstoječe podatke zamenja šele, ko je cela datoteka prebrana in veljavna. */
    static void uvozi(Context c, InputStream in) throws IOException {
        File tmp = new File(c.getCacheDir(), "uvoz");
        izprazni(tmp);
        tmp.mkdirs();
        JSONObject d = null;
        try {
            try (ZipInputStream z = new ZipInputStream(in)) {
                for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                    String n = e.getName();
                    if (n.equals("podatki.json")) {
                        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                        prepisi(z, b, NAJVEC_SLIKA);
                        d = new JSONObject(new String(b.toByteArray(), StandardCharsets.UTF_8));
                    } else if (n.startsWith("slike/") && IME.matcher(n.substring(6)).matches()) {
                        try (FileOutputStream o = new FileOutputStream(new File(tmp, n.substring(6)))) { prepisi(z, o, NAJVEC_SLIKA); }
                    }
                }
            } catch (JSONException e) { throw new IOException(e); }
            if (d == null || d.optJSONArray("lists") == null || d.optJSONArray("items") == null || d.optJSONArray("lists").length() == 0) throw new IOException("ni NePozabi");
            File[] f = tmp.listFiles();
            for (File x : f == null ? new File[0] : f)
                try (InputStream i = new FileInputStream(x); FileOutputStream o = new FileOutputStream(new File(slike(c), x.getName()))) { prepisi(i, o, NAJVEC_SLIKA); }
            if (!pisi(c, d)) throw new IOException("pisanje");
        } finally { izprazni(tmp); }
    }

    private static void prepisi(InputStream in, OutputStream out, long max) throws IOException {
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) {
            if ((max -= n) < 0) throw new IOException("preveliko");
            out.write(b, 0, n);
        }
    }

    private static void izprazni(File d) {
        File[] f = d.listFiles();
        if (f != null) for (File x : f) x.delete();
        d.delete();
    }
}
