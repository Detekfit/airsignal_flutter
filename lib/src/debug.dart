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

  /// Operational info (user sync, etc.) plus the init line.
  info,

  /// Verbose tracing (tokens redacted).
  verbose,
}

/// Host-facing debug controls.
class AirsignalDebug {
  AirsignalDebug._();

  static final AirsignalDebug instance = AirsignalDebug._();

  /// Default [warn]: only the init line unless [setLogLevel] raises verbosity.
  AirsignalLogLevel logLevel = AirsignalLogLevel.warn;

  /// Sets Dart + native log level.
  void setLogLevel(AirsignalLogLevel level) {
    logLevel = level;
    AirsignalSdkLog.bindNative?.call(level);
  }
}

/// Package-internal log sink (not exported from the package barrel).
class AirsignalSdkLog {
  AirsignalSdkLog._();

  static void Function(AirsignalLogLevel level)? bindNative;

  static void initialized(String message) {
    if (AirsignalDebug.instance.logLevel == AirsignalLogLevel.none) {
      return;
    }
    _emit('INFO', message);
  }

  static void error(String message) {
    if (AirsignalDebug.instance.logLevel.index >=
        AirsignalLogLevel.error.index) {
      _emit('ERROR', message);
    }
  }

  static void warn(String message) {
    if (AirsignalDebug.instance.logLevel.index >=
        AirsignalLogLevel.warn.index) {
      _emit('WARN', message);
    }
  }

  static void info(String message) {
    if (AirsignalDebug.instance.logLevel.index >=
        AirsignalLogLevel.info.index) {
      _emit('INFO', message);
    }
  }

  static void verbose(String message) {
    if (AirsignalDebug.instance.logLevel.index >=
        AirsignalLogLevel.verbose.index) {
      _emit('VERBOSE', redact(message));
    }
  }

  static void _emit(String tag, String message) {
    // ignore: avoid_print — intentional SDK debug sink
    print('[Airsignal/$tag] ${redact(message)}');
  }

  static String redact(String input) {
    var out = input;
    final tokenPattern = RegExp(
      r'((?:fcmToken|pushToken|token)["\s:=]+)'
      r'([A-Za-z0-9_\-:]{8})[A-Za-z0-9_\-:]+',
    );
    out = out.replaceAllMapped(tokenPattern, (m) => '${m[1]}${m[2]}…');
    out = out.replaceAllMapped(RegExp(r'\bnsk_[A-Za-z0-9]+'), (_) => 'nsk_***');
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

/// Package version for native User-Agent metadata (not a host product API).
const String airsignalSdkVersion = '0.5.0';
