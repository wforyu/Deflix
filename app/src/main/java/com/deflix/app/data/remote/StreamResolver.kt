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

    data class ResolvedStream(
        val url: String,
        val referer: String,
        val quality: String = ""
    )

    fun resolveAllQualities(html: String, hydraxUrl: String): List<ResolvedStream> {
        val slug = extractSlug(hydraxUrl)
        if (slug.isBlank()) {
            Log.w(TAG, "No slug found in $hydraxUrl")
            return emptyList()
        }
        Log.d(TAG, "Resolving for slug: $slug")

        val result = tryResolvePlayerConfig(html, slug, hydraxUrl)
        if (result.isNotEmpty()) return result

        val single = resolveStreamUrlSync(html, hydraxUrl)
        if (single != hydraxUrl) {
            return listOf(ResolvedStream(url = single, referer = "https://abysscdn.com/?v=$slug"))
        }
        return emptyList()
    }

    private fun tryResolvePlayerConfig(html: String, slug: String, hydraxUrl: String): List<ResolvedStream> {
        val pattern = Regex("""PLAYER\(atob\("(.*?)"\s*\)""")
        val match = pattern.find(html) ?: run {
            Log.w(TAG, "PLAYER(atob(...)) pattern not found")
            return emptyList()
        }
        val b64Config = match.groupValues[1]
        Log.d(TAG, "Found PLAYER atob config, length=${b64Config.length}")

        val configJson = String(Base64.decode(b64Config, Base64.DEFAULT), Charsets.UTF_8)
        Log.d(TAG, "Player config JSON: ${configJson.take(300)}")

        val config = JSONObject(configJson)
        val domain = config.optString("domain", "")
        val videoId = config.optString("id", "")
        val sources = config.optJSONArray("sources")

        if (domain.isBlank() || videoId.isBlank()) {
            Log.w(TAG, "Missing domain or id in player config")
            return emptyList()
        }

        val sourceLabels = mutableSetOf<String>()
        if (sources != null) {
            for (i in 0 until sources.length()) {
                sourceLabels.add(sources.getString(i))
            }
        }
        Log.d(TAG, "Player config: domain=$domain, id=$videoId, sources=$sourceLabels")

        val referer = "https://abysscdn.com/?v=$slug"
        val streams = mutableListOf<ResolvedStream>()

        val prefixMap = linkedMapOf(
            "" to "360p",
            "www" to "720p",
            "whw" to "1080p"
        )

        for ((prefix, quality) in prefixMap) {
            if (sourceLabels.isNotEmpty()) {
                if (prefix == "" && !sourceLabels.any { it == "sd" || it == "mHd" }) continue
                if (prefix == "www" && !sourceLabels.contains("hd")) continue
                if (prefix == "whw" && !sourceLabels.contains("fullHd")) continue
            }
            val url = "https://$domain/$prefix$videoId"
            Log.d(TAG, "Resolved stream: $quality = $url")
            streams.add(ResolvedStream(url = url, referer = referer, quality = quality))
        }

        return streams
    }

    fun resolveStreamUrlSync(html: String, hydraxUrl: String): String {
        try {
            val slug = extractSlug(hydraxUrl)
            if (slug.isBlank()) {
                Log.w(TAG, "No slug found in $hydraxUrl")
                return hydraxUrl
            }
            Log.d(TAG, "Resolving (datas blob) for slug: $slug")

            val b64Pattern = Regex("""window\.addEventListener\("load",\s*\(\)\s*=>\s*\{[^;]*const\s+datas\s*=\s*"([A-Za-z0-9+/=]+)"""")
            val match = b64Pattern.find(html)
            if (match == null) {
                Log.w(TAG, "Base64 config blob not found")
                return hydraxUrl
            }
            val b64Config = match.groupValues[1]
            Log.d(TAG, "Found config blob, length=${b64Config.length}")

            val configJson = String(Base64.decode(b64Config, Base64.DEFAULT), Charsets.ISO_8859_1)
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

            return extractUrlFromMediaJson(mediaObj, hydraxUrl)
        } catch (e: Exception) {
            Log.e(TAG, "resolveStreamUrlSync failed: ${e.message}", e)
            return hydraxUrl
        }
    }

    fun resolveFromDatasBlob(b64Config: String): String {
        try {
            val configJson = String(Base64.decode(b64Config, Base64.DEFAULT), Charsets.ISO_8859_1)
            Log.d(TAG, "resolveFromDatasBlob config: ${configJson.take(200)}")

            val config = JSONObject(configJson)
            val userId = config.optString("user_id", "")
            val slug = config.optString("slug", "")
            val md5Id = config.optInt("md5_id", 0)
            val media = config.optString("media", "")

            if (userId.isBlank() || slug.isBlank() || media.isBlank()) {
                Log.w(TAG, "resolveFromDatasBlob: missing config fields")
                return ""
            }

            val decrypted = decryptMedia(userId, slug, md5Id.toString(), media)
            Log.d(TAG, "resolveFromDatasBlob decrypted: ${decrypted.take(500)}")

            val mediaObj = try {
                JSONObject(decrypted)
            } catch (e: Exception) {
                Log.w(TAG, "resolveFromDatasBlob: decrypted not JSON")
                return ""
            }

            return extractUrlFromMediaJson(mediaObj, "")
        } catch (e: Exception) {
            Log.e(TAG, "resolveFromDatasBlob failed: ${e.message}", e)
            return ""
        }
    }

    private fun extractUrlFromMediaJson(mediaObj: JSONObject, fallback: String): String {
        val file = mediaObj.optString("file", "")
        if (file.isNotBlank()) {
            Log.d(TAG, "extractUrl: top-level file=$file")
            return file
        }
        val topSources = mediaObj.optJSONArray("sources")
        if (topSources != null && topSources.length() > 0) {
            val src = topSources.getJSONObject(0).optString("file",
                topSources.getJSONObject(0).optString("src", ""))
            if (src.isNotBlank()) {
                Log.d(TAG, "extractUrl: top-level sources src=$src")
                return src
            }
        }
        for (formatKey in listOf("mp4", "hls", "dash")) {
            val formatObj = mediaObj.optJSONObject(formatKey) ?: continue
            Log.d(TAG, "extractUrl: found format key '$formatKey'")
            val sources = formatObj.optJSONArray("sources")
            if (sources != null && sources.length() > 0) {
                for (i in 0 until sources.length()) {
                    val src = sources.getJSONObject(i)
                    val url = src.optString("url", "")
                    val path = src.optString("path", "")
                    val partSize = src.optInt("partSize", -1)
                    if (url.isNotBlank()) {
                        val fullUrl = if (path.isNotBlank()) "$url/$path" else url
                        Log.d(TAG, "extractUrl: $formatKey source[$i] url=$fullUrl (partSize=$partSize)")
                        return fullUrl
                    }
                }
            }
            val firstDatas = formatObj.optJSONArray("fristDatas")
            if (firstDatas != null && firstDatas.length() > 0) {
                val fdUrl = firstDatas.getJSONObject(0).optString("url", "")
                if (fdUrl.isNotBlank()) {
                    Log.d(TAG, "extractUrl: $formatKey fristDatas url=$fdUrl")
                    return fdUrl
                }
            }
        }
        Log.w(TAG, "extractUrl: no URL found, returning fallback")
        return fallback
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
