import Combine
import SwiftUI
import UIKit

private final class KeyboardObserver: ObservableObject {
    @Published var height: CGFloat = 0
    private var cancellables = Set<AnyCancellable>()

    init() {
        let center = NotificationCenter.default
        center.publisher(for: UIResponder.keyboardWillChangeFrameNotification)
            .sink { [weak self] note in
                guard let self = self,
                      let frame = (note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? NSValue)?.cgRectValue else {
                    return
                }
                let screenHeight = UIScreen.main.bounds.height
                let overlap = max(0, screenHeight - frame.minY)
                self.height = frame.minY >= screenHeight ? 0 : overlap
            }
            .store(in: &cancellables)
        center.publisher(for: UIResponder.keyboardWillHideNotification)
            .sink { [weak self] _ in self?.height = 0 }
            .store(in: &cancellables)
    }
}

struct ContentView: View {
    @StateObject private var model = PhoneModel()
    @StateObject private var keyboard = KeyboardObserver()

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            PhoneWebView(model: model)
                .padding(.bottom, keyboard.height)
                .ignoresSafeArea(.container, edges: .all)
        }
        .ignoresSafeArea(.keyboard)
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
