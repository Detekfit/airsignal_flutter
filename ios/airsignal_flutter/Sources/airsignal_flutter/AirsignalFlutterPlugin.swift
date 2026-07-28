import Flutter
import UIKit

/// iOS stub for Airsignal (Android-first).
///
/// Same MethodChannel contract as Android so Dart stays thin. APNs + Airsignal
/// `/v1` HTTP can be implemented here without changing the public Dart API.
public class AirsignalFlutterPlugin: NSObject, FlutterPlugin {
  private var channel: FlutterMethodChannel?
  private var appId: String?
  private var apiBaseUrl: String?
  private var externalId: String?
  private var email: String?
  private var name: String?
  private var phone: String?
  private var optedIn: Bool = false
  private var subscriberId: String?

  public static func register(with registrar: FlutterPluginRegistrar) {
    let channel = FlutterMethodChannel(
      name: "com.detekfit.airsignal_flutter/methods",
      binaryMessenger: registrar.messenger()
    )
    let instance = AirsignalFlutterPlugin()
    instance.channel = channel
    registrar.addMethodCallDelegate(instance, channel: channel)
  }

  public func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
    let args = call.arguments as? [String: Any] ?? [:]

    switch call.method {
    case "initialize":
      appId = args["appId"] as? String
      apiBaseUrl = args["apiBaseUrl"] as? String
      // APNs + HTTP collect not implemented in stub.
      result(nil)
    case "login":
      externalId = args["externalId"] as? String
      optedIn = true
      result(nil)
    case "logout":
      optedIn = false
      result(nil)
    case "requestPermission":
      optedIn = false
      result(false)
    case "getPermissionStatus":
      result("notDetermined")
    case "setEmail":
      email = args["email"] as? String
      result(nil)
    case "setName":
      name = args["name"] as? String
      result(nil)
    case "setPhone":
      phone = args["phone"] as? String
      result(nil)
    case "addTags", "removeTags", "addAlias", "addAliases", "removeAlias":
      // No-op until APNs collect is implemented.
      result(nil)
    case "optOut":
      optedIn = false
      result(nil)
    case "optIn":
      optedIn = true
      result(nil)
    case "getPushSubscription":
      // Never expose SDK-internal subscriptionId (device UUID).
      result([
        "subscriberId": subscriberId as Any,
        "token": NSNull(),
        "optedIn": optedIn,
      ])
    case "setLogLevel":
      result(nil)
    case "appResumed", "appPaused":
      result(nil)
    case "getLaunchNotification":
      result(nil)
    case "getPlatformVersion":
      result("iOS " + UIDevice.current.systemVersion)
    default:
      result(FlutterMethodNotImplemented)
    }
  }
}
