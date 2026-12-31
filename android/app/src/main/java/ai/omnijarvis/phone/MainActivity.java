package ai.omnijarvis.phone;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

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

        webView.loadUrl(APP_URL);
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
