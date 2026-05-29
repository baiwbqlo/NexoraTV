package com.example

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.JavascriptInterface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WebViewScreen()
                }
            }
        }
    }
}

// Helper to reliably retrieve host Activity from a Compose Context
fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

// JS Interface to bridge exiting app safely when SPA navigation hits the root screen
class WebAppInterface(private val activity: Activity) {
    @JavascriptInterface
    fun exitApp() {
        activity.runOnUiThread {
            activity.finish()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewScreen() {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Support system back gestures inside WebView context
    BackHandler(enabled = webViewRef != null) {
        webViewRef?.let { webView ->
            if (webView.canGoBack()) {
                webView.goBack()
            } else {
                // If SPA modal overlays or views are open, inject a JS call to close them gracefully
                webView.evaluateJavascript("if (typeof closeActiveOverlays === 'function') { closeActiveOverlays(); } else { window.history.back(); }", null)
            }
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                
                // Configure focus capabilities to prevent Gboard/IMM InputDispatcher channel crashes
                isFocusable = true
                isFocusableInTouchMode = true
                requestFocus(View.FOCUS_DOWN)

                // Configure super premium webview settings for heavy video rendering and local databases
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = true
                    allowContentAccess = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                
                webViewClient = object : WebViewClient() {
                    // Force the SPA content to stay within this webview context
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                        return false
                    }
                }
                
                val hostActivity = context.findActivity()
                if (hostActivity != null) {
                    addJavascriptInterface(WebAppInterface(hostActivity), "AndroidApp")
                }

                // Setup an optimized WebChromeClient that supports standard HTML5 full-screen requests elegantly without crashing
                webChromeClient = object : WebChromeClient() {
                    private var customView: View? = null
                    private var customViewCallback: CustomViewCallback? = null

                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                        super.onShowCustomView(view, callback)
                        if (customView != null) {
                            onHideCustomView()
                            return
                        }
                        customView = view
                        customViewCallback = callback
                        
                        hostActivity?.let { activity ->
                            val decorView = activity.window.decorView as ViewGroup
                            decorView.addView(customView, ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            ))
                            // Hide the status/navigation bars for full-screen immersive video playing
                            activity.window.decorView.systemUiVisibility = (
                                View.SYSTEM_UI_FLAG_FULLSCREEN or
                                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            )
                        }
                    }

                    override fun onHideCustomView() {
                        super.onHideCustomView()
                        if (customView == null) return
                        
                        hostActivity?.let { activity ->
                            val decorView = activity.window.decorView as ViewGroup
                            decorView.removeView(customView)
                            activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
                        }
                        
                        customView = null
                        customViewCallback?.onCustomViewHidden()
                        customViewCallback = null
                    }
                }

                loadUrl("file:///android_asset/index.html")
                webViewRef = this
            }
        },
        update = { webView ->
            webViewRef = webView
        }
    )
}
