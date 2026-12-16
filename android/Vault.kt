package dev.touchlink.pad

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Vault(context:Context) {
    private val prefs=context.getSharedPreferences("remote",Context.MODE_PRIVATE)
    private val key:SecretKey by lazy {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val name="MaterialRemote.v2"
        ks.getKey(name,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(name,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
            generateKey()
        }
    }
    fun read(name:String):String? {
        val value=prefs.getString(name,null) ?: return null
        return runCatching {
            val data=Base64.decode(value,Base64.NO_WRAP)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,data,0,12))
            cipher.updateAAD(name.toByteArray())
            String(cipher.doFinal(data,12,data.size-12),Charsets.UTF_8)
        }.getOrNull()
    }
    fun save(name:String,value:String):Boolean = runCatching {
        if(value.isEmpty()) prefs.edit().remove(name).apply()
        else {
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key)
            cipher.updateAAD(name.toByteArray())
            val data=cipher.iv+cipher.doFinal(value.toByteArray())
            prefs.edit().putString(name,Base64.encodeToString(data,Base64.NO_WRAP)).apply()
        }
    }.isSuccess
}
