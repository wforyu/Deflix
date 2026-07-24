package com.deflix.app.data.remote

import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object StreamResolver {
    private const val TAG = "StreamResolver"

    fun resolveStreamUrlSync(html: String, hydraxUrl: String): String {
        try {
            val slug = extractSlug(hydraxUrl)
            if (slug.isBlank()) {
                Log.w(TAG, "No slug found in $hydraxUrl")
                return hydraxUrl
            }
            Log.d(TAG, "Resolving for slug: $slug")

            val b64Pattern = Regex("""window\.addEventListener\("load",\s*\(\)\s*=>\s*\{[^;]*const\s+datas\s*=\s*"([A-Za-z0-9+/=]+)"""")
            val match = b64Pattern.find(html)
            if (match == null) {
                Log.w(TAG, "Base64 config blob not found")
                return hydraxUrl
            }
            val b64Config = match.groupValues[1]
            Log.d(TAG, "Found config blob, length=${b64Config.length}")

            val configJson = String(Base64.decode(b64Config, Base64.DEFAULT), Charsets.UTF_8)
            Log.d(TAG, "Config JSON: ${configJson.take(200)}")

            val config = JSONObject(configJson)
            val userId = config.optString("user_id", "")
            val configSlug = config.optString("slug", "")
            val md5Id = config.optInt("md5_id", 0)
            val media = config.optString("media", "")

            Log.d(TAG, "userId=$userId, slug=$configSlug, md5Id=$md5Id, media length=${media.length}")

            if (userId.isBlank() || configSlug.isBlank() || media.isBlank()) {
                Log.w(TAG, "Missing config fields")
                return hydraxUrl
            }

            val decrypted = decryptMedia(userId, configSlug, md5Id.toString(), media)
            Log.d(TAG, "Decrypted media: ${decrypted.take(500)}")

            val mediaObj = try {
                JSONObject(decrypted)
            } catch (e: Exception) {
                Log.w(TAG, "Decrypted media is not JSON: ${decrypted.take(200)}")
                return hydraxUrl
            }

            val file = mediaObj.optString("file", "")
            if (file.isNotBlank()) {
                Log.d(TAG, "Resolved stream URL: $file")
                return file
            }

            val sources = mediaObj.optJSONArray("sources")
            if (sources != null && sources.length() > 0) {
                val firstSource = sources.getJSONObject(0)
                val src = firstSource.optString("file", firstSource.optString("src", ""))
                if (src.isNotBlank()) {
                    Log.d(TAG, "Resolved from sources: $src")
                    return src
                }
            }

            Log.w(TAG, "No file/sources found in decrypted media")
            return hydraxUrl
        } catch (e: Exception) {
            Log.e(TAG, "resolveStreamUrlSync failed: ${e.message}", e)
            return hydraxUrl
        }
    }

    private fun extractSlug(url: String): String {
        val match = Regex("""[?&]v=([A-Za-z0-9_\-]+)""").find(url)
        return match?.groupValues?.get(1) ?: ""
    }

    private fun decryptMedia(userId: String, slug: String, md5Id: String, encryptedMedia: String): String {
        val keyMaterial = "$userId:$slug:$md5Id"
        Log.d(TAG, "Key material: $keyMaterial")

        val md5Digest = MessageDigest.getInstance("MD5")
        val md5Bytes = md5Digest.digest(keyMaterial.toByteArray(Charsets.US_ASCII))
        val md5Hex = md5Bytes.joinToString("") { "%02x".format(it) }
        Log.d(TAG, "MD5 hex: $md5Hex")

        val keyBytes = md5Hex.toByteArray(Charsets.US_ASCII)
        val counter = keyBytes.copyOfRange(0, 16)

        val encryptedBytes = ByteArray(encryptedMedia.length)
        for (i in encryptedMedia.indices) {
            encryptedBytes[i] = encryptedMedia[i].code.toByte()
        }

        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        val secretKey = SecretKeySpec(keyBytes, "AES")
        val ivSpec = IvParameterSpec(counter)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, ivSpec)

        val decryptedBytes = cipher.doFinal(encryptedBytes)
        return String(decryptedBytes, Charsets.UTF_8)
    }
}
