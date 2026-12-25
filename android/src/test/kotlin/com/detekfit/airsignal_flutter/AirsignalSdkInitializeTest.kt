package com.detekfit.airsignal_flutter

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import kotlin.system.measureTimeMillis
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

internal class AirsignalSdkInitializeTest {
    @Test
    fun initialize_returnsWhileServerNeverReplies() {
        ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5_000
            val sdk = newSdk()

            val elapsedMs =
                measureTimeMillis {
                    sdk.initialize("app_test", "http://127.0.0.1:${server.localPort}", "test")
                }

            assertTrue(elapsedMs < 1_000, "initialize took ${elapsedMs}ms")
            server.accept().close()
        }
    }

    @Test
    fun requests_giveUpWhenServerNeverReplies() {
        ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).use { server ->
            val client =
                AirsignalApiClient(
                    appId = "app_test",
                    apiBaseUrl = "http://127.0.0.1:${server.localPort}",
                    sdkVersion = "test",
                    maxRetries = 1,
                    readTimeoutMs = 200,
                )
            assertFailsWith<SocketTimeoutException> { client.fetchPushConfig() }
        }
    }

    private fun newSdk(): AirsignalSdk {
        val constructor = AirsignalSdk::class.java.getDeclaredConstructor(Context::class.java)
        constructor.isAccessible = true
        return constructor.newInstance(FakeContext())
    }

    private class FakeContext : ContextWrapper(null) {
        private val prefs = FakePreferences()

        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
    }

    private class FakePreferences : SharedPreferences, SharedPreferences.Editor {
        private val values = ConcurrentHashMap<String, Any>()

        private fun put(key: String, value: Any?): SharedPreferences.Editor {
            if (value == null) values.remove(key) else values[key] = value
            return this
        }

        override fun edit() = this
        override fun commit() = true
        override fun apply() = Unit
        override fun clear() = apply { values.clear() }
        override fun remove(key: String) = put(key, null)
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, value: Set<String>?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)

        override fun getAll(): Map<String, *> = values
        override fun contains(key: String) = values.containsKey(key)
        override fun getString(key: String, default: String?) = values[key] as String? ?: default
        override fun getStringSet(key: String, default: Set<String>?) = default
        override fun getInt(key: String, default: Int) = values[key] as Int? ?: default
        override fun getLong(key: String, default: Long) = values[key] as Long? ?: default
        override fun getFloat(key: String, default: Float) = values[key] as Float? ?: default
        override fun getBoolean(key: String, default: Boolean) = values[key] as Boolean? ?: default

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }
}
