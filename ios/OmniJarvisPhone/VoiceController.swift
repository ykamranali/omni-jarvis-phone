import AVFoundation
import Foundation
import Speech
import WebKit

final class VoiceController: NSObject, AVSpeechSynthesizerDelegate {
    weak var webView: WKWebView?

    private let synthesizer = AVSpeechSynthesizer()
    private let audioEngine = AVAudioEngine()
    private var recognitionRequest: SFSpeechAudioBufferRecognitionRequest?
    private var recognitionTask: SFSpeechRecognitionTask?
    private var isListening = false
    private var tapInstalled = false

    override init() {
        super.init()
        synthesizer.delegate = self
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        emitSpoken()
    }

    private func emitSpoken() {
        DispatchQueue.main.async { [weak self] in
            self?.webView?.evaluateJavaScript(
                "window.__ojSpoken && window.__ojSpoken()",
                completionHandler: nil
            )
        }
    }

    func startVoice() {
        DispatchQueue.main.async { [weak self] in
            self?.beginRecognition()
        }
    }

    func stopVoice() {
        DispatchQueue.main.async { [weak self] in
            self?.finishRecognition(notify: false, text: nil, error: nil)
        }
    }

    func speak(_ text: String) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let spoken = String(trimmed.prefix(4000))
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            self.stopSpeakingNow()
            do {
                let session = AVAudioSession.sharedInstance()
                try session.setCategory(.playback, mode: .spokenAudio, options: [.duckOthers])
                try session.setActive(true, options: [])
            } catch {
            }
            let utterance = AVSpeechUtterance(string: spoken)
            if let language = Locale.preferredLanguages.first,
               let voice = AVSpeechSynthesisVoice(language: language) {
                utterance.voice = voice
            }
            utterance.rate = AVSpeechUtteranceDefaultSpeechRate
            self.synthesizer.speak(utterance)
        }
    }

    func stopSpeaking() {
        DispatchQueue.main.async { [weak self] in
            self?.stopSpeakingNow()
        }
    }

    private func stopSpeakingNow() {
        if synthesizer.isSpeaking || synthesizer.isPaused {
            synthesizer.stopSpeaking(at: .immediate)
        }
    }

    private func beginRecognition() {
        guard !isListening else { return }
        guard let recognizer = SFSpeechRecognizer(locale: Locale.current) ?? SFSpeechRecognizer(),
              recognizer.isAvailable else {
            emitError("Speech recognition is not available right now.")
            return
        }
        SFSpeechRecognizer.requestAuthorization { [weak self] status in
            DispatchQueue.main.async {
                guard let self = self else { return }
                guard status == .authorized else {
                    self.emitError("Allow Speech Recognition in Settings to use voice input.")
                    return
                }
                AVAudioSession.sharedInstance().requestRecordPermission { granted in
                    DispatchQueue.main.async {
                        guard granted else {
                            self.emitError("Allow Microphone access in Settings to use voice input.")
                            return
                        }
                        self.startEngine(with: recognizer)
                    }
                }
            }
        }
    }

    private func startEngine(with recognizer: SFSpeechRecognizer) {
        guard !isListening else { return }
        stopSpeakingNow()
        stopEngine()

        let input = audioEngine.inputNode
        let format = input.outputFormat(forBus: 0)
        guard format.sampleRate > 0, format.channelCount > 0 else {
            emitError("Microphone input is not available on this device.")
            return
        }

        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.record, mode: .measurement, options: [.duckOthers])
            try session.setActive(true, options: .notifyOthersOnDeactivation)
        } catch {
            emitError("Could not start the microphone.")
            return
        }

        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = false
        request.taskHint = .dictation
        recognitionRequest = request

        input.installTap(onBus: 0, bufferSize: 1024, format: format) { [weak request] buffer, _ in
            request?.append(buffer)
        }
        tapInstalled = true

        audioEngine.prepare()
        do {
            try audioEngine.start()
        } catch {
            emitError("Could not start the microphone.")
            return
        }
        isListening = true

        recognitionTask = recognizer.recognitionTask(with: request) { [weak self] result, error in
            DispatchQueue.main.async {
                guard let self = self, self.isListening else { return }
                if let result = result, result.isFinal {
                    self.finishRecognition(notify: true, text: result.bestTranscription.formattedString, error: nil)
                } else if let error = error {
                    let ns = error as NSError
                    if ns.domain == "kAFAssistantErrorDomain" && ns.code == 216 { return }
                    self.finishRecognition(notify: true, text: nil, error: "Voice input failed. Try again.")
                }
            }
        }
    }

    private func finishRecognition(notify: Bool, text: String?, error: String?) {
        stopEngine()
        guard notify else { return }
        if let text = text, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            emitResult(text)
        } else {
            emitError(error ?? "")
        }
    }

    private func stopEngine() {
        isListening = false
        if audioEngine.isRunning {
            audioEngine.stop()
        }
        if tapInstalled {
            audioEngine.inputNode.removeTap(onBus: 0)
            tapInstalled = false
        }
        recognitionRequest?.endAudio()
        recognitionRequest = nil
        recognitionTask?.cancel()
        recognitionTask = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    private func emitResult(_ text: String) {
        webView?.evaluateJavaScript(
            "window.__ojVoiceResult && window.__ojVoiceResult(\(PhoneModel.jsQuote(text)))",
            completionHandler: nil
        )
    }

    private func emitError(_ message: String) {
        webView?.evaluateJavaScript(
            "window.__ojVoiceError && window.__ojVoiceError(\(PhoneModel.jsQuote(message)))",
            completionHandler: nil
        )
    }
}
