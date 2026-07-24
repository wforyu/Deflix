package com.deflix.app.data.remote

import android.content.Context
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.deflix.app.data.model.PageTokens
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject

@OptIn(ExperimentalCoroutinesApi::class)
object TokenExtractor {
    private const val TAG = "TokenExtractor"

    @Volatile
    private var capturedMovieId = ""
    @Volatile
    private var capturedCat = ""
    @Volatile
    private var capturedTag = ""

    suspend fun extractTokens(context: Context, url: String): PageTokens {
        return withContext(Dispatchers.Main) {
            try {
                capturedMovieId = ""
                capturedCat = ""
                capturedTag = ""

                val webView = WebView(context.applicationContext).apply {
                    layoutParams = ViewGroup.LayoutParams(1, 1)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.userAgentString =
                        "Mozilla/5.0 (Linux; Android 10; Pixel 4) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                }

                val tokensDeferred = CompletableDeferred<PageTokens>()

                val bridge = object {
                    @JavascriptInterface
                    fun onInitEpisodeList(movieId: String, cat: String, tag: String) {
                        Log.d(TAG, "JS bridge: initEpisodeList($movieId, $cat, $tag)")
                        capturedMovieId = movieId
                        capturedCat = cat
                        capturedTag = tag
                    }
                }
                webView.addJavascriptInterface(bridge, "DeflixBridge")

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        Log.d(TAG, "onPageFinished: $loadedUrl")
                        val hookScript = """
                            (function() {
                                try {
                                    var origInit = window.initEpisodeList;
                                    window.initEpisodeList = function(a, b, c) {
                                        try { DeflixBridge.onInitEpisodeList(a, b, c); } catch(e) {}
                                        if (origInit) return origInit.apply(this, arguments);
                                    };
                                    var origLoadEp = window.loadEpisode;
                                    window.loadEpisode = function(a, b, c) {
                                        try { DeflixBridge.onInitEpisodeList(a, b, c); } catch(e) {}
                                        if (origLoadEp) return origLoadEp.apply(this, arguments);
                                    };
                                } catch(e) {}
                            })();
                        """.trimIndent()
                        view?.evaluateJavascript(hookScript) {
                            Log.d(TAG, "Hook injected")
                        }
                    }
                }

                webView.loadUrl(url)

                var extracted = false
                for (attempt in 1..10) {
                    delay(2000)
                    Log.d(TAG, "Polling attempt $attempt, capturedMovieId=$capturedMovieId")

                    val result = webView.evaluateJavascriptSync(buildExtractScript())
                    Log.d(TAG, "JS poll result: ${result?.take(300)}")
                    val tokens = parseJsResult(result ?: "")

                    val movieId = tokens.movieId.ifBlank { capturedMovieId }
                    val cat = tokens.cat.ifBlank { capturedCat }
                    val tag = tokens.tag.ifBlank { capturedTag }

                    if (tokens.c.isNotBlank()) {
                        val finalTokens = tokens.copy(
                            movieId = movieId,
                            cat = cat,
                            tag = tag
                        )
                        Log.d(TAG, "Tokens extracted: $finalTokens")
                        tokensDeferred.complete(finalTokens)
                        extracted = true
                        break
                    }
                }

                if (!extracted) {
                    Log.w(TAG, "Failed to extract tokens after 10 attempts")
                    tokensDeferred.complete(PageTokens())
                }

                val result = tokensDeferred.await()
                webView.destroy()
                return@withContext result

            } catch (e: Exception) {
                Log.e(TAG, "extractTokens failed: ${e.message}", e)
                return@withContext PageTokens()
            }
        }
    }

    private suspend fun WebView.evaluateJavascriptSync(script: String): String? {
        return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            evaluateJavascript(script) { value ->
                if (cont.isActive) {
                    cont.resumeWith(Result.success(value))
                }
            }
        }
    }

    private fun buildExtractScript(): String {
        return """
            (function() {
                try {
                    var rawT = window.t || '';
                    var tVal = rawT;
                    var verVal = window.ver || '';
                    
                    if (rawT.indexOf('&ver=') !== -1) {
                        var parts = rawT.split('&ver=');
                        tVal = parts[0];
                        verVal = verVal || parts[1] || '';
                    }
                    
                    return JSON.stringify({
                        c: window.c || '',
                        t: tVal,
                        ver: verVal,
                        c_api_host: window.c_api_host || '',
                        movie_id: window.movie_id || '',
                        cat: window.cat || '',
                        tag: window.tag || ''
                    });
                } catch(e) {
                    return JSON.stringify({error: e.message});
                }
            })();
        """.trimIndent()
    }

    private fun parseJsResult(jsResult: String): PageTokens {
        try {
            val jsonStr = jsResult.trim('"').replace("\\\"", "\"")
            val obj = JSONObject(jsonStr)
            return PageTokens(
                c = obj.optString("c", ""),
                t = obj.optString("t", ""),
                ver = obj.optString("ver", ""),
                cApiHost = obj.optString("c_api_host", "https://api.nonton.bid/c_api"),
                movieId = obj.optString("movie_id", ""),
                cat = obj.optString("cat", ""),
                tag = obj.optString("tag", "")
            )
        } catch (e: Exception) {
            Log.e(TAG, "parseJsResult failed: $jsResult", e)
            return PageTokens()
        }
    }
}
