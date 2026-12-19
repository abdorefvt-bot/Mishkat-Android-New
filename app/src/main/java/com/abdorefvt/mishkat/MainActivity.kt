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
    private var receiverRegistered = false
    private var pendingWebPermissionRequest: PermissionRequest? = null

    inner class MediaBridge {
        @JavascriptInterface fun playbackChanged(playing: Boolean) {
            val action = if (playing) MediaPlaybackService.ACTION_PLAY else MediaPlaybackService.ACTION_PAUSE
            val intent = Intent(this@MainActivity, MediaPlaybackService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= 26 && playing) startForegroundService(intent) else startService(intent)
        }
    }

    private val mediaReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val command = intent?.getStringExtra(MediaPlaybackService.EXTRA_COMMAND) ?: return
            val js = if (command == MediaPlaybackService.ACTION_PLAY) "play" else "pause"
            if (::webView.isInitialized) webView.evaluateJavascript("window.__mishkatMediaControl && window.__mishkatMediaControl('$js');", null)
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
              window.__mishkatLastPlaying = false;
              function sync() {
                var nodes = Array.from(document.querySelectorAll('audio,video'));
                var active = nodes.some(function(n) { return !n.paused && !n.ended; });
                if (window.__mishkatLastPlaying !== active) {
                  window.__mishkatLastPlaying = active;
                  try { window.MishkatNative.playbackChanged(active); } catch(e) {}
                }
              }
              function bind(root) {
                if (!root) return;
                var nodes = [];
                if (root.matches && root.matches('audio,video')) nodes.push(root);
                if (root.querySelectorAll) nodes = nodes.concat(Array.from(root.querySelectorAll('audio,video')));
                nodes.forEach(function(n) {
                  if (n.__mishkatBound) return;
                  n.__mishkatBound = true;
                  ['play','playing','pause','ended','emptied'].forEach(function(e) { n.addEventListener(e, sync); });
                });
              }
              bind(document);
              new MutationObserver(function(ms) { ms.forEach(function(m) { m.addedNodes.forEach(bind); }); sync(); })
                .observe(document.documentElement, {childList:true,subtree:true});
              window.__mishkatMediaControl = function(cmd) {
                var nodes = Array.from(document.querySelectorAll('audio,video'));
                if (cmd === 'pause') {
                  window.__mishkatLastPlaying = false;
                  nodes.forEach(function(n) { try { n.pause(); } catch(e) {} });
                }
                if (cmd === 'play') {
                  window.__mishkatLastPlaying = true;
                  var n = nodes.find(function(x) { return x.paused && x.currentSrc; });
                  if (n) { var p = n.play(); if (p && p.catch) p.catch(function(){}); }
                }
                sync();
              };
              sync();
              setInterval(sync, 1500);
            })();
        """.trimIndent(), null)
    }

    override fun onResume() {
        super.onResume()
        NotificationScheduler.schedule(this)
    }

    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            val filter = IntentFilter(MediaPlaybackService.ACTION_MEDIA_COMMAND)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(mediaReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(mediaReceiver, filter)
            receiverRegistered = true
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) { unregisterReceiver(mediaReceiver); receiverRegistered = false }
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
