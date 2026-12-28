import AVKit
import HarborCore
import ImageIO
import SwiftUI
import UIKit

/// Full-bleed media detail screen with native zoom navigation transition,
/// AVPlayer video/audio playback, animated GIF rendering, zoomable images,
/// and a floating Liquid Glass action bar.
struct MediaDetailView: View {
    let item: LibraryMediaItem

    @Environment(AppCoordinator.self) private var coordinator
    @Environment(MediaLibraryStore.self) private var libraryStore
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme

    @State private var player: AVPlayer?
    @State private var showInfoSheet: Bool = false
    @State private var isSavingToPhotos: Bool = false
    @State private var savedSuccessTick: Int = 0
    @State private var imageScale: CGFloat = 1.0
    @State private var showDeleteConfirm: Bool = false

    private var fileURL: URL {
        libraryStore.fileURL(for: item)
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            mediaContent
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .navigationTitle(item.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackgroundVisibility(.hidden, for: .navigationBar)
        .toolbarColorScheme(.dark, for: .navigationBar)
        .safeAreaInset(edge: .bottom) {
            floatingGlassActionBar
                .padding(.bottom, 12)
                .padding(.horizontal, 16)
        }
        .sheet(isPresented: $showInfoSheet) {
            mediaInfoSheet
        }
        .confirmationDialog("Delete this file?", isPresented: $showDeleteConfirm, titleVisibility: .visible) {
            Button("Delete", role: .destructive) {
                libraryStore.delete(item)
                dismiss()
            }
            Button("Cancel", role: .cancel) {}
        }
        .sensoryFeedback(.success, trigger: savedSuccessTick) { _, _ in
            coordinator.settingsStore.settings.hapticsEnabled
        }
        .onAppear {
            if item.mediaKind == .video || item.mediaKind == .audio {
                let p = AVPlayer(url: fileURL)
                self.player = p
                p.play()
            }
        }
        .onDisappear {
            player?.pause()
            player = nil
        }
    }

    @ViewBuilder
    private var mediaContent: some View {
        switch item.mediaKind {
        case .video:
            if let player {
                VideoPlayer(player: player)
                    .ignoresSafeArea()
            } else {
                ProgressView().tint(.white)
            }

        case .audio:
            VStack(spacing: 24) {
                ZStack {
                    Circle()
                        .fill(Color(red: 0.16, green: 0.42, blue: 0.34).opacity(0.35))
                        .frame(width: 180, height: 180)
                    Image(systemName: "waveform")
                        .font(.system(size: 64, weight: .semibold))
                        .foregroundStyle(Color(red: 0.49, green: 0.94, blue: 0.78))
                        .symbolEffect(.variableColor.iterative)
                }
                VStack(spacing: 6) {
                    Text(item.title)
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                    if !item.author.isEmpty {
                        Text(item.author)
                            .font(.subheadline)
                            .foregroundStyle(.white.opacity(0.7))
                    }
                }
                .padding(.horizontal, 24)

                if let player {
                    VideoPlayer(player: player)
                        .frame(height: 64)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .padding(.horizontal, 24)
                }
            }

        case .image:
            if let image = UIImage(contentsOfFile: fileURL.path) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .scaleEffect(imageScale)
                    .gesture(
                        MagnifyGesture()
                            .onChanged { value in
                                imageScale = min(max(value.magnification, 1.0), 4.0)
                            }
                            .onEnded { _ in
                                withAnimation(HarborMotion.snappy) {
                                    imageScale = max(1.0, min(imageScale, 3.0))
                                }
                            }
                    )
                    .onTapGesture(count: 2) {
                        withAnimation(HarborMotion.snappy) {
                            imageScale = imageScale > 1.2 ? 1.0 : 2.2
                        }
                    }
            } else {
                ContentUnavailableView("Image Unavailable", systemImage: "photo")
            }

        case .gif:
            AnimatedGIFView(fileURL: fileURL)
                .scaledToFit()
                .padding(.horizontal, 12)
        }
    }

