import Foundation

/// Collision-safe filename sanitization and sequential duplicate numbering (`file (2).mp4`).
public enum FilenameAllocator {
    public static let maxBaseNameLength = 120

    public static func sanitizeBaseName(_ raw: String, fallback: String = "Harbor Media") -> String {
        let disallowed = CharacterSet(charactersIn: "/\\:?%*|\"<>\n\r\t")
        let replaced = raw.unicodeScalars.map { disallowed.contains($0) ? " " : String($0) }.joined()
        let collapsed = replaced
            .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
            .trimmingCharacters(in: CharacterSet(charactersIn: ". "))
        let base = collapsed.isEmpty ? fallback : collapsed
        return String(base.prefix(maxBaseNameLength)).trimmingCharacters(in: CharacterSet(charactersIn: ". "))
    }

    public static func uniqueFileName(
        baseName: String,
        extension ext: String,
        existingNames: Set<String>
    ) -> String {
        let cleanBase = sanitizeBaseName(baseName)
        let cleanExt = ext.trimmingCharacters(in: CharacterSet(charactersIn: ". ")).lowercased()
        let suffix = cleanExt.isEmpty ? "" : ".\(cleanExt)"

        let first = "\(cleanBase)\(suffix)"
        if !existingNames.contains(first) {
            return first
        }
        var counter = 2
        while true {
            let candidate = "\(cleanBase) (\(counter))\(suffix)"
            if !existingNames.contains(candidate) {
                return candidate
            }
            counter += 1
        }
    }

    public static func uniqueFileURL(
        in directory: URL,
        baseName: String,
        extension ext: String
    ) -> URL {
        let contents = (try? FileManager.default.contentsOfDirectory(atPath: directory.path)) ?? []
        let name = uniqueFileName(baseName: baseName, extension: ext, existingNames: Set(contents))
        return directory.appendingPathComponent(name, isDirectory: false)
    }

    public static func classifyPath(_ path: String) -> MediaKind {
        let clean = path.split(separator: "?").first.map(String.init) ?? path
        let ext = URL(fileURLWithPath: clean).pathExtension.lowercased()
        switch ext {
        case "gif":
            return .gif
        case "jpg", "jpeg", "png", "webp", "avif", "heic", "heif", "bmp", "tif", "tiff":
            return .image
        case "mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus":
            return .audio
        default:
            return .video
        }
    }
}
