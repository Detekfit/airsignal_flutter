package com.detekfit.airsignal_flutter

import android.app.Activity
import android.os.Build

internal inline fun Activity.finishQuietly(close: Activity.() -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        close()
    } else {
        close()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
