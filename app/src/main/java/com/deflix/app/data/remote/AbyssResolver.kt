package com.deflix.app.data.remote

import android.content.Context
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

object AbyssResolver {
    private const val TAG = "AbyssResolver"

    suspend fun resolveViaWebView(context: Context, abyssUrl: String): String {
        return withContext(Dispatchers.Main) {
            val deferred = CompletableDeferred<String>()
            try {
                var resolved = false

                val webView = WebView(context.applicationContext).apply {
                    layoutParams = ViewGroup.LayoutParams(1, 1)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.userAgentString =
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                }

                val bridge = object {
                    @JavascriptInterface
                    fun onStreamUrl(url: String) {
                        Log.d(TAG, "JS bridge stream URL: ${url.take(150)}")
                        if (url.isNotBlank() && !resolved) {
                            resolved = true
                            deferred.complete(url)
                        }
                    }
                }
                webView.addJavascriptInterface(bridge, "AbyssBridge")

                webView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                        val url = request?.url?.toString() ?: ""
                        if (url.startsWith("https://abyss.to") || url.contains("abyss.to")) {
                            Log.d(TAG, "Blocked redirect to: $url")
                            return true
                        }
                        return false
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        Log.d(TAG, "onPageFinished: $url")
                        val blockRedirect = """
                            (function() {
                                try {
                                    Object.defineProperty(window, '_origLocation', { value: window.location });
                                    window.location = new Proxy(window.location, {
                                        set: function() { return true; },
                                        get: function(target, prop) {
                                            if (prop === 'assign' || prop === 'replace' || prop === 'href') {
                                                return function() {};
                                            }
                                            return target[prop];
                                        }
                                    });
                                } catch(e) {}
                            })();
                        """.trimIndent()
                        view?.evaluateJavascript(blockRedirect) {}

                        val extractScript = """
                            (function() {
                                try {
                                    var scripts = document.querySelectorAll('script');
                                    for (var i = 0; i < scripts.length; i++) {
                                        var text = scripts[i].textContent || '';
                                        var match = text.match(/const\s+datas\s*=\s*"([A-Za-z0-9+\/=]+)"/);
                                        if (match && match[1].length > 100) {
                                            AbyssBridge.onStreamUrl(match[1]);
                                            return 'found:' + match[1].length;
                                        }
                                    }
                                    return 'not_found';
                                } catch(e) {
                                    return 'error:' + e.message;
                                }
                            })();
                        """.trimIndent()
                        view?.postDelayed({
                            view.evaluateJavascript(extractScript) { result ->
                                Log.d(TAG, "Initial extract: $result")
                            }
                        }, 1000)
                    }
                }

                webView.loadUrl(abyssUrl)

                for (attempt in 1..8) {
                    delay(2000)
                    if (resolved) break

                    val datasScript = """
                        (function() {
                            try {
                                var scripts = document.querySelectorAll('script');
                                for (var i = 0; i < scripts.length; i++) {
                                    var text = scripts[i].textContent || '';
                                    var match = text.match(/const\s+datas\s*=\s*"([A-Za-z0-9+\/=]+)"/);
                                    if (match && match[1].length > 100) {
                                        return match[1];
                                    }
                                }
                                return '';
                            } catch(e) {
                                return '';
                            }
                        })();
                    """.trimIndent()
                    val datas = webView.evaluateJavascriptSync(datasScript)
                    val cleanDatas = datas?.trim('"') ?: ""
                    Log.d(TAG, "Attempt $attempt, datas length: ${cleanDatas.length}")

                    if (cleanDatas.length > 100) {
                        val streamUrl = StreamResolver.resolveFromDatasBlob(cleanDatas)
                        Log.d(TAG, "Resolved from datas blob: ${streamUrl.take(150)}")
                        if (streamUrl.isNotBlank() && streamUrl != abyssUrl) {
                            resolved = true
                            deferred.complete(streamUrl)
                        }
                    }
                }

                if (!resolved) {
                    Log.w(TAG, "Failed to resolve abyss URL after all attempts")
                    deferred.complete(abyssUrl)
                }

                val result = deferred.await()
                webView.destroy()
                result
            } catch (e: Exception) {
                Log.e(TAG, "resolveViaWebView failed: ${e.message}", e)
                abyssUrl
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
}
