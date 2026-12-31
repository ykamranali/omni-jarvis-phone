import Combine
import Foundation
import WebKit

final class PhoneModel: ObservableObject {
    static let baseURL = URL(string: "https://omnijarvis-api.omnijarvis.workers.dev/m/")!
    static let allowedHostSuffixes = [".omnijarvis.workers.dev", ".omnijarvis.vercel.app"]

    @Published var presentingScanner = false
    let voice = VoiceController()
    weak var webView: WKWebView? {
        didSet { voice.webView = webView }
    }

    func scanRequested() {
        presentingScanner = true
    }

    func openScanned(_ raw: String) {
        guard let url = PhoneModel.pairURL(from: raw) else {
            showPairError("That QR code is not an Omni Jarvis pairing code.")
            return
        }
        webView?.load(URLRequest(url: url))
    }

    func showPairError(_ message: String) {
        let js = "(function(){var el=document.getElementById('pair-status');if(el){el.textContent="
            + PhoneModel.jsQuote(message)
            + ";el.classList.add('error');}})();"
        webView?.evaluateJavaScript(js, completionHandler: nil)
    }

    static func pairURL(from raw: String) -> URL? {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard text.count <= 8192, let url = URL(string: text), let scheme = url.scheme?.lowercased() else {
            return nil
        }
        let host = (url.host ?? "").lowercased()
        let isLocal = host == "localhost" || host == "127.0.0.1"
        let secure = scheme == "https" || (scheme == "http" && isLocal)
        guard secure else { return nil }
        guard isAllowedHost(host) else { return nil }
        let path = url.path
        guard path == "/m" || path.hasPrefix("/m/") else { return nil }
        guard let fragment = url.fragment else { return nil }
        let pattern = "(?:^#|&)p=[A-Za-z0-9_-]{16,4096}"
        guard ("#" + fragment).range(of: pattern, options: .regularExpression) != nil else { return nil }
        return url
    }

    static func isAllowedHost(_ host: String) -> Bool {
        let lower = host.lowercased()
        if lower == "localhost" || lower == "127.0.0.1" { return true }
        return lower == "omnijarvis-api.omnijarvis.workers.dev"
            || allowedHostSuffixes.contains(where: { lower.hasSuffix($0) })
    }

    static func jsQuote(_ value: String) -> String {
        guard let data = try? JSONSerialization.data(withJSONObject: [value], options: []),
              let array = String(data: data, encoding: .utf8),
              array.count >= 2 else {
            return "\"\""
        }
        let start = array.index(after: array.startIndex)
        let end = array.index(before: array.endIndex)
        return String(array[start..<end])
    }
}
