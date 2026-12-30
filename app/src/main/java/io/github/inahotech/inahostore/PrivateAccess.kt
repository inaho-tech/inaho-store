package io.github.inahotech.inahostore

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import okhttp3.Request

private const val ALIAS = "inaho.read"
private const val API = "https://api.github.com/repos/inaho-tech/inaho-store/"
class Access(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("private_access",Context.MODE_PRIVATE)
    val enabled get() = prefs.contains("value")
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(ALIAS,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
            generateKey()
        }
    }
    fun save(token: String) {
        if (token.isEmpty()) { prefs.edit().clear().apply(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        val bytes = cipher.iv + cipher.doFinal(token.encodeToByteArray())
        prefs.edit().putString("value",Base64.encodeToString(bytes,Base64.NO_WRAP)).apply()
    }
    fun request(asset: Long? = null): Request {
        val bytes = Base64.decode(prefs.getString("value",null)!!,Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
        val token = cipher.doFinal(bytes.copyOfRange(12,bytes.size)).decodeToString()
        val path = if (asset == null) "contents/catalog.json?ref=main" else "releases/assets/$asset"
        return Request.Builder().url(API + path)
            .header("Authorization","Bearer $token")
            .header("Accept",if (asset == null) "application/vnd.github.raw+json" else "application/octet-stream")
            .build()
    }
}

@Composable
fun PrivateAccess(model: StoreModel) {
    val access = (LocalContext.current.applicationContext as Store).repo.access
    var enabled by remember { mutableStateOf(access.enabled) }
    var dialog by remember { mutableStateOf(false) }
    TextButton(onClick = { dialog = true }) {
        Text(if (enabled) "非公開リポジトリの接続設定" else "非公開リポジトリに接続（任意）")
    }
    if (dialog) {
        var value by remember { mutableStateOf("") }
        var error by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { dialog = false },
            title = { Text("非公開カタログ") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("公開後は不要です。非公開の間だけ、inaho-tech/inaho-store の Contents 読み取りに限定した GitHub トークンを使用できます。端末内で暗号化して保存します。")
                OutlinedTextField(value,{ value = it },singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),label = { Text("GitHub トークン") })
                if (error) Text("保存に失敗しました")
                if (enabled) TextButton(onClick = {
                    access.save(""); enabled = false; dialog = false; model.refresh()
                }) { Text("接続情報を削除") }
            } },
            confirmButton = { Button(enabled = value.isNotBlank(),onClick = {
                runCatching { access.save(value.trim()) }.onSuccess {
                    enabled = true; dialog = false; model.refresh()
                }.onFailure { error = true }
            }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text("閉じる") } })
    }
}
