import SwiftUI

struct ContentView: View {
    @StateObject private var model = PhoneModel()

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            PhoneWebView(model: model)
        }
        .preferredColorScheme(.dark)
        .sheet(isPresented: $model.presentingScanner) {
            QrScannerView(
                onCode: { code in
                    model.presentingScanner = false
                    model.openScanned(code)
                },
                onCancel: { model.presentingScanner = false }
            )
            .preferredColorScheme(.dark)
        }
    }
}
