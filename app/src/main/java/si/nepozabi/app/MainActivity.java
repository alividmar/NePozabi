package si.nepozabi.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Prikaže vmesnik (assets/index.html) in ga poveže s shrambo, kamero in opomniki. */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";     // Googlov naslov, rezerviran za vsebino aplikacij
    private static final int SLIKA = 1, IZVOZ = 2, UVOZ = 3, KAMERA = 4, OBVESTILA = 5;

    private static MainActivity zivi;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final String token = UUID.randomUUID().toString();
    private WebView web;
    private FrameLayout root;
    private ValueCallback<Uri[]> picker;
    private PermissionRequest kamera;
    private String odpri;

    @SuppressLint("SetJavaScriptEnabled")
    @SuppressWarnings("deprecation")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        // Android 15 riše pod sistemskima vrsticama in tipkovnico: odmakni vsebino
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        setContentView(root);
        barve(true);
        if (b == null) vzemi(getIntent());

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Most(), "NePozabiNative");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String p = String.valueOf(u.getPath());
                if (HOST.equals(u.getHost())) {
                    if (r.isForMainFrame() && p.equals("/index.html")) return stran();
                    if (p.startsWith("/slike/") && Shramba.IME.matcher(p.substring(7)).matches()) {
                        try { return new WebResourceResponse("image/jpeg", null, new FileInputStream(new File(Shramba.slike(MainActivity.this), p.substring(7)))); }
                        catch (IOException ignored) { }
                    }
                }
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !HOST.equals(r.getUrl().getHost()); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = cb;
                if (zazeni(new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), SLIKA)) return true;
                picker = null;
                return false;
            }
            @Override public void onPermissionRequest(PermissionRequest r) {
                h.post(() -> {
                    boolean video = false;
                    for (String x : r.getResources()) video |= PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(x);
                    if (!video || !HOST.equals(r.getOrigin().getHost())) { r.deny(); return; }
                    if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) dovoli(r);
                    else { kamera = r; requestPermissions(new String[]{Manifest.permission.CAMERA}, KAMERA); }
                });
            }
        });
        web.loadUrl("https://" + HOST + "/index.html");
    }

    private void dovoli(PermissionRequest r) {
        try { r.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE}); } catch (IllegalStateException ignored) { }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        if (req == KAMERA && kamera != null) {
            if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) dovoli(kamera);
            else try { kamera.deny(); } catch (IllegalStateException ignored) { }
            kamera = null;
        }
        if (req == OBVESTILA) poslji();
    }

    /** Barvi sistemskih vrstic; kamera in temna tema sta temni. */
    @SuppressWarnings("deprecation")
    private void barve(boolean temno) {
        int bg = temno ? 0xFF111816 : 0xFFF5F7F6;
        root.setBackgroundColor(bg);
        web.setBackgroundColor(bg);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(Build.VERSION.SDK_INT >= 26 || temno ? bg : 0xFF000000);   // Android 7 zna samo svetle gumbe
        getWindow().getDecorView().setSystemUiVisibility(temno ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    private WebResourceResponse stran() {
        try (InputStream in = getAssets().open("index.html")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            String html = new String(o.toByteArray(), StandardCharsets.UTF_8)
                    .replaceFirst("<head>", "<head><script>window.NPN={t:'" + token + "',v:'" + v + "'}</script>");
            return new WebResourceResponse("text/html", "utf-8", new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { return null; }
    }

    // ───────── Stanje za vmesnik ─────────
    static void osvezi() { if (zivi != null) zivi.poslji(); }

    private void js(String s) { if (web != null) web.evaluateJavascript(s, null); }

    private void poslji() {
        JSONObject i = new JSONObject();
        try {
            NotificationManager nm = Opomniki.nm(this);
            NotificationChannel k = Build.VERSION.SDK_INT >= 26 ? nm.getNotificationChannel(Opomniki.KANAL) : null;
            boolean kanal = Build.VERSION.SDK_INT < 26 || k == null || k.getImportance() != NotificationManager.IMPORTANCE_NONE;
            i.put("notif", nm.areNotificationsEnabled() && kanal);
            i.put("dnd", nm.getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL);
            i.put("bat", ((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName()));
        } catch (JSONException ignored) { }
        // Podatke predamo kot niz, da imena ne morejo postati koda
        JSONObject d = Shramba.beri(this);
        js("window.natData&&natData(" + (d == null ? "null" : JSONObject.quote(d.toString()).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")) + "," + i + ")");
        if (odpri != null) { js("window.natOpen&&natOpen(" + JSONObject.quote(odpri) + ")"); odpri = null; }
    }

    private void vzemi(Intent i) { if (i != null && i.hasExtra(Opomniki.ODPRI)) odpri = i.getStringExtra(Opomniki.ODPRI); }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); vzemi(i); }
    @Override protected void onStart() { super.onStart(); zivi = this; web.onResume(); }
    @Override protected void onResume() { super.onResume(); Opomniki.sprozi(this, false); poslji(); js("window.natShow&&natShow()"); }
    @Override protected void onPause() { js("window.natHide&&natHide()"); super.onPause(); }
    @Override protected void onStop() { web.onPause(); super.onStop(); }
    @Override protected void onDestroy() {
        if (zivi == this) zivi = null;
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        web.evaluateJavascript("window.natBack?natBack():false", r -> { if (!"true".equals(r)) moveTaskToBack(true); });
    }

    private boolean zazeni(Intent i, int req) {
        try { if (req > 0) startActivityForResult(i, req); else startActivity(i); return true; }
        catch (ActivityNotFoundException e) { return false; }
    }

    private void sporoci(String sl, String en) { Toast.makeText(this, Shramba.slovensko(Shramba.beri(this)) ? sl : en, Toast.LENGTH_LONG).show(); }

    @Override
    protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d);
        Uri u = res == RESULT_OK && d != null ? d.getData() : null;
        if (req == SLIKA && picker != null) {
            picker.onReceiveValue(u == null ? null : new Uri[]{u});
            picker = null;
        } else if (req == IZVOZ && u != null) {
            try (OutputStream o = getContentResolver().openOutputStream(u, "wt")) {
                Shramba.izvozi(this, o);
                sporoci("Kopija je shranjena", "Backup saved");
            } catch (IOException | RuntimeException e) { sporoci("Shranjevanje ni uspelo", "Saving failed"); }
        } else if (req == UVOZ && u != null) {
            try (InputStream in = getContentResolver().openInputStream(u)) {
                Shramba.uvozi(this, in);
                Opomniki.razporedi(this, Shramba.beri(this));
                sporoci("Podatki so obnovljeni", "Data restored");
                poslji();
            } catch (IOException | RuntimeException e) { sporoci("To ni kopija aplikacije NePozabi", "This is not a Badger Me backup"); }
        }
    }

    /** Ukazi iz vmesnika. */
    private class Most {
        @JavascriptInterface
        public void call(String t, String cmd, String json) {
            if (!token.equals(t)) return;
            h.post(() -> { try { run(cmd, new JSONObject(json)); } catch (JSONException ignored) { } });
        }
    }

    private void run(String cmd, JSONObject o) throws JSONException {
        if (isFinishing() || web == null) return;
        switch (cmd) {
            case "sync":
                Shramba.pocisti(this, Shramba.beri(this));
                poslji();
                break;
            case "save":
                if (Shramba.pisi(this, o)) Opomniki.razporedi(this, o);
                else sporoci("Shranjevanje ni uspelo. Preveri prostor na telefonu.", "Saving failed. Check free space.");
                break;
            case "photo":
                try {
                    String id = o.getString("id");
                    Shramba.shraniSliko(this, id + ".jpg", Base64.decode(o.getString("b"), Base64.DEFAULT));
                    Shramba.shraniSliko(this, id + "_t.jpg", Base64.decode(o.getString("t"), Base64.DEFAULT));
                    js("window.natPhoto&&natPhoto(" + JSONObject.quote(id) + ")");
                } catch (IOException | IllegalArgumentException e) { sporoci("Slike ni bilo mogoče shraniti", "Could not save the photo"); }
                break;
            case "notif":       // dovoljenje za obvestila, šele ko nastane prvi opomnik
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, OBVESTILA);
                break;
            case "notifset":
                Intent n = Build.VERSION.SDK_INT >= 26 ? new Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", getPackageName())
                        : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                zazeni(n, 0);
                break;
            case "appset": zazeni(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())), 0); break;
            case "test": Opomniki.nastaviPreizkus(this); break;
            case "url":
                Uri u = Uri.parse(o.optString("u"));
                if ("https".equals(u.getScheme())) zazeni(new Intent(Intent.ACTION_VIEW, u), 0);
                break;
            case "bat": zazeni(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), 0); break;
            case "bar": barve(o.optBoolean("dark")); break;
            case "share":
                Intent s = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, o.optString("text"));
                String b = o.optString("b");
                if (b.isEmpty()) s.setType("text/plain");
                else try (FileOutputStream f = new FileOutputStream(Deljenje.datoteka(this, o.optBoolean("pdf")))) {
                    f.write(Base64.decode(b, Base64.DEFAULT));
                    Uri naslov = o.optBoolean("pdf") ? Deljenje.RACUN : Deljenje.NASLOV;
                    s.setType(o.optBoolean("pdf") ? "application/pdf" : "image/jpeg").putExtra(Intent.EXTRA_STREAM, naslov).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    s.setClipData(ClipData.newRawUri("", naslov));
                } catch (IOException | IllegalArgumentException e) { s.setType("text/plain"); }
                zazeni(Intent.createChooser(s, null), 0);
                break;
            case "export":
                zazeni(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, "nepozabi-kopija.zip"), IZVOZ);
                break;
            case "import":
                zazeni(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), UVOZ);
                break;
            default:
        }
    }
}
