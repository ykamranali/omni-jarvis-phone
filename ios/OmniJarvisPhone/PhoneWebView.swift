import SwiftUI
import UIKit
import WebKit

struct PhoneWebView: UIViewRepresentable {
    @ObservedObject var model: PhoneModel

    private static let bridgeJS = """
    (function () {
      function post(payload) {
        window.webkit.messageHandlers.omniJarvis.postMessage(payload);
      }
      window.OmniJarvisNative = {
        scanQr: function () { post({ action: 'scanQr' }); },
        startVoice: function () { post({ action: 'startVoice' }); },
        stopVoice: function () { post({ action: 'stopVoice' }); },
        speak: function (text) { post({ action: 'speak', text: String(text == null ? '' : text) }); },
        stopSpeaking: function () { post({ action: 'stopSpeaking' }); }
      };
    })();
    """

    func makeCoordinator() -> Coordinator {
        Coordinator(model: model)
    }

    func makeUIView(context: Context) -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.allowsInlineMediaPlayback = true

        let controller = WKUserContentController()
        controller.addUserScript(WKUserScript(
            source: Self.bridgeJS,
            injectionTime: .atDocumentStart,
            forMainFrameOnly: true,
            in: .page
        ))
        controller.add(context.coordinator, name: "omniJarvis")
        configuration.userContentController = controller

        let webView = WKWebView(frame: .zero, configuration: configuration)
        webView.backgroundColor = .black
        webView.isOpaque = false
        webView.scrollView.backgroundColor = .black
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.scrollView.bounces = false
        webView.scrollView.maximumZoomScale = 1
        webView.scrollView.minimumZoomScale = 1
        webView.scrollView.pinchGestureRecognizer?.isEnabled = false
        webView.navigationDelegate = context.coordinator
        webView.uiDelegate = context.coordinator
        webView.allowsBackForwardNavigationGestures = false
        model.webView = webView
        webView.load(URLRequest(url: PhoneModel.baseURL))
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKScriptMessageHandler, WKUIDelegate, WKNavigationDelegate {
        private weak var model: PhoneModel?

        init(model: PhoneModel) {
            self.model = model
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard message.name == "omniJarvis",
                  let body = message.body as? [String: Any],
                  let action = body["action"] as? String else {
                return
            }
            if action == "scanQr" || action == "startVoice" || action == "stopVoice"
                || action == "speak" || action == "stopSpeaking" {
                let text = body["text"] as? String ?? ""
                DispatchQueue.main.async { [weak self] in
                    guard let model = self?.model else { return }
                    switch action {
                    case "scanQr":
                        model.scanRequested()
                    case "startVoice":
                        model.voice.startVoice()
                    case "stopVoice":
                        model.voice.stopVoice()
                    case "speak":
                        model.voice.speak(text)
                    case "stopSpeaking":
                        model.voice.stopSpeaking()
                    default:
                        break
                    }
                }
            }
        }

        func webView(
            _ webView: WKWebView,
            decidePolicyFor navigationAction: WKNavigationAction,
            decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
        ) {
            guard let url = navigationAction.request.url else {
                decisionHandler(.allow)
                return
            }
            let scheme = url.scheme?.lowercased() ?? ""
            if scheme == "about" || scheme == "blob" || scheme == "data" {
                decisionHandler(.allow)
                return
            }
            if let host = url.host, PhoneModel.isAllowedHost(host) {
                decisionHandler(.allow)
                return
            }
            UIApplication.shared.open(url)
            decisionHandler(.cancel)
        }

        func webView(
            _ webView: WKWebView,
            runJavaScriptConfirmPanelWithMessage message: String,
            initiatedByFrame frame: WKFrameInfo,
            completionHandler: @escaping (Bool) -> Void
        ) {
            guard let presenter = webView.window?.rootViewController else {
                completionHandler(false)
                return
            }
            let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
            alert.addAction(UIAlertAction(title: "Cancel", style: .cancel) { _ in completionHandler(false) })
            alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler(true) })
            presenter.present(alert, animated: true)
        }

        func webView(
            _ webView: WKWebView,
            runJavaScriptAlertPanelWithMessage message: String,
            initiatedByFrame frame: WKFrameInfo,
            completionHandler: @escaping () -> Void
        ) {
            guard let presenter = webView.window?.rootViewController else {
                completionHandler()
                return
            }
            let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
            alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler() })
            presenter.present(alert, animated: true)
        }
    }
}
