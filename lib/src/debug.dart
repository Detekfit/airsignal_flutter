/// Logging facade — never logs secrets or full tokens.
library;

/// Log verbosity for [Airsignal.debug].
enum AirsignalLogLevel {
  /// No SDK logs.
  none,

  /// Errors only.
  error,

  /// Warnings and errors.
  warn,

  /// Informational messages.
  info,

  /// Verbose tracing (tokens redacted).
  verbose,
}

/// Controls SDK log output (Dart + forwarded to native).
class AirsignalDebug {
  AirsignalDebug._();

  /// Shared debug instance used by [Airsignal.debug].
  static final AirsignalDebug instance = AirsignalDebug._();

  AirsignalLogLevel logLevel = AirsignalLogLevel.warn;

  /// Convenience alias matching OneSignal-style `Airsignal.debug`.
  void setLogLevel(AirsignalLogLevel level) => logLevel = level;

  /// Logs an error when enabled.
  void error(String message) {
    if (logLevel.index >= AirsignalLogLevel.error.index) {
      _emit('ERROR', message);
    }
  }

  /// Logs a warning when enabled.
  void warn(String message) {
    if (logLevel.index >= AirsignalLogLevel.warn.index) {
      _emit('WARN', message);
    }
  }

  /// Logs info when enabled.
  void info(String message) {
    if (logLevel.index >= AirsignalLogLevel.info.index) {
      _emit('INFO', message);
    }
  }

  /// Logs verbose traces when enabled (tokens redacted).
  void verbose(String message) {
    if (logLevel.index >= AirsignalLogLevel.verbose.index) {
      _emit('VERBOSE', _redact(message));
    }
  }

  void _emit(String tag, String message) {
    // ignore: avoid_print — intentional SDK debug sink
    print('[Airsignal/$tag] $message');
  }

  static String _redact(String input) {
    var out = input;
    out = out.replaceAllMapped(
      RegExp(r'(fcmToken["\s:=]+)([A-Za-z0-9_\-:]{8})[A-Za-z0-9_\-:]+'),
      (m) => '${m[1]}${m[2]}…',
    );
    out = out.replaceAllMapped(
      RegExp(r'\bnsk_[A-Za-z0-9]+'),
      (_) => 'nsk_***',
    );
    return out;
  }
}

/// Package version reported for docs / User-Agent metadata on native.
const String airsignalSdkVersion = '0.3.3';
