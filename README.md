# Omni Jarvis — Phone apps

Native shells for the Omni Jarvis phone companion. Both apps load the live companion page at
`https://omnijarvis-api.omnijarvis.workers.dev/m/` and add what a mobile browser cannot do
reliably on its own: an in-app QR scanner for pairing, native voice input (speech to text) and
native spoken replies (text to speech).

- **Android** (`android/`): Java WebView app, package `ai.omnijarvis.phone`, minSdk 26, targetSdk 35, QR
  decoding with ZXing core, `RecognizerIntent` voice input and `TextToSpeech` replies, no third-party UI
  frameworks.
- **iOS** (`ios/`): SwiftUI + WKWebView app generated with XcodeGen, bundle id `ai.omnijarvis.phone`,
  iOS 15+, AVFoundation QR scanner, `SFSpeechRecognizer` + `AVAudioEngine` voice input and
  `AVSpeechSynthesizer` replies.

## Builds

GitHub Actions builds both artifacts on every push (`.github/workflows/build.yml`):

| Artifact | Runner | Notes |
| --- | --- | --- |
| `OmniJarvis-Phone-<version>.apk` | `ubuntu-latest` | Release build signed with the `ANDROID_KEYSTORE_*` repository secrets (zipalign + apksigner), self-signed |
| `OmniJarvis-Phone-<version>-unsigned.ipa` | `macos-15` | `CODE_SIGNING_ALLOWED=NO` build packaged as `Payload/OmniJarvisPhone.app`; unsigned |

Repository secrets required: `ANDROID_KEYSTORE_BASE64` (base64 of the PKCS#12 keystore),
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

The version comes from `version.txt` at the repository root. Bump it to release a matching build.

## Install

**Android:** copy the APK to the phone, allow install from this source when asked, then open Omni
Jarvis → **Scan QR code**, point at the QR in Omni Jarvis on the PC → Settings → Phone, and approve on
the PC. The APK is self-signed (not Play Store verified), so Android shows the usual "unknown
developer" prompt.

**iPhone:** the companion already installs from Safari via **Share → Add to Home Screen**. The IPA is
unsigned, so it needs a sideload tool with a signing identity (for example Sideloadly or AltStore with
a free Apple ID); App Store / TestFlight distribution needs an Apple Developer Program membership.

## Signing notes

The Android update path requires every future APK to be signed with the same keystore. Keep the
keystore and passwords safe; losing them means existing installs must be uninstalled before they can
install a new build. The iOS IPA is unsigned on purpose: no Apple Developer certificate is involved.
