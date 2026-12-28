package si.nepozabi.app;

import java.util.Calendar;

/** Računanje časov opomnikov. Ponavljanje: 0 = brez, pozitivno = na toliko dni, negativno = na toliko ur. */
final class Casi {
    static final long URA = 3600_000L;

    private Casi() { }

    /** Če čas pade v nočno tišino, ga prestavi na njen konec. from in to sta minuti dneva. */
    static long tiho(long t, boolean on, int from, int to) {
        if (!on || from == to) return t;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        int m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        boolean noc = from < to ? m >= from && m < to : m >= from || m < to;
        if (!noc) return t;
        if (from > to && m >= from) c.add(Calendar.DAY_OF_MONTH, 1);
        ura(c, to);
        return c.getTimeInMillis();
    }

    /** Naslednja ponovitev po trenutku now ali 0, če se opomnik ne ponavlja. Ura dneva ostane enaka tudi ob premiku ure. */
    static long naslednji(long base, long now, int rep) {
        if (rep == 0) return 0;
        if (rep < 0) {
            long korak = -rep * URA;
            return base > now ? base : base + ((now - base) / korak + 1) * korak;
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(base);
        int m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        while (c.getTimeInMillis() <= now) {
            c.add(Calendar.DAY_OF_MONTH, rep);
            ura(c, m);
        }
        return c.getTimeInMillis();
    }

    /** Odlog: za ure od zdaj ali za dni ob običajni uri seznama. */
    static long odlozi(long now, int za, int at) {
        if (za < 0) return now - za * URA;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.add(Calendar.DAY_OF_MONTH, Math.max(1, za));
        ura(c, at);
        return c.getTimeInMillis();
    }

    private static void ura(Calendar c, int min) {
        c.set(Calendar.HOUR_OF_DAY, min / 60);
        c.set(Calendar.MINUTE, min % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
    }
}
