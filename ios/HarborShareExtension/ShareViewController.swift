import HarborCore
import SwiftUI
import UIKit

@objc(ShareViewController)
final class ShareViewController: UIViewController {
    private var hostingController: UIHostingController<ShareExtensionView>?

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .clear

        let model = ShareExtensionModel()
        let rootView = ShareExtensionView(
            model: model,
            onDownload: { [weak self] urlString, choice in
                SharedInboxStore.enqueue(url: urlString, choice: choice)
                self?.openHostApp(urlString: urlString, choice: choice)
                self?.complete()
            },
            onCancel: { [weak self] in
                self?.extensionContext?.cancelRequest(withError: HarborError.canceled)
            }
        )
        let host = UIHostingController(rootView: rootView)
        host.view.backgroundColor = .clear
        addChild(host)
        view.addSubview(host.view)
        host.view.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            host.view.topAnchor.constraint(equalTo: view.topAnchor),
            host.view.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            host.view.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            host.view.trailingAnchor.constraint(equalTo: view.trailingAnchor),
        ])
        host.didMove(toParent: self)
        hostingController = host

        extractSharedLink(into: model)
    }

    private func extractSharedLink(into model: ShareExtensionModel) {
        guard let items = extensionContext?.inputItems as? [NSExtensionItem] else {
            model.finish(with: nil)
            return
        }
        let providers = items.compactMap(\.attachments).flatMap { $0 }
        Task {
            for provider in providers {
                if provider.canLoadObject(ofClass: URL.self),
                   let url = await Self.loadURL(from: provider) {
                    let text = url.absoluteString
                    let cleaned = AutoClipboardEngine.extractClipboardLink(from: text)?.url ?? text
                    await MainActor.run { model.finish(with: cleaned) }
                    return
                }
                if provider.canLoadObject(ofClass: String.self),
                   let text = await Self.loadString(from: provider) {
                    let extracted = AutoClipboardEngine.extractClipboardLink(from: text)?.url
                        ?? AutoClipboardEngine.extractURLs(from: text).first
                    await MainActor.run { model.finish(with: extracted) }
                    return
                }
            }
            await MainActor.run { model.finish(with: nil) }
        }
    }

    private static func loadURL(from provider: NSItemProvider) async -> URL? {
        await withCheckedContinuation { continuation in
            _ = provider.loadObject(ofClass: URL.self) { object, _ in
                continuation.resume(returning: object)
            }
        }
    }

    private static func loadString(from provider: NSItemProvider) async -> String? {
        await withCheckedContinuation { continuation in
            _ = provider.loadObject(ofClass: String.self) { object, _ in
                continuation.resume(returning: object)
            }
        }
    }

    private func openHostApp(urlString: String, choice: XMediaChoice) {
        guard let deepLink = SharedInboxStore.makeDeepLink(url: urlString, choice: choice, autoStart: true) else {
            return
        }
        var responder: UIResponder? = self
        while let current = responder {
            if let application = current as? UIApplication {
                application.open(deepLink, options: [:], completionHandler: nil)
                break
            }
            responder = current.next
        }
    }

    private func complete() {
        extensionContext?.completeRequest(returningItems: nil)
    }
}

@MainActor
@Observable
final class ShareExtensionModel {
    var extractedURL: String = ""
    var choice: XMediaChoice = .auto
    var isLoading: Bool = true

    func finish(with url: String?) {
        extractedURL = url ?? ""
        isLoading = false
    }
}

struct ShareExtensionView: View {
    @Bindable var model: ShareExtensionModel
    let onDownload: (String, XMediaChoice) -> Void
    let onCancel: () -> Void
    @Environment(\.colorScheme) private var colorScheme
    @Namespace private var namespace

    private var accent: Color {
        colorScheme == .dark
            ? Color(red: 0.294, green: 0.831, blue: 0.647)
            : Color(red: 0.118, green: 0.420, blue: 0.322)
    }

    var body: some View {
        VStack(spacing: 18) {
            Capsule()
                .fill(Color.secondary.opacity(0.35))
                .frame(width: 40, height: 5)
                .padding(.top, 10)

            HStack {
                Text("Save with Harbor")
                    .font(.headline)
                Spacer()
                Button("Cancel", action: onCancel)
                    .font(.subheadline)
            }

            if model.isLoading {
                ProgressView("Reading link…")
                    .padding(.vertical, 24)
            } else if model.extractedURL.isEmpty {
                ContentUnavailableView("No HTTPS Link Found", systemImage: "link.badge.plus")
                    .padding(.vertical, 8)
            } else {
                Text(model.extractedURL)
                    .font(.caption.monospaced())
                    .lineLimit(3)
                    .truncationMode(.middle)
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                GlassEffectContainer(spacing: 8) {
                    HStack(spacing: 8) {
                        ForEach(XMediaChoice.allCases) { option in
                            let selected = model.choice == option
                            Button {
                                withAnimation(.bouncy(duration: 0.3)) {
                                    model.choice = option
                                }
                            } label: {
                                VStack(spacing: 4) {
                                    Image(systemName: option.systemImage)
                                        .font(.subheadline.weight(.semibold))
                                    Text(option.rawValue.capitalized)
                                        .font(.caption.weight(selected ? .semibold : .medium))
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 8)
                                .foregroundStyle(selected ? (colorScheme == .dark ? Color(red: 0.03, green: 0.14, blue: 0.10) : .white) : .primary)
                                .glassEffect(
                                    selected ? .regular.tint(accent).interactive() : .regular.interactive(),
                                    in: .rect(cornerRadius: 14)
                                )
                                .glassEffectID(selected ? "share-sel" : "share-\(option.rawValue)", in: namespace)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                Button {
                    onDownload(model.extractedURL, model.choice)
                } label: {
                    Label("Add to Queue", systemImage: "arrow.down.circle.fill")
                        .font(.headline)
                        .foregroundStyle(colorScheme == .dark ? Color(red: 0.03, green: 0.14, blue: 0.10) : .white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.glassProminent)
                .tint(accent)
                .controlSize(.large)
            }

            Spacer(minLength: 4)
        }
        .padding(.horizontal, 18)
        .padding(.bottom, 18)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 28, style: .continuous))
        .padding(12)
    }
}
