package dev.e9.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** How a connection is protected: TLS from the start (993, 465), STARTTLS (143, 587), or none. */
enum class Security { TLS, STARTTLS, NONE }

data class Server(val host: String, val port: Int, val security: Security, val username: String) {
    fun toJson(): JSONObject = JSONObject()
        .put("host", host).put("port", port).put("security", security.name).put("username", username)

    override fun toString() = "$host:$port · ${security.name.lowercase()}"

    companion object {
        fun fromJson(o: JSONObject) = Server(
            o.getString("host"), o.getInt("port"), Security.valueOf(o.getString("security")), o.getString("username"),
        )
    }
}

/** One mailbox: who it is (address, the name on what it sends), where its mail is (IMAP) and
 *  goes out (SMTP). The password is kept apart, encrypted ([Secrets]). */
data class Account(
    val id: String,
    val email: String,
    val name: String,
    val imap: Server,
    val smtp: Server,
    val signature: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("email", email).put("name", name)
        .put("imap", imap.toJson()).put("smtp", smtp.toJson()).put("signature", signature)

    val label: String get() = if (name.isBlank()) email else "$name · $email"

    companion object {
        fun fromJson(o: JSONObject) = Account(
            o.getString("id"), o.getString("email"), o.optString("name"),
            Server.fromJson(o.getJSONObject("imap")), Server.fromJson(o.getJSONObject("smtp")), o.optString("signature"),
        )
    }
}

/** The mailboxes, in the order they were added, kept in the app's preferences. */
object Accounts {
    private const val PREFS = "e9_accounts"
    private const val KEY = "accounts"
    private val listeners = mutableListOf<() -> Unit>()

    fun all(context: Context): List<Account> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { runCatching { Account.fromJson(array.getJSONObject(it)) }.getOrNull() }
    }

    fun get(context: Context, id: String): Account? = all(context).firstOrNull { it.id == id }

    fun save(context: Context, account: Account) {
        val list = all(context).toMutableList()
        val i = list.indexOfFirst { it.id == account.id }
        if (i >= 0) list[i] = account else list += account
        write(context, list)
    }

    fun remove(context: Context, id: String) {
        write(context, all(context).filter { it.id != id })
        Secrets.forget(context, id)
        MailStore.get(context).forgetAccount(id)
    }

    private fun write(context: Context, list: List<Account>) {
        val array = JSONArray().apply { list.forEach { put(it.toJson()) } }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
        listeners.toList().forEach { it() }
    }

    fun listen(l: () -> Unit) { listeners += l }
    fun unlisten(l: () -> Unit) { listeners -= l }
}

/** Passwords, encrypted with a key that never leaves Android's keystore (AES-GCM): what's in the
 *  app's files can't be read without this phone. */
object Secrets {
    private const val ALIAS = "e9-passwords"
    private const val PREFS = "e9_secrets"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    fun put(context: Context, accountId: String, password: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(accountId, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    fun get(context: Context, accountId: String): String? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(accountId, null) ?: return null
        return runCatching {
            val sealed = Base64.decode(raw, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12))
            String(cipher.doFinal(sealed, 12, sealed.size - 12), Charsets.UTF_8)
        }.getOrNull()
    }

    fun forget(context: Context, accountId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(accountId).apply()
    }
}
