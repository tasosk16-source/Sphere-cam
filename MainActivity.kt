package com.spherecam.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private var pendingRequest: PermissionRequest? = null
    private val cameraCode = 1001
    private val appHost = "appassets.androidplatform.net"
    private val appOrigin = "https://appassets.androidplatform.net"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain(appHost)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this)
        setContentView(webView)

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.mediaPlaybackRequiresUserGesture = false
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                return assetLoader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                return request.url.host != appHost
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    val fromApp = request.origin.toString().trimEnd('/') == appOrigin
                    val wantsCamera =
                        request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                    if (!fromApp || !wantsCamera) {
                        request.deny()
                    } else if (checkSelfPermission(Manifest.permission.CAMERA)
                        == PackageManager.PERMISSION_GRANTED
                    ) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
                    } else {
                        pendingRequest = request
                        requestPermissions(arrayOf(Manifest.permission.CAMERA), cameraCode)
                    }
                }
            }
        }

        // Export of photos: the page downloads blob: URLs, which WebView ignores by default.
        webView.addJavascriptInterface(SaveBridge(), "SphereBridge")
        webView.setDownloadListener { url, _, _, _, _ ->
            if (url.startsWith("blob:")) {
                val js = "(function(){" +
                    "var x=new XMLHttpRequest();" +
                    "x.open('GET','" + url + "',true);" +
                    "x.responseType='blob';" +
                    "x.onload=function(){" +
                    "var r=new FileReader();" +
                    "r.onloadend=function(){SphereBridge.save(r.result);};" +
                    "r.readAsDataURL(x.response);" +
                    "};" +
                    "x.send();" +
                    "})();"
                webView.evaluateJavascript(js, null)
            }
        }

        webView.loadUrl("$appOrigin/assets/index.html")
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == cameraCode) {
            val req = pendingRequest
            pendingRequest = null
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                req?.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
            } else {
                req?.deny()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    inner class SaveBridge {
        @JavascriptInterface
        fun save(dataUrl: String) {
            try {
                val comma = dataUrl.indexOf(',')
                val header = dataUrl.substring(0, comma)
                var mime = header.removePrefix("data:").substringBefore(';')
                if (mime.isEmpty()) mime = "image/jpeg"
                val bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
                val ext = if (mime.contains("png")) "png"
                else if (mime.contains("webp")) "webp"
                else "jpg"
                val name = "SphereCam_" + System.currentTimeMillis() + "." + ext

                val values = ContentValues()
                values.put(MediaStore.Images.Media.DISPLAY_NAME, name)
                values.put(MediaStore.Images.Media.MIME_TYPE, mime)
                values.put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/SphereCam"
                )
                val uri = contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                ) ?: throw IllegalStateException("insert failed")
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }

                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "Αποθηκεύτηκε στη Γκαλερί (Pictures/SphereCam)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "Σφάλμα αποθήκευσης: " + e.message,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }
}
