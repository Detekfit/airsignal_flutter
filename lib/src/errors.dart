/// Typed errors thrown by the Airsignal Flutter SDK.
library;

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
          'Airsignal is not initialized. Call Airsignal.initialize(appId:, apiBaseUrl:) first.',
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
