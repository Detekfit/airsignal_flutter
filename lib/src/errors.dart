/// Typed errors thrown by the Airsignal Flutter SDK.
library;

/// Stable machine-readable codes from Airsignal collect-auth (and MethodChannel).
///
/// Prefer switching on these — never parse free-form [AirsignalException.message] text.
abstract final class AirsignalErrorCode {
  /// Missing / blank `X-AirSignal-App-Id` (HTTP 401).
  static const String invalidAppId = 'invalidAppId';

  /// App id not found in Airsignal (HTTP 404).
  static const String appNotFound = 'appNotFound';

  /// App exists but is disabled / inactive (HTTP 401).
  static const String appDisabled = 'appDisabled';

  /// Whether [code] is a collect-auth failure.
  static bool isCollectAuth(String? code) {
    return code == invalidAppId || code == appNotFound || code == appDisabled;
  }

  /// Default host-facing message for a known collect-auth [code].
  static String defaultMessage(String code) {
    switch (code) {
      case invalidAppId:
        return 'Missing or invalid Airsignal app id.';
      case appNotFound:
        return 'Airsignal app not found for the given app id.';
      case appDisabled:
        return 'This Airsignal app is disabled.';
      default:
        return 'Airsignal collect auth failed.';
    }
  }
}

/// Base exception for all Airsignal SDK failures.
class AirsignalException implements Exception {
  /// Creates an Airsignal exception.
  const AirsignalException(this.message, {this.cause});

  /// Human-readable description.
  final String message;

  /// Optional underlying cause.
  final Object? cause;

  @override
  String toString() {
    if (cause == null) {
      return 'AirsignalException: $message';
    }
    return 'AirsignalException: $message (cause: $cause)';
  }
}

/// Thrown when APIs are called before [Airsignal.initialize].
class AirsignalNotInitializedException extends AirsignalException {
  /// Creates a not-initialized exception.
  const AirsignalNotInitializedException()
    : super(
        'Airsignal is not initialized. Call Airsignal.initialize(appId:) first.',
      );
}

/// Native / platform bridge failure.
class AirsignalPlatformException extends AirsignalException {
  /// Creates a platform exception.
  const AirsignalPlatformException(super.message, {super.cause, this.code});

  /// Optional platform error code.
  final String? code;

  @override
  String toString() =>
      'AirsignalPlatformException(${code ?? 'unknown'}): $message';
}

/// Collect-auth failure (`invalidAppId` / `appNotFound` / `appDisabled`).
///
/// Raised when a platform call reports that Airsignal rejected the app id.
/// [Airsignal.initialize] does not wait for that check, so it logs it instead.
class AirsignalCollectAuthException extends AirsignalPlatformException {
  /// Creates a collect-auth exception. [code] must be an [AirsignalErrorCode] collect-auth value.
  const AirsignalCollectAuthException({
    required String code,
    required String message,
    Object? cause,
  }) : super(message, code: code, cause: cause);

  /// Missing or invalid app id.
  bool get isInvalidAppId => code == AirsignalErrorCode.invalidAppId;

  /// App id not found.
  bool get isAppNotFound => code == AirsignalErrorCode.appNotFound;

  /// App exists but is disabled.
  bool get isAppDisabled => code == AirsignalErrorCode.appDisabled;

  @override
  String toString() => 'AirsignalCollectAuthException($code): $message';
}
