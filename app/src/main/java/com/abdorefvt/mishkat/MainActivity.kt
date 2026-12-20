package com.abdorefvt.mishkat

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.net.Uri
import android.content.pm.PackageManager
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
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var restorePositionOnLoad = false

    private val mediaControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.getStringExtra(MediaPlaybackService.EXTRA_CONTROL_ACTION) ?: return
            val position = intent.getLongExtra(MediaPlaybackService.EXTRA_POSITION, 0L)
            val script = when (action) {
                MediaPlaybackService.ACTION_CONTROL_TOGGLE -> """
                    (function() {
                      var nodes = Array.from(document.querySelectorAll('audio,video'));
                      var media = nodes.find(function(item) { return !item.paused && !item.ended; }) || nodes[0];
                      if (!media) return;
                      if (media.paused) { var p = media.play(); if (p && p.catch) p.catch(function() {}); }
                      else media.pause();
                    })();
                """.trimIndent()
                MediaPlaybackService.ACTION_CONTROL_SEEK -> """
                    (function() {
                      var nodes = Array.from(document.querySelectorAll('audio,video'));
                      var media = nodes.find(function(item) { return !item.paused && !item.ended; }) || nodes[0];
                      if (media) media.currentTime = \${position / 1000.0};
                    })();
                """.trimIndent()
                else -> return
            }
            if (::webView.isInitialized) webView.evaluateJavascript(script, null)
        }
    }

    inner class MediaBridge {
        @JavascriptInterface fun playbackChanged(playing: Boolean) {
            val intent = Intent(this@MainActivity, MediaPlaybackService::class.java)
                .setAction(MediaPlaybackService.ACTION_UPDATE_STATE)
                .putExtra(MediaPlaybackService.EXTRA_IS_PLAYING, playing)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
        }

        @JavascriptInterface fun playbackProgress(positionSeconds: Double, durationSeconds: Double, playing: Boolean) {
            val intent = Intent(this@MainActivity, MediaPlaybackService::class.java)
                .setAction(MediaPlaybackService.ACTION_UPDATE_STATE)
                .putExtra(MediaPlaybackService.EXTRA_IS_PLAYING, playing)
                .putExtra(MediaPlaybackService.EXTRA_POSITION, (positionSeconds * 1000.0).toLong().coerceAtLeast(0L))
                .putExtra(MediaPlaybackService.EXTRA_DURATION, (durationSeconds * 1000.0).toLong().coerceAtLeast(0L))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
        }

        @JavascriptInterface fun savePosition(url: String, scrollX: Int, scrollY: Int) {
            getSharedPreferences(POSITION_PREFS, MODE_PRIVATE).edit()
                .putString(KEY_LAST_URL, url)
                .putInt(KEY_SCROLL_X, scrollX)
                .putInt(KEY_SCROLL_Y, scrollY)
                .apply()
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
                    if (restorePositionOnLoad) {
                        val prefs = getSharedPreferences(POSITION_PREFS, MODE_PRIVATE)
                        val y = prefs.getInt(KEY_SCROLL_Y, 0)
                        val x = prefs.getInt(KEY_SCROLL_X, 0)
                        webView.evaluateJavascript("window.scrollTo($x, $y);", null)
                        restorePositionOnLoad = false
                    }
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
                    // Mishkat does not request or grant camera/microphone access.
                    request?.deny()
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
        restorePositionOnLoad = intent?.getBooleanExtra(EXTRA_RESTORE_POSITION, false) == true
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(mediaControlReceiver, IntentFilter(MediaPlaybackService.ACTION_MEDIA_CONTROL), Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(mediaControlReceiver, IntentFilter(MediaPlaybackService.ACTION_MEDIA_CONTROL))
        }
        if (savedInstanceState == null) {
            val prefs = getSharedPreferences(POSITION_PREFS, MODE_PRIVATE)
            val lastUrl = if (restorePositionOnLoad) prefs.getString(KEY_LAST_URL, null) else null
            val safeUrl = lastUrl?.takeIf { it.startsWith("https://mishkaat.framer.website/") }
            webView.loadUrl(safeUrl ?: START_URL)
        } else {
            webView.restoreState(savedInstanceState)
        }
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
              var lastProgressAt = 0;
              var saveQueued = false;

              function sync() {
                syncQueued = false;
                var nodes = document.querySelectorAll('audio,video');
                var active = false;
                var current = null;
                for (var i = 0; i < nodes.length; i++) {
                  var media = nodes[i];
                  if (!media.paused && !media.ended) {
                    active = true;
                    current = media;
                    break;
                  }
                  if (!current) current = media;
                }
                if (lastPlaying !== active) {
                  lastPlaying = active;
                  try {
                    if (window.MishkatNative) window.MishkatNative.playbackChanged(active);
                  } catch (e) {}
                }
                var now = Date.now();
                if (current && now - lastProgressAt > 900) {
                  lastProgressAt = now;
                  try {
                    if (window.MishkatNative) window.MishkatNative.playbackProgress(
                      isFinite(current.currentTime) ? current.currentTime : 0,
                      isFinite(current.duration) ? current.duration : 0,
                      active
                    );
                  } catch (e) {}
                }
              }

              function savePosition() {
                saveQueued = false;
                try {
                  if (window.MishkatNative) window.MishkatNative.savePosition(
                    window.location.href, window.scrollX || 0, window.scrollY || 0
                  );
                } catch (e) {}
              }

              window.addEventListener('scroll', function() {
                if (saveQueued) return;
                saveQueued = true;
                window.setTimeout(savePosition, 350);
              }, {passive:true});
              window.addEventListener('pagehide', savePosition);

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
              ['play', 'playing', 'pause', 'ended', 'emptied', 'abort', 'timeupdate', 'durationchange', 'seeked'].forEach(function(eventName) {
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
        try { unregisterReceiver(mediaControlReceiver) } catch (_: Exception) { }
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    companion object {
        const val EXTRA_RESTORE_POSITION = "restore_last_web_position"
        private const val START_URL = "https://mishkaat.framer.website/"
        private const val POSITION_PREFS = "mishkat_web_position"
        private const val KEY_LAST_URL = "last_url"
        private const val KEY_SCROLL_X = "scroll_x"
        private const val KEY_SCROLL_Y = "scroll_y"
    }
}
