package com.example.rkrestaurantpartner

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.ValueCallback
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.rkrestaurantpartner.ui.theme.RkRestaurantPartnerTheme
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    companion object {
        const val PREFS_NAME = "rk_partner_settings"
        const val KEY_ORDER_SOUND_ENABLED = "order_sound_enabled"
        // Keep this host identical to the URL loaded below.
        private const val PARTNER_HOST = "96ef55bd.foodshop-ahw.pages.dev"
        private const val PARTNER_URL = "https://96ef55bd.foodshop-ahw.pages.dev/shop"
    }

    private var shopWebView: WebView? = null
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private val fileChooserRequestCode = 4107

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                android.util.Log.d("RK_FCM", "Notification permission granted")
            } else {
                android.util.Log.w("RK_FCM", "Notification permission denied")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getFcmTokenForLog()

        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        setContent {
            RkRestaurantPartnerTheme {
                var isLoading by remember { mutableStateOf(true) }

                BackHandler(enabled = shopWebView?.canGoBack() == true) {
                    shopWebView?.goBack()
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ComposeColor.White)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            WebView(context).apply {
                                shopWebView = this
                                setBackgroundColor(Color.WHITE)
                                isFocusable = true
                                isFocusableInTouchMode = true

                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    defaultFocusHighlightEnabled = false
                                }

                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.loadsImagesAutomatically = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true

                                isLongClickable = false
                                setOnLongClickListener { true }

                                addJavascriptInterface(RkFcmJavascriptBridge(), "RKFCM")

                                webChromeClient = object : WebChromeClient() {
                                    override fun onShowFileChooser(
                                        webView: WebView?,
                                        filePathCallback: ValueCallback<Array<Uri>>?,
                                        fileChooserParams: FileChooserParams?
                                    ): Boolean {
                                        this@MainActivity.fileChooserCallback?.onReceiveValue(null)
                                        this@MainActivity.fileChooserCallback = filePathCallback

                                        return try {
                                            val pickImage = Intent(Intent.ACTION_GET_CONTENT).apply {
                                                addCategory(Intent.CATEGORY_OPENABLE)
                                                type = "image/*"
                                            }
                                            val chooser = Intent.createChooser(pickImage, "Choose food photo")
                                            startActivityForResult(chooser, fileChooserRequestCode)
                                            true
                                        } catch (error: Exception) {
                                            this@MainActivity.fileChooserCallback?.onReceiveValue(null)
                                            this@MainActivity.fileChooserCallback = null
                                            false
                                        }
                                    }

                                    override fun onJsConfirm(
                                        view: WebView?,
                                        url: String?,
                                        message: String?,
                                        result: JsResult?
                                    ): Boolean {
                                        android.app.AlertDialog.Builder(this@MainActivity)
                                            .setMessage(message ?: "Are you sure?")
                                            .setPositiveButton("Delete") { _, _ -> result?.confirm() }
                                            .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
                                            .setOnCancelListener { result?.cancel() }
                                            .show()
                                        return true
                                    }

                                    override fun onJsPrompt(
                                        view: WebView?,
                                        url: String?,
                                        message: String?,
                                        defaultValue: String?,
                                        result: JsPromptResult?
                                    ): Boolean {
                                        val input = EditText(this@MainActivity).apply {
                                            setText(defaultValue.orEmpty())
                                            setSelection(text.length)
                                            hint = "Category name"
                                        }
                                        AlertDialogBuilder.show(
                                            activity = this@MainActivity,
                                            title = message ?: "Enter category name",
                                            input = input,
                                            result = result
                                        )
                                        return true
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView,
                                        request: WebResourceRequest
                                    ): Boolean {
                                        val uri = request.url
                                        val isTrustedPartnerPage =
                                            uri.scheme == "https" && uri.host == PARTNER_HOST

                                        if (isTrustedPartnerPage) return false

                                        return try {
                                            startActivity(Intent(Intent.ACTION_VIEW, uri))
                                            true
                                        } catch (_: Exception) {
                                            true
                                        }
                                    }

                                    override fun onPageStarted(
                                        view: WebView,
                                        url: String?,
                                        favicon: android.graphics.Bitmap?
                                    ) {
                                        isLoading = true
                                    }

                                    override fun onPageFinished(view: WebView, url: String?) {
                                        isLoading = false
                                        // Sync the saved native preference into the page on every load.
                                        val enabled = isOrderSoundEnabled()
                                        view.evaluateJavascript(
                                            "window.onNativeOrderSoundSetting && window.onNativeOrderSoundSetting($enabled);",
                                            null
                                        )
                                    }
                                }

                                loadUrl(PARTNER_URL)
                            }
                        }
                    )

                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = ComposeColor(0xFF16A36A)
                        )
                    }
                }
            }
        }
    }

    private fun isOrderSoundEnabled(): Boolean {
        return getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ORDER_SOUND_ENABLED, true)
    }

    private fun setOrderSoundEnabled(enabled: Boolean) {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ORDER_SOUND_ENABLED, enabled)
            .apply()
    }

    inner class RkFcmJavascriptBridge {
        @JavascriptInterface
        fun requestFcmToken() {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    android.util.Log.e("RK_FCM", "FCM token request failed", task.exception)
                    return@addOnCompleteListener
                }

                val token = task.result ?: return@addOnCompleteListener
                val safeToken = JSONObject.quote(token)

                runOnUiThread {
                    shopWebView?.evaluateJavascript(
                        "window.onRkFcmToken && window.onRkFcmToken($safeToken);",
                        null
                    )
                }
            }
        }

        @JavascriptInterface
        fun setOrderSoundEnabled(enabled: Boolean) {
            this@MainActivity.setOrderSoundEnabled(enabled)
            android.util.Log.d("RK_FCM", "Order sound preference updated: $enabled")
        }

        @JavascriptInterface
        fun isOrderSoundEnabled(): Boolean {
            return this@MainActivity.isOrderSoundEnabled()
        }
    }

    private fun getFcmTokenForLog() {
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                android.util.Log.e("RK_FCM", "FCM token failed", task.exception)
                return@addOnCompleteListener
            }
            val token = task.result ?: return@addOnCompleteListener
            android.util.Log.d("RK_FCM", "FCM token ready: ${token.take(12)}...")
        }
    }

    @Deprecated("Deprecated in Android API; retained for WebView file chooser compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == fileChooserRequestCode) {
            val callback = fileChooserCallback
            fileChooserCallback = null
            val results = if (resultCode == Activity.RESULT_OK && data?.data != null) {
                arrayOf(data.data!!)
            } else {
                null
            }
            callback?.onReceiveValue(results)
        }
    }

    override fun onDestroy() {
        fileChooserCallback?.onReceiveValue(null)
        fileChooserCallback = null

        shopWebView?.apply {
            removeJavascriptInterface("RKFCM")
            stopLoading()
            webChromeClient = null
            webViewClient = WebViewClient()
            destroy()
        }
        shopWebView = null

        super.onDestroy()
    }
}

private object AlertDialogBuilder {
    fun show(
        activity: ComponentActivity,
        title: String,
        input: EditText,
        result: JsPromptResult?
    ) {
        val dialog = android.app.AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("Add") { _, _ -> result?.confirm(input.text.toString()) }
            .setNegativeButton("Cancel") { _, _ -> result?.cancel() }
            .create()

        dialog.setOnCancelListener { result?.cancel() }
        dialog.show()
    }
}
