# Release build is not minified. Keep the JS bridge reachable if minification is enabled later.
-keepclassmembers class ai.omnijarvis.phone.MainActivity$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
