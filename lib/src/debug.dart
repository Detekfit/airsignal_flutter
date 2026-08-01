/// Logging facade — never logs secrets or full tokens.
library;

/// Log verbosity for [Airsignal.debug].
enum AirsignalLogLevel {
  /// No SDK logs (including the init line).
  none,

  /// Errors only.
  error,

  /// Warnings and errors.
  ///
  /// **Default.** Still prints the one-line `initialized appId=…` message.
  warn,

  /// Operational info (push token, user sync, etc.) plus the init line.
  info,

  /// Verbose tracing (tokens redacted).
  verbose,
}

/// Controls SDK log output (Dart + forwarded to native).
class AirsignalDebug {
  AirsignalDebug._();

  /// Shared debug instance used by [Airsignal.debug].
  static final AirsignalDebug instance = AirsignalDebug._();

  /// Default [warn]: only the init line unless [setLogLevel] raises verbosity.
  AirsignalLogLevel logLevel = AirsignalLogLevel.warn;

  /// Optional native forwarder (wired by [Airsignal] when a platform is ready).
  void Function(AirsignalLogLevel level)? nativeForwarder;

  /// Sets Dart + native log level (native is updated when a forwarder is attached).
  void setLogLevel(AirsignalLogLevel level) {
    logLevel = level;
    nativeForwarder?.call(level);
  }

  /// One-line init summary — shown at every level except [AirsignalLogLevel.none].
  void initialized(String message) {
    if (logLevel == AirsignalLogLevel.none) {
      return;
    }
    _emit('INFO', message);
  }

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

  /// Logs info when enabled ([AirsignalLogLevel.info] or higher).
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
    print('[Airsignal/$tag] ${_redact(message)}');
  }

  static String _redact(String input) {
    var out = input;
    // Split pattern avoids dart format churn across SDK patch versions.
    final tokenPattern = RegExp(
      r'((?:fcmToken|pushToken|token)["\s:=]+)'
      r'([A-Za-z0-9_\-:]{8})[A-Za-z0-9_\-:]+',
    );
    out = out.replaceAllMapped(tokenPattern, (m) => '${m[1]}${m[2]}…');
    out = out.replaceAllMapped(RegExp(r'\bnsk_[A-Za-z0-9]+'), (_) => 'nsk_***');
    // Never surface collect host / paths in host-facing logs.
    out = out.replaceAll(
      RegExp(r'https?://[^\s]+', caseSensitive: false),
      '[host]',
    );
    out = out.replaceAll(
      RegExp(r'api\.airsignal\.dev', caseSensitive: false),
      '[host]',
    );
    out = out.replaceAll(RegExp(r'/v1/[A-Za-z0-9_\-./?=&%]*'), '[path]');
    return out;
  }
}

/// Package version reported for docs / User-Agent metadata on native.
const String airsignalSdkVersion = '0.5.0';
