package com.abdorefvt.mishkat

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.PermissionRequest
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingWebPermissionRequest: PermissionRequest? = null

    inner class MediaBridge {
        @JavascriptInterface fun playbackChanged(playing: Boolean) {
            val intent = Intent(this@MainActivity, MediaPlaybackService::class.java)
            if (playing) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
                else startService(intent)
            } else {
                stopService(intent)
            }
        }
    }

    private val filePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = filePathCallback ?: return@registerForActivityResult
        val data = result.data
        val uris = if (result.resultCode == RESULT_OK) when {
            data?.clipData != null -> Array(data.clipData!!.itemCount) { i -> data.clipData!!.getItemAt(i).uri }
            data?.data != null -> arrayOf(data.data!!)
            else -> null
        } else null
        callback.onReceiveValue(uris)
        filePathCallback = null
    }
    private val webPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val request = pendingWebPermissionRequest
        pendingWebPermissionRequest = null
        if (request != null) {
            val grantedResources = request.resources.filter { resource ->
                when (resource) {
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    else -> false
                }
            }
            if (grantedResources.size == request.resources.size && grantedResources.isNotEmpty()) {
                request.grant(grantedResources.toTypedArray())
            } else request.deny()
        }
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { requestExactAlarmAccess() }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Mishkat)
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.WHITE
        window.navigationBarColor = android.graphics.Color.WHITE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        webView = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.WHITE)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadsImagesAutomatically = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
            }
            addJavascriptInterface(MediaBridge(), "MishkatNative")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    return when (uri.scheme?.lowercase()) {
                        "http", "https" -> false
                        "mailto" -> {
                            try {
                                startActivity(Intent(Intent.ACTION_SENDTO, uri))
                            } catch (_: Exception) {
                                Toast.makeText(this@MainActivity, "لا يوجد تطبيق بريد إلكتروني مثبت", Toast.LENGTH_LONG).show()
                            }
                            true
                        }
                        "tel" -> {
                            try { startActivity(Intent(Intent.ACTION_DIAL, uri)) } catch (_: Exception) { }
                            true
                        }
                        else -> true
                    }
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    installMediaHooks()
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    val permissionRequest = request ?: return
                    runOnUiThread {
                        val required = mutableSetOf<String>()
                        var supported = true
                        permissionRequest.resources.forEach { resource ->
                            when (resource) {
                                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> required.add(Manifest.permission.CAMERA)
                                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> required.add(Manifest.permission.RECORD_AUDIO)
                                else -> supported = false
                            }
                        }
                        if (!supported || required.isEmpty()) {
                            permissionRequest.deny()
                            return@runOnUiThread
                        }
                        val missing = required.filter {
                            ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED
                        }
                        if (missing.isEmpty()) {
                            permissionRequest.grant(permissionRequest.resources)
                        } else {
                            pendingWebPermissionRequest?.deny()
                            pendingWebPermissionRequest = permissionRequest
                            webPermissionLauncher.launch(missing.toTypedArray())
                        }
                    }
                }

                override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                    if (pendingWebPermissionRequest == request) pendingWebPermissionRequest = null
                }

                override fun onShowFileChooser(view: WebView?, callback: ValueCallback<Array<Uri>>?, params: FileChooserParams?): Boolean {
                    filePathCallback?.onReceiveValue(null)
                    filePathCallback = callback
                    return try {
                        val intent = params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "*/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        filePicker.launch(intent)
                        true
                    } catch (_: Exception) {
                        filePathCallback = null
                        false
                    }
                }
            }
        }
        setContentView(webView)
        if (savedInstanceState == null) webView.loadUrl("https://mishkaatt.framer.website/") else webView.restoreState(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestExactAlarmAccess()
        }
        NotificationScheduler.schedule(this)
    }

    private fun requestExactAlarmAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(android.app.AlarmManager::class.java)
            if (!alarmManager.canScheduleExactAlarms()) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(Uri.parse("package:$packageName")) )
                } catch (_: Exception) {
                    // The scheduler falls back to an inexact idle-aware alarm if access is unavailable.
                }
            }
        }
    }

    private fun installMediaHooks() {
        webView.evaluateJavascript("""
            (function() {
              if (window.__mishkatHooksInstalled) return;
              window.__mishkatHooksInstalled = true;
              var lastPlaying = null;
              var syncQueued = false;

              function sync() {
                syncQueued = false;
                var nodes = document.querySelectorAll('audio,video');
                var active = false;
                for (var i = 0; i < nodes.length; i++) {
                  var media = nodes[i];
                  if (!media.paused && !media.ended) {
                    active = true;
                    break;
                  }
                }
                if (lastPlaying !== active) {
                  lastPlaying = active;
                  try {
                    if (window.MishkatNative) window.MishkatNative.playbackChanged(active);
                  } catch (e) {}
                }
              }

              function scheduleSync() {
                if (syncQueued) return;
                syncQueued = true;
                if (window.requestAnimationFrame) {
                  window.requestAnimationFrame(sync);
                } else {
                  window.setTimeout(sync, 0);
                }
              }

              // Media events do not bubble, so capture them at document level.
              // This avoids polling the entire page every 500ms.
              ['play', 'playing', 'pause', 'ended', 'emptied', 'abort'].forEach(function(eventName) {
                document.addEventListener(eventName, scheduleSync, true);
              });

              sync();
            })();
        """.trimIndent(), null)
    }

    override fun onResume() {
        super.onResume()
        NotificationScheduler.schedule(this)
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            filePathCallback?.onReceiveValue(null)
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

}
