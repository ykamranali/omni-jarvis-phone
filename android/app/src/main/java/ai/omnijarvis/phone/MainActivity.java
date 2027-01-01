package ai.omnijarvis.phone;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Base64;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    static final String APP_URL = "https://omnijarvis-api.omnijarvis.workers.dev/m/";
    private static final int REQ_SCAN = 41;
    private static final int REQ_VOICE = 42;
    private static final Pattern PAYLOAD = Pattern.compile("(?:^#|&)p=[A-Za-z0-9_-]{16,4096}");

    private WebView webView;
    private FrameLayout root;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private String pendingSpeech = null;
    private boolean pageReady = false;
    private String pendingShare = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        webView = new WebView(this);
        webView.setBackgroundColor(Color.BLACK);
        root.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return WindowInsets.CONSUMED;
            });
            root.requestApplyInsets();
        }

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setUserAgentString(settings.getUserAgentString() + " OmniJarvisPhone");
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setTextZoom(100);

        tts = new TextToSpeech(getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                tts.setLanguage(Locale.getDefault());
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        if ("omni-jarvis".equals(utteranceId)) notifySpoken();
                    }

                    @Override
                    public void onError(String utteranceId) {
                        if ("omni-jarvis".equals(utteranceId)) notifySpoken();
                    }
                });
                ttsReady = true;
                String pending = pendingSpeech;
                pendingSpeech = null;
                if (pending != null) {
                    tts.speak(pending, TextToSpeech.QUEUE_FLUSH, null, "omni-jarvis");
                }
            }
        });

        webView.addJavascriptInterface(new Bridge(), "OmniJarvisNative");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                pageReady = false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                if (pendingShare != null) {
                    String shared = pendingShare;
                    pendingShare = null;
                    deliverShare(shared);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                if ("https".equals(scheme) || "http".equals(scheme)) {
                    String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
                    if (isAllowedHost(host)) {
                        return false;
                    }
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    } catch (ActivityNotFoundException ignored) {
                    }
                }
                return true;
            }
        });

        handleShareIntent(getIntent());
        webView.loadUrl(APP_URL);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShareIntent(intent);
    }

    private void handleShareIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        String type = intent.getType();
        if (type == null || !type.startsWith("text/")) return;
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        CharSequence subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
        String shared = text == null ? "" : text.toString().trim();
        if (shared.isEmpty() && subject != null) shared = subject.toString().trim();
        if (shared.length() > 4000) shared = shared.substring(0, 4000);
        if (shared.isEmpty()) return;
        if (pageReady) {
            deliverShare(shared);
        } else {
            pendingShare = shared;
        }
    }

    private void deliverShare(String text) {
        if (webView == null) return;
        String js = "window.__ojShare && window.__ojShare(" + JSONObject.quote(text) + ")";
        webView.evaluateJavascript(js, null);
    }

    private void notifySpoken() {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript("window.__ojSpoken && window.__ojSpoken()", null);
            }
        });
    }

    private class Bridge {
        @JavascriptInterface
        public void scanQr() {
            runOnUiThread(() -> startActivityForResult(
                    new Intent(MainActivity.this, ScannerActivity.class), REQ_SCAN));
        }

        @JavascriptInterface
        public void startVoice() {
            runOnUiThread(() -> {
                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
                try {
                    startActivityForResult(intent, REQ_VOICE);
                } catch (ActivityNotFoundException ignored) {
                    webView.evaluateJavascript(
                            "window.__ojVoiceError && window.__ojVoiceError('Voice input is not available on this phone.')",
                            null);
                }
            });
        }

        @JavascriptInterface
        public void speak(String text) {
            if (text == null) return;
            String spoken = text.trim();
            if (spoken.isEmpty()) return;
            if (spoken.length() > 4000) spoken = spoken.substring(0, 4000);
            final String payload = spoken;
            runOnUiThread(() -> {
                if (tts == null) return;
                if (!ttsReady) {
                    pendingSpeech = payload;
                    return;
                }
                tts.speak(payload, TextToSpeech.QUEUE_FLUSH, null, "omni-jarvis");
            });
        }

        @JavascriptInterface
        public void stopSpeaking() {
            runOnUiThread(() -> {
                pendingSpeech = null;
                if (tts != null) tts.stop();
            });
        }

        @JavascriptInterface
        public void saveFile(String name, String mime, String base64) {
            if (name == null || base64 == null || base64.isEmpty()) return;
            final String safe = sanitizeFileName(name);
            if (safe.isEmpty()) return;
            final byte[] bytes;
            try {
                bytes = Base64.decode(base64, Base64.DEFAULT);
            } catch (Exception err) {
                toast("Could not save that file.");
                return;
            }
            if (bytes.length == 0 || bytes.length > 8 * 1024 * 1024) {
                toast("Could not save that file.");
                return;
            }
            final String type = (mime == null || mime.trim().isEmpty()) ? "application/octet-stream" : mime.trim();
            runOnUiThread(() -> {
                try {
                    String where;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.MediaColumns.DISPLAY_NAME, safe);
                        values.put(MediaStore.MediaColumns.MIME_TYPE, type);
                        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                        if (uri == null) throw new IOException("insert failed");
                        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                            if (out == null) throw new IOException("no stream");
                            out.write(bytes);
                        }
                        where = "Downloads/" + safe;
                    } else {
                        File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                        if (dir == null) dir = new File(getFilesDir(), "downloads");
                        if (!dir.exists() && !dir.mkdirs()) throw new IOException("mkdir failed");
                        File file = new File(dir, safe);
                        try (FileOutputStream out = new FileOutputStream(file)) {
                            out.write(bytes);
                        }
                        where = file.getAbsolutePath();
                    }
                    toast("Saved " + where);
                } catch (Exception err) {
                    toast("Could not save that file.");
                }
            });
        }
    }

    private void toast(String message) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show());
    }

    static String sanitizeFileName(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        String stem = trimmed.length() > 100 ? trimmed.substring(0, 100) : trimmed;
        for (int i = 0; i < stem.length(); i++) {
            char c = stem.charAt(i);
            if (c < 32 || c == 127) continue;
            if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') {
                out.append('_');
            } else {
                out.append(c);
            }
        }
        String cleaned = out.toString().trim();
        while (cleaned.startsWith(".")) cleaned = cleaned.substring(1);
        return cleaned.isEmpty() ? "file" : cleaned;
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (root != null) root.requestApplyInsets();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SCAN) {
            if (resultCode == RESULT_OK && data != null) {
                String text = data.getStringExtra(ScannerActivity.EXTRA_TEXT);
                if (text != null) {
                    String url = normalizePairUrl(text);
                    if (url != null) {
                        webView.loadUrl(url);
                    } else {
                        setPairStatus("That QR code is not an Omni Jarvis pairing code.");
                    }
                } else {
                    String error = data.getStringExtra(ScannerActivity.EXTRA_ERROR);
                    if (error != null && !error.isEmpty()) {
                        setPairStatus(error);
                    }
                }
            }
        } else if (requestCode == REQ_VOICE) {
            String spoken = null;
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (results != null && !results.isEmpty()) {
                    spoken = results.get(0);
                }
            }
            if (spoken != null && !spoken.trim().isEmpty()) {
                webView.evaluateJavascript(
                        "window.__ojVoiceResult && window.__ojVoiceResult(" + JSONObject.quote(spoken) + ")",
                        null);
            } else {
                webView.evaluateJavascript("window.__ojVoiceError && window.__ojVoiceError('')", null);
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
            ttsReady = false;
        }
        super.onDestroy();
    }

    private void setPairStatus(String message) {
        String js = "(function(){var el=document.getElementById('pair-status');if(el){el.textContent="
                + JSONObject.quote(message) + ";el.classList.add('error');}})();";
        webView.evaluateJavascript(js, null);
    }

    private static boolean isAllowedHost(String host) {
        if (host.isEmpty()) return false;
        return host.equals("omnijarvis-api.omnijarvis.workers.dev")
                || host.endsWith(".omnijarvis.workers.dev")
                || host.endsWith(".omnijarvis.vercel.app")
                || host.equals("localhost")
                || host.equals("127.0.0.1");
    }

    static String normalizePairUrl(String raw) {
        if (raw == null) return null;
        String text = raw.trim();
        if (text.isEmpty() || text.length() > 8192) return null;
        Uri uri = Uri.parse(text);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        boolean local = host.equals("localhost") || host.equals("127.0.0.1");
        boolean secure = "https".equals(scheme) || ("http".equals(scheme) && local);
        if (!secure || !isAllowedHost(host)) return null;
        String path = uri.getPath();
        if (path == null || !(path.equals("/m") || path.equals("/m/") || path.startsWith("/m/"))) return null;
        String fragment = uri.getEncodedFragment();
        if (fragment == null || !PAYLOAD.matcher("#" + fragment).find()) return null;
        return text;
    }
}