    private var floatingGlassActionBar: some View {
        GlassEffectContainer(spacing: 12) {
            HStack(spacing: 12) {
                if item.mediaKind != .audio {
                    Button {
                        Task { await saveToPhotos() }
                    } label: {
                        Image(systemName: item.savedToPhotos || savedSuccessTick > 0 ? "checkmark" : "photo.badge.arrow.down")
                            .font(.body.weight(.semibold))
                            .frame(width: 44, height: 44)
                            .symbolEffect(.bounce, value: savedSuccessTick)
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(HarborTheme.onAccent(for: .dark))
                    .glassEffect(.regular.tint(HarborTheme.accent(for: .dark)).interactive(), in: .circle)
                    .disabled(isSavingToPhotos)
                    .accessibilityLabel("Save to Photos")
                }

                ShareLink(item: fileURL) {
                    Image(systemName: "square.and.arrow.up")
                        .font(.body.weight(.semibold))
                        .frame(width: 44, height: 44)
                }
                .buttonStyle(.plain)
                .foregroundStyle(.white)
                .glassEffect(.regular.interactive(), in: .circle)
                .accessibilityLabel("Share")

                if !item.sourceURL.isEmpty {
                    Button {
                        coordinator.copyWithoutSelfTrigger(item.sourceURL)
                    } label: {
                        Image(systemName: "doc.on.doc")
                            .font(.body.weight(.semibold))
                            .frame(width: 44, height: 44)
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(.white)
                    .glassEffect(.regular.interactive(), in: .circle)
                    .accessibilityLabel("Copy Source Link")
                }

                Button {
                    showInfoSheet = true
                } label: {
                    Image(systemName: "info.circle")
                        .font(.body.weight(.semibold))
                        .frame(width: 44, height: 44)
                }
                .buttonStyle(.plain)
                .foregroundStyle(.white)
                .glassEffect(.regular.interactive(), in: .circle)
                .accessibilityLabel("File Info")

                Button {
                    showDeleteConfirm = true
                } label: {
                    Image(systemName: "trash")
                        .font(.body.weight(.semibold))
                        .frame(width: 44, height: 44)
                }
                .buttonStyle(.plain)
                .foregroundStyle(.red.opacity(0.95))
                .glassEffect(.regular.interactive(), in: .circle)
                .accessibilityLabel("Delete")
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
        }
    }

    private var mediaInfoSheet: some View {
        NavigationStack {
            List {
                LabeledContent("File Name", value: item.fileName)
                LabeledContent("Category") {
                    MediaKindBadge(kind: item.mediaKind)
                }
                LabeledContent("Size", value: item.formattedFileSize)
                if let w = item.pixelWidth, let h = item.pixelHeight {
                    LabeledContent("Dimensions", value: "\(w) × \(h)")
                }
                if let duration = item.formattedDuration {
                    LabeledContent("Duration", value: duration)
                }
                if !item.author.isEmpty {
                    LabeledContent("Author", value: item.author)
                }
                LabeledContent("Saved", value: item.createdAt.formatted(date: .abbreviated, time: .shortened))
                if !item.sourceURL.isEmpty {
                    Section("Source URL") {
                        Text(item.sourceURL)
                            .font(.caption.monospaced())
                            .textSelection(.enabled)
                    }
                }
            }
            .navigationTitle("Media Info")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { showInfoSheet = false }
                }
            }
        }
        .presentationDetents([.medium])
        .presentationDragIndicator(.visible)
    }

    private func saveToPhotos() async {
        isSavingToPhotos = true
        defer { isSavingToPhotos = false }
        do {
            try await PhotosLibraryExporter.save(fileURL: fileURL, kind: item.mediaKind)
            libraryStore.markSavedToPhotos(id: item.id)
            savedSuccessTick &+= 1
            coordinator.showToast("Saved to Photos", systemImage: "photo.badge.checkmark")
        } catch {
            coordinator.showToast(error.localizedDescription, systemImage: "exclamationmark.triangle.fill")
        }
    }
}

/// Native ImageIO animated GIF view for smooth playback inside SwiftUI.
struct AnimatedGIFView: UIViewRepresentable {
    let fileURL: URL

    func makeUIView(context: Context) -> UIImageView {
        let imageView = UIImageView()
        imageView.contentMode = .scaleAspectFit
        imageView.clipsToBounds = true
        imageView.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        imageView.setContentCompressionResistancePriority(.defaultLow, for: .vertical)
        return imageView
    }

    func updateUIView(_ uiView: UIImageView, context: Context) {
        guard let data = try? Data(contentsOf: fileURL),
              let source = CGImageSourceCreateWithData(data as CFData, nil) else {
            uiView.image = UIImage(contentsOfFile: fileURL.path)
            return
        }
        let count = CGImageSourceGetCount(source)
        if count <= 1 {
            uiView.image = UIImage(data: data)
            return
        }
        var frames: [UIImage] = []
        var totalDuration: Double = 0
        for index in 0..<count {
            if let cg = CGImageSourceCreateImageAtIndex(source, index, nil) {
                frames.append(UIImage(cgImage: cg))
                let props = CGImageSourceCopyPropertiesAtIndex(source, index, nil) as? [CFString: Any]
                let gifProps = props?[kCGImagePropertyGIFDictionary] as? [CFString: Any]
                let delay = (gifProps?[kCGImagePropertyGIFUnclampedDelayTime] as? Double)
                    ?? (gifProps?[kCGImagePropertyGIFDelayTime] as? Double)
                    ?? 0.08
                totalDuration += max(delay, 0.02)
            }
        }
        uiView.animationImages = frames
        uiView.animationDuration = totalDuration
        uiView.startAnimating()
    }
}
