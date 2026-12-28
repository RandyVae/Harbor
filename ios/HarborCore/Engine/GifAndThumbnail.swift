import AVFoundation
import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

/// On-device looping MP4 -> animated GIF transcoder using AVFoundation + ImageIO.
public enum GifTranscoder {
    public static func convertMP4ToGIF(
        sourceURL: URL,
        destinationURL: URL,
        maxDimension: CGFloat = 720,
        targetFPS: Double = 15,
        onProgress: (@Sendable (Double) -> Void)? = nil
    ) async throws {
        let asset = AVURLAsset(url: sourceURL)
        let durationTime = try await asset.load(.duration)
        let duration = CMTimeGetSeconds(durationTime)
        guard duration.isFinite, duration > 0 else {
            throw HarborError.transcodeFailed("Video duration is invalid.")
        }

        let clampedDuration = min(duration, 25.0)
        let frameCount = max(1, min(Int((clampedDuration * targetFPS).rounded(.up)), 240))
        let frameDelay = clampedDuration / Double(frameCount)

        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.requestedTimeToleranceBefore = CMTime(seconds: 0.04, preferredTimescale: 600)
        generator.requestedTimeToleranceAfter = CMTime(seconds: 0.04, preferredTimescale: 600)
        generator.maximumSize = CGSize(width: maxDimension, height: maxDimension)

        if FileManager.default.fileExists(atPath: destinationURL.path) {
            try? FileManager.default.removeItem(at: destinationURL)
        }

        guard let destination = CGImageDestinationCreateWithURL(
            destinationURL as CFURL,
            UTType.gif.identifier as CFString,
            frameCount,
            nil
        ) else {
            throw HarborError.transcodeFailed("Unable to create GIF destination.")
        }

        let fileProperties: [CFString: Any] = [
            kCGImagePropertyGIFDictionary: [
                kCGImagePropertyGIFLoopCount: 0
            ]
        ]
        CGImageDestinationSetProperties(destination, fileProperties as CFDictionary)

        let frameProperties: [CFString: Any] = [
            kCGImagePropertyGIFDictionary: [
                kCGImagePropertyGIFDelayTime: frameDelay,
                kCGImagePropertyGIFUnclampedDelayTime: frameDelay,
            ]
        ]

        var written = 0
        for index in 0..<frameCount {
            if Task.isCancelled {
                try? FileManager.default.removeItem(at: destinationURL)
                throw HarborError.canceled
            }
            let seconds = (Double(index) / Double(frameCount)) * clampedDuration
            let time = CMTime(seconds: seconds, preferredTimescale: 600)
            if let result = try? await generator.image(at: time) {
                CGImageDestinationAddImage(destination, result.image, frameProperties as CFDictionary)
                written += 1
            }
            onProgress?(Double(index + 1) / Double(frameCount))
        }

        guard written > 0, CGImageDestinationFinalize(destination) else {
            try? FileManager.default.removeItem(at: destinationURL)
            throw HarborError.transcodeFailed("Unable to finalize animated GIF.")
        }
    }
}

/// Generates cached offline thumbnails and reads media metadata (duration + dimensions).
public enum ThumbnailGenerator {
    public struct MediaMetadata: Sendable {
        public let durationSeconds: Double?
        public let pixelWidth: Int?
        public let pixelHeight: Int?
        public let thumbnailFileName: String?
    }

    public static func inspectAndGenerateThumbnail(
        for fileURL: URL,
        kind: MediaKind,
        thumbnailsDirectory: URL
    ) async -> MediaMetadata {
        try? FileManager.default.createDirectory(at: thumbnailsDirectory, withIntermediateDirectories: true)
        let thumbName = "\(UUID().uuidString).jpg"
        let thumbURL = thumbnailsDirectory.appendingPathComponent(thumbName)

        switch kind {
        case .video:
            let asset = AVURLAsset(url: fileURL)
            let durationSec: Double? = (try? await asset.load(.duration)).map(CMTimeGetSeconds).flatMap {
                $0.isFinite && $0 > 0 ? $0 : nil
            }
            var width: Int?
            var height: Int?
            if let tracks = try? await asset.loadTracks(withMediaType: .video), let track = tracks.first {
                if let naturalSize = try? await track.load(.naturalSize),
                   let transform = try? await track.load(.preferredTransform) {
                    let transformed = naturalSize.applying(transform)
                    width = Int(abs(transformed.width).rounded())
                    height = Int(abs(transformed.height).rounded())
                }
            }
            let generator = AVAssetImageGenerator(asset: asset)
            generator.appliesPreferredTrackTransform = true
            generator.maximumSize = CGSize(width: 720, height: 720)
            let targetTime = CMTime(seconds: min(0.5, (durationSec ?? 0) * 0.1), preferredTimescale: 600)
            var savedThumb: String?
            if let cgImage = try? await generator.image(at: targetTime).image,
               saveJPEG(cgImage, to: thumbURL) {
                savedThumb = thumbName
            }
            return MediaMetadata(durationSeconds: durationSec, pixelWidth: width, pixelHeight: height, thumbnailFileName: savedThumb)

        case .audio:
            let asset = AVURLAsset(url: fileURL)
            let durationSec: Double? = (try? await asset.load(.duration)).map(CMTimeGetSeconds).flatMap {
                $0.isFinite && $0 > 0 ? $0 : nil
            }
            return MediaMetadata(durationSeconds: durationSec, pixelWidth: nil, pixelHeight: nil, thumbnailFileName: nil)

        case .image, .gif:
            var width: Int?
            var height: Int?
            var savedThumb: String?
            if let source = CGImageSourceCreateWithURL(fileURL as CFURL, nil) {
                if let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any] {
                    width = props[kCGImagePropertyPixelWidth] as? Int
                    height = props[kCGImagePropertyPixelHeight] as? Int
                }
                let options: [CFString: Any] = [
                    kCGImageSourceCreateThumbnailFromImageAlways: true,
                    kCGImageSourceCreateThumbnailWithTransform: true,
                    kCGImageSourceThumbnailMaxPixelSize: 720,
                ]
                if let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary),
                   saveJPEG(cgImage, to: thumbURL) {
                    savedThumb = thumbName
                }
            }
            return MediaMetadata(durationSeconds: nil, pixelWidth: width, pixelHeight: height, thumbnailFileName: savedThumb)
        }
    }

    private static func saveJPEG(_ image: CGImage, to url: URL) -> Bool {
        guard let destination = CGImageDestinationCreateWithURL(url as CFURL, UTType.jpeg.identifier as CFString, 1, nil) else {
            return false
        }
        CGImageDestinationAddImage(destination, image, [kCGImageDestinationLossyCompressionQuality: 0.82] as CFDictionary)
        return CGImageDestinationFinalize(destination)
    }
}
