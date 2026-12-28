package si.nepozabi.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** Budilka, gumbi v obvestilih, zagon telefona in sprememba ure. */
public class Sprejemnik extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        Uri u = i.getData();
        String id = u == null ? "" : u.getSchemeSpecificPart();
        switch (a) {
            case Opomniki.NAREJENO: Opomniki.narejeno(c, id); break;
            case Opomniki.PREIZKUS: Opomniki.preizkus(c); break;
            case Opomniki.ODLOZI: Opomniki.odlozi(c, id); break;
            case Intent.ACTION_BOOT_COMPLETED:
            case Intent.ACTION_MY_PACKAGE_REPLACED: Opomniki.sprozi(c, true); break;
            default: Opomniki.sprozi(c, false);
        }
    }
}
