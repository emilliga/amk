import Foundation

/// A keyboard's proxy can return nil until the host finishes connecting it.
/// Reading the Swift UUID property directly bridges that nil as nonoptional
/// and traps. Invoke the public Objective-C getter with its nullable result.
enum KeyboardDocumentIdentity {
    private static let getter = NSSelectorFromString("documentIdentifier")

    static func read(from proxy: AnyObject) -> UUID? {
        guard let object = proxy as? NSObject, object.responds(to: getter),
              let value = object.perform(getter)?.takeUnretainedValue() as? NSUUID else { return nil }
        return value as UUID
    }
}
