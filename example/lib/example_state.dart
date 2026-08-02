import 'package:airsignal_flutter/airsignal_flutter.dart';
import 'package:flutter/foundation.dart';

/// Demo public app id (not a secret / not an `nsk_` key).
const String demoAppId = 'app_123';

final ValueNotifier<AirsignalNotification?> lastNotification =
    ValueNotifier<AirsignalNotification?>(null);
