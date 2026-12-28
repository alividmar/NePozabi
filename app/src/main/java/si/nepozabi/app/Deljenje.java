package si.nepozabi.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** Izbrani aplikaciji (WhatsApp, Viber ...) preda sliko seznama ali račun v PDF. Drugih datotek ne odpre. */
public class Deljenje extends ContentProvider {
    static final Uri NASLOV = Uri.parse("content://si.nepozabi.app.deljenje/seznam.jpg"), RACUN = Uri.parse("content://si.nepozabi.app.deljenje/racun.pdf");

    static File datoteka(android.content.Context c, boolean pdf) { return new File(c.getCacheDir(), pdf ? "racun.pdf" : "seznam.jpg"); }
    private static boolean pdf(Uri u) { return "/racun.pdf".equals(u.getPath()); }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return pdf(u) ? "application/pdf" : "image/jpeg"; }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!pdf(u) && !"/seznam.jpg".equals(u.getPath()) || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(datoteka(getContext(), pdf(u)), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[]{pdf(u) ? "racun.pdf" : "seznam.jpg", datoteka(getContext(), pdf(u)).length()});
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
