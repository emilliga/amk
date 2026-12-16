import Foundation

/// Scale the entire RGB vector; no channel clips before the others.
enum RGBBrightness {
    static func level(_ hex: String) -> Double {
        components(hex).max() ?? 0
    }
    private static func components(_ hex: String) -> [Double] {
        let value = UInt32(hex, radix: 16) ?? 0
        return [16, 8, 0].map { Double((value >> $0) & 255) }
    }
    static func adjusting(_ hex: String, to requested: Double) -> String {
        let brightness = requested.isFinite ? min(255, max(0, requested)) : 0
        let channels = components(hex), peak = channels.max() ?? 0
        let result = peak == 0 ? Array(repeating: brightness, count: 3) : channels.map { $0 * brightness / peak }
        return result.map { String(format: "%02X", Int($0.rounded())) }.joined()
    }
}
