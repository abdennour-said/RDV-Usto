// RDV USTO, Touch ID helper (macOS). The Java application starts it to show the system fingerprint prompt
// and to keep this Mac's sign-in token in the user's Keychain. The password is never stored.
//
// Commands (the program is "native/mac/bin/RDV USTO"):
//   available                 exit 0 when Touch ID can be used (a sensor and a finger enrolled)
//   auth   "<reason>"         the fingerprint prompt only
//   store  <account>          saves the token read on standard input (no prompt)
//   read   <account> "<reason>"  fingerprint prompt, then prints the saved token
//   delete <account>          forgets the token
//
// Exit codes: 0 done, 1 cancelled or finger not recognised, 2 Touch ID not available,
//             3 no token saved, 4 locked after too many tries (the Mac password unlocks it), 5 Keychain error.
//
// Build (universal: Apple Silicon and Intel): installer/build-mac.sh, which writes native/mac/bin/RDV USTO
// (named so, because macOS shows the program's name in the fingerprint prompt: "RDV USTO essaie de …").
//
// Note for a production version: with an Apple developer certificate, the token could be stored with
// kSecAttrAccessControl = .biometryCurrentSet, so that macOS itself refuses to give it without the finger.
// Unsigned, the token sits in the login Keychain (readable only by this helper) and the helper asks the
// finger before giving it.

import Foundation
import LocalAuthentication
import Security

let service = "dz.usto.rdv.touchid"

func fail(_ code: Int32, _ message: String) -> Never {
    FileHandle.standardError.write((message + "\n").data(using: .utf8)!)
    exit(code)
}

/// Shows the fingerprint prompt; returns only when the finger was recognised.
func authenticate(_ reason: String) {
    let context = LAContext()
    context.localizedFallbackTitle = ""          // fingerprint only: no "Enter password" button
    var error: NSError?
    guard context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &error) else {
        if let e = error as? LAError, e.code == .biometryLockout { fail(4, "locked") }
        fail(2, "unavailable: \(error?.localizedDescription ?? "")")
    }
    let done = DispatchSemaphore(value: 0)
    var ok = false
    var code: Int32 = 1
    context.evaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, localizedReason: reason) { success, err in
        ok = success
        if let e = err as? LAError {
            switch e.code {
            case .biometryLockout: code = 4
            case .biometryNotAvailable, .biometryNotEnrolled: code = 2
            default: code = 1
            }
        }
        done.signal()
    }
    done.wait()
    if !ok { fail(code, "not recognised") }
}

func query(_ account: String) -> [String: Any] {
    [kSecClass as String: kSecClassGenericPassword,
     kSecAttrService as String: service,
     kSecAttrAccount as String: account]
}

let args = CommandLine.arguments
guard args.count >= 2 else { fail(5, "usage: RDV USTO available|auth|store|read|delete") }

switch args[1] {
case "available":
    let context = LAContext()
    var error: NSError?
    exit(context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &error) ? 0 : 2)

case "auth":
    authenticate(args.count > 2 ? args[2] : "RDV USTO")
    exit(0)

case "store":
    guard args.count > 2 else { fail(5, "account missing") }
    let token = FileHandle.standardInput.readDataToEndOfFile()
    guard !token.isEmpty else { fail(5, "token missing") }
    SecItemDelete(query(args[2]) as CFDictionary)
    var item = query(args[2])
    item[kSecValueData as String] = token
    item[kSecAttrLabel as String] = "RDV USTO – Touch ID"
    item[kSecAttrDescription as String] = "Connexion par Touch ID à RDV USTO"
    let status = SecItemAdd(item as CFDictionary, nil)
    exit(status == errSecSuccess ? 0 : 5)

case "read":
    guard args.count > 2 else { fail(5, "account missing") }
    var q = query(args[2])
    q[kSecReturnData as String] = false
    guard SecItemCopyMatching(q as CFDictionary, nil) == errSecSuccess else { fail(3, "no token") }
    authenticate(args.count > 3 ? args[3] : "RDV USTO")
    q[kSecReturnData as String] = true
    q[kSecMatchLimit as String] = kSecMatchLimitOne
    var result: AnyObject?
    let status = SecItemCopyMatching(q as CFDictionary, &result)
    guard status == errSecSuccess, let data = result as? Data else { fail(status == errSecItemNotFound ? 3 : 5, "keychain \(status)") }
    FileHandle.standardOutput.write(data)
    exit(0)

case "delete":
    guard args.count > 2 else { fail(5, "account missing") }
    let status = SecItemDelete(query(args[2]) as CFDictionary)
    exit(status == errSecSuccess || status == errSecItemNotFound ? 0 : 5)

default:
    fail(5, "unknown command \(args[1])")
}
