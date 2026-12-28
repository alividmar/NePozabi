package si.nepozabi.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.HashSet;
import java.util.Set;

/** Razpored budilke in obvestila. Vedno je nastavljena ena sama budilka: za prvi naslednji opomnik. */
final class Opomniki {
    static final String KANAL = "opomniki", ZDAJ = "si.nepozabi.ZDAJ", NAREJENO = "si.nepozabi.NAREJENO", ODLOZI = "si.nepozabi.ODLOZI", ODPRI = "odpri", PREIZKUS = "si.nepozabi.PREIZKUS";
    private static final String SKUPINA = "nepozabi", POVZETEK = "#povzetek";

    private Opomniki() { }

    /** Nastavi budilko za prvi opomnik po shranjenih podatkih in odstrani obvestila, ki ne veljajo več. */
    static void razporedi(Context c, JSONObject d) {
        JSONObject s = Shramba.nast(d);
        JSONArray a = Shramba.stvari(d);
        long prvi = Long.MAX_VALUE;
        Set<String> cakajo = new HashSet<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || o.optBoolean("done")) continue;
            if (o.optBoolean("due")) cakajo.add(o.optString("id"));
            long n = o.optLong("next");
            if (n > 0) prvi = Math.min(prvi, tiho(n, s));
        }
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent p = PendingIntent.getBroadcast(c, 1, new Intent(c, Sprejemnik.class).setAction(ZDAJ), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (prvi == Long.MAX_VALUE) am.cancel(p);
        else {
            long t = Math.max(prvi, System.currentTimeMillis() + 1000);
            if (tocno(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
        }
        NotificationManager nm = nm(c);
        for (StatusBarNotification n : nm.getActiveNotifications()) {
            String tag = n.getTag();
            if (tag == null || tag.equals(POVZETEK)) continue;
            if (!cakajo.contains(tag)) nm.cancel(tag, 1);
        }
        if (cakajo.size() < 2) nm.cancel(POVZETEK, 2);
    }

    static boolean tocno(Context c) {
        return Build.VERSION.SDK_INT < 31 || ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).canScheduleExactAlarms();
    }

    private static long tiho(long t, JSONObject s) {
        return Casi.tiho(t, s.optBoolean("quiet", true), s.optInt("qf", 1320), s.optInt("qt", 420));
    }

    /** Budilka je zazvonila (ali se je telefon zagnal): pokaži vse, kar je na vrsti. */
    static void sprozi(Context c, boolean poZagonu) {
        JSONObject d = Shramba.beri(c);
        if (d == null) return;
        JSONObject s = Shramba.nast(d);
        JSONArray a = Shramba.stvari(d);
        long zdaj = System.currentTimeMillis();
        Set<String> novi = new HashSet<>();
        int vseh = 0;
        try {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null || o.optBoolean("done")) continue;
                long n = o.optLong("next");
                if (n > 0 && tiho(n, s) <= zdaj) {
                    o.put("due", true);
                    long nasl = s.optBoolean("nag", true) ? Casi.naslednji(n, zdaj, o.optInt("rep")) : 0, iztek = o.optLong("exp");
                    // Garancija: opomni mesec in teden prej, po izteku pa ne več
                    if (vrsta(d, o).equals("gar") && nasl > iztek) nasl = 0;
                    o.put("next", nasl);
                    novi.add(o.optString("id"));
                } else if (poZagonu && o.optBoolean("due") && tiho(zdaj, s) == zdaj) novi.add(o.optString("id"));
                if (o.optBoolean("due")) vseh++;
            }
        } catch (JSONException ignored) { }
        if (!novi.isEmpty()) {
            Shramba.pisi(c, d);
            for (String id : novi) pokazi(c, d, Shramba.stvar(d, id), vseh > 1);
            if (vseh > 1) povzetek(c, d, vseh);
        }
        razporedi(c, d);
        if (!novi.isEmpty()) MainActivity.osvezi();
    }

    /** Preizkus gre po isti poti kot pravi opomnik: budilka, sprejemnik, obvestilo. */
    static void nastaviPreizkus(Context c) {
        PendingIntent p = PendingIntent.getBroadcast(c, 4, new Intent(c, Sprejemnik.class).setAction(PREIZKUS), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        long t = System.currentTimeMillis() + 10_000L;
        if (tocno(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
    }

    static void preizkus(Context c) {
        boolean sl = Shramba.slovensko(Shramba.beri(c));
        kanal(c, sl);
        nm(c).notify(POVZETEK, 3, graditelj(c).setGroup(null).setAutoCancel(true).setContentIntent(odpri(c, ""))
                .setContentTitle(sl ? "Opomniki delujejo" : "Reminders work")
                .setContentText(sl ? "Tako te bom opomnil." : "This is how I will remind you.").build());
    }

    private static String vrsta(JSONObject d, JSONObject o) { return Shramba.seznam(d, o.optString("list")).optString("t"); }

    static void narejeno(Context c, String id) {
        JSONObject d = Shramba.beri(c), o = Shramba.stvar(d, id);
        if (o == null) return;
        try {
            // Garancija ostane na seznamu, umakne se samo obvestilo
            if (vrsta(d, o).equals("gar")) o.put("due", false);
            else o.put("done", true).put("doneAt", System.currentTimeMillis()).put("due", false).put("next", 0);
        } catch (JSONException ignored) { }
        koncaj(c, d);
    }

    static void odlozi(Context c, String id) {
        JSONObject d = Shramba.beri(c), o = Shramba.stvar(d, id);
        if (o == null) return;
        JSONObject l = Shramba.seznam(d, o.optString("list"));
        try { o.put("due", false).put("next", Casi.odlozi(System.currentTimeMillis(), l.optInt("snz", 1), l.optInt("at", 540))); } catch (JSONException ignored) { }
        koncaj(c, d);
    }

    private static void koncaj(Context c, JSONObject d) {
        Shramba.pisi(c, d);
        razporedi(c, d);
        MainActivity.osvezi();
    }

    static NotificationManager nm(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }

    static void kanal(Context c, boolean sl) {
        if (Build.VERSION.SDK_INT >= 26) nm(c).createNotificationChannel(new NotificationChannel(KANAL, sl ? "Opomniki" : "Reminders", NotificationManager.IMPORTANCE_HIGH));
    }

    @SuppressWarnings("deprecation")
    private static Notification.Builder graditelj(Context c) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, KANAL)
                : new Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        return b.setSmallIcon(R.drawable.ic_obvestilo).setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_REMINDER).setGroup(SKUPINA);
    }

    private static PendingIntent odpri(Context c, String id) {
        Intent i = new Intent(c, MainActivity.class).setAction(Intent.ACTION_VIEW).setData(Uri.parse("nepozabi:" + id)).putExtra(ODPRI, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 3, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @SuppressWarnings("deprecation")
    private static Notification.Action gumb(Context c, String napis, String akcija, String id) {
        PendingIntent p = PendingIntent.getBroadcast(c, 2, new Intent(c, Sprejemnik.class).setAction(akcija).setData(Uri.parse("nepozabi:" + id)),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(0, napis, p).build();
    }

    static String zaCas(int n, boolean sl) {
        if (n < 0) return -n + " h";
        if (!sl) return n + (n == 1 ? " day" : " days");
        return n + (n % 100 == 1 ? " dan" : n % 100 == 2 ? " dneva" : " dni");
    }

    @SuppressWarnings("deprecation")
    private static void pokazi(Context c, JSONObject d, JSONObject o, boolean vec) {
        boolean sl = Shramba.slovensko(d);
        kanal(c, sl);
        String id = o.optString("id"), ime = o.optString("name").trim();
        JSONObject l = Shramba.seznam(d, o.optString("list"));
        String sez = l.optString("name", sl ? "NePozabi" : "Badger Me"), op = o.optString("note").trim();
        int rep = Shramba.nast(d).optBoolean("nag", true) ? o.optInt("rep") : 0;
        String kdaj = rep == 0 ? "" : " · " + (sl ? rep == 1 ? "vsak dan, dokler ne potrdiš" : "spet čez " + zaCas(rep, true) : rep == 1 ? "daily until done" : "again in " + zaCas(rep, false));
        String t = l.optString("t"), kdo = o.optString("who").trim(), gumb = sl ? "Narejeno" : "Done";
        if (t.equals("gar")) {
            kdaj = " · " + (sl ? "poteče " : "expires ") + java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, sl ? new java.util.Locale("sl") : java.util.Locale.UK).format(new java.util.Date(o.optLong("exp")));
            op = "";
            gumb = sl ? "V redu" : "OK";
        } else if (t.equals("pos")) {
            if (!kdo.isEmpty()) { kdaj = " · " + kdo; op = ""; }
            gumb = sl ? "Vrnjeno" : "Returned";
        }
        Notification.Builder b = graditelj(c)
                .setContentTitle(ime.isEmpty() ? (sl ? "Poglej sliko" : "See the photo") : ime)
                .setContentText(op.isEmpty() ? sez + kdaj : op)
                .setSubText(op.isEmpty() ? null : sez)
                .setContentIntent(odpri(c, id))
                .setAutoCancel(false)
                .addAction(gumb(c, gumb, NAREJENO, id))
                .addAction(gumb(c, (sl ? "Odloži " : "Snooze ") + zaCas(l.optInt("snz", 1), sl), ODLOZI, id))
                .addAction(new Notification.Action.Builder(0, t.isEmpty() ? sl ? "Izberi čas" : "Pick time" : sl ? "Odpri" : "Open", odpri(c, id)).build());
        File f = new File(Shramba.slike(c), id + "_t.jpg");
        if (o.optBoolean("photo") && f.exists()) b.setLargeIcon(BitmapFactory.decodeFile(f.getPath()));
        if (vec && Build.VERSION.SDK_INT >= 26) b.setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
        nm(c).notify(id, 1, b.build());
    }

    private static void povzetek(Context c, JSONObject d, int n) {
        boolean sl = Shramba.slovensko(d);
        Notification.Builder b = graditelj(c).setGroupSummary(true).setAutoCancel(true)
                .setContentTitle((sl ? "Opomnikov: " : "Reminders: ") + n).setContentIntent(odpri(c, ""));
        if (Build.VERSION.SDK_INT >= 26) b.setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
        nm(c).notify(POVZETEK, 2, b.build());
    }
}
