package cn.edu.bupt.cloud.core

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import cn.edu.bupt.cloud.domain.JwglCredentials
import cn.edu.bupt.cloud.domain.UcloudSession
import cn.edu.bupt.cloud.domain.WanxiaoSession
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 100% local encrypted storage backed by AndroidKeyStore AES-256-GCM + private SharedPreferences.
 * Zero credentials ever leave the device.
 */
class SecureVault(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ct.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ct, 0, combined, 1 + iv.size, ct.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String?): String {
        if (encoded.isNullOrEmpty()) return ""
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivLen = combined[0].toInt() and 0xFF
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ct = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun putSecret(key: String, value: String) {
        prefs.edit().putString(key, encrypt(value)).apply()
    }

    private fun getSecret(key: String): String = decrypt(prefs.getString(key, null))

    fun loadJwgl(): JwglCredentials = JwglCredentials(
        username = getSecret("jwgl_user"),
        password = getSecret("jwgl_pwd"),
        token = getSecret("jwgl_token"),
        tokenExpiresAt = prefs.getLong("jwgl_exp", 0L)
    )

    fun saveJwgl(c: JwglCredentials) {
        prefs.edit()
            .putString("jwgl_user", encrypt(c.username))
            .putString("jwgl_pwd", encrypt(c.password))
            .putString("jwgl_token", encrypt(c.token))
            .putLong("jwgl_exp", c.tokenExpiresAt)
            .apply()
    }

    fun clearJwgl() {
        prefs.edit()
            .remove("jwgl_user")
            .remove("jwgl_pwd")
            .remove("jwgl_token")
            .remove("jwgl_exp")
            .apply()
    }

    fun loadUcloud(): UcloudSession = UcloudSession(
        username = getSecret("uc_user"),
        password = getSecret("uc_pwd"),
        accessToken = getSecret("uc_token"),
        refreshToken = getSecret("uc_refresh"),
        userId = getSecret("uc_uid"),
        userInfoId = getSecret("uc_uinfo_id"),
        roleId = getSecret("uc_role_id"),
        identity = getSecret("uc_identity"),
        tokenAt = prefs.getLong("uc_token_at", 0L)
    )

    fun saveUcloud(s: UcloudSession) {
        prefs.edit()
            .putString("uc_user", encrypt(s.username))
            .putString("uc_pwd", encrypt(s.password))
            .putString("uc_token", encrypt(s.accessToken))
            .putString("uc_refresh", encrypt(s.refreshToken))
            .putString("uc_uid", encrypt(s.userId))
            .putString("uc_uinfo_id", encrypt(s.userInfoId))
            .putString("uc_role_id", encrypt(s.roleId))
            .putString("uc_identity", encrypt(s.identity))
            .putLong("uc_token_at", s.tokenAt)
            .apply()
    }

    fun clearUcloud() {
        prefs.edit()
            .remove("uc_user")
            .remove("uc_pwd")
            .remove("uc_token")
            .remove("uc_refresh")
            .remove("uc_uid")
            .remove("uc_uinfo_id")
            .remove("uc_role_id")
            .remove("uc_identity")
            .remove("uc_token_at")
            .apply()
    }

    fun getOrCreateDefaultDeviceId(): String {
        val saved = getSecret("wx_device_id")
        if (saved.isNotBlank()) return saved
        val generated = UUID.randomUUID().toString().replace("-", "").take(16)
        putSecret("wx_device_id", generated)
        return generated
    }

    fun loadWanxiao(): WanxiaoSession {
        val dev = getOrCreateDefaultDeviceId()
        return WanxiaoSession(
            phone = getSecret("wx_phone"),
            deviceId = dev,
            token = getSecret("wx_token"),
            appKey = getSecret("wx_app_key"),
            h5Url = getSecret("wx_h5_url"),
            schoolName = prefs.getString("wx_school", "").orEmpty(),
            loggedInAt = prefs.getLong("wx_at", 0L)
        )
    }

    fun saveWanxiao(s: WanxiaoSession) {
        prefs.edit()
            .putString("wx_phone", encrypt(s.phone))
            .putString("wx_device_id", encrypt(s.deviceId))
            .putString("wx_token", encrypt(s.token))
            .putString("wx_app_key", encrypt(s.appKey))
            .putString("wx_h5_url", encrypt(s.h5Url))
            .putString("wx_school", s.schoolName)
            .putLong("wx_at", s.loggedInAt)
            .apply()
    }

    fun clearWanxiao() {
        prefs.edit()
            .remove("wx_phone")
            .remove("wx_token")
            .remove("wx_app_key")
            .remove("wx_h5_url")
            .remove("wx_school")
            .remove("wx_at")
            .apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "bupt_cloud_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "bupt_cloud_aes_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
