import Flutter
import UIKit

/// iOS stub for Airsignal (Android-first).
///
/// Same MethodChannel names as Android so the Dart facade stays stable.
/// APNs + Airsignal `/v1` HTTP are **not** implemented yet.
public class AirsignalFlutterPlugin: NSObject, FlutterPlugin {
  private var channel: FlutterMethodChannel?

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
    switch call.method {
    case "getPermissionStatus":
      result("notDetermined")
    case "requestPermission":
      result(false)
    case "getPushSubscription":
      result([
        "subscriberId": NSNull(),
        "token": NSNull(),
        "optedIn": false,
      ])
    case "setLogLevel", "appResumed", "appPaused", "getLaunchNotification":
      result(nil)
    case "getPlatformVersion":
      result("iOS " + UIDevice.current.systemVersion)
    case "initialize", "login", "logout", "setEmail", "setName", "setPhone",
         "addTags", "removeTags", "addAliases", "removeAlias",
         "optIn", "optOut":
      result(
        FlutterError(
          code: "unimplemented",
          message: "Airsignal iOS/APNs is not implemented yet (Android-only for now)",
          details: call.method
        )
      )
    default:
      result(FlutterMethodNotImplemented)
    }
  }
}
