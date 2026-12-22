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
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.graphics.drawable.PictureDrawable
import android.view.View
import android.widget.Toast
import android.widget.FrameLayout
import android.widget.ImageView
import com.caverock.androidsvg.SVG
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
    private lateinit var rootContainer: FrameLayout
    private lateinit var splashOverlay: View
    private val mainHandler = Handler(Looper.getMainLooper())
    private val splashStartedAt = SystemClock.elapsedRealtime()
    private var splashDismissed = false
    private var pageLoadFinished = false
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var restorePositionOnLoad = false

    inner class MediaBridge {
        @JavascriptInterface fun playbackChanged(playing: Boolean) {
            val intent = Intent(this@MainActivity, MediaPlaybackService::class.java)
                .setAction(MediaPlaybackService.ACTION_UPDATE_STATE)
                .putExtra(MediaPlaybackService.EXTRA_IS_PLAYING, playing)
            if (playing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
        }

        @JavascriptInterface fun updatePlaybackMetadata(title: String, reader: String, imageUrl: String) {
            val intent = Intent(this@MainActivity, MediaPlaybackService::class.java)
                .setAction(MediaPlaybackService.ACTION_UPDATE_METADATA)
                .putExtra(MediaPlaybackService.EXTRA_TRACK_TITLE, title)
                .putExtra(MediaPlaybackService.EXTRA_READER_NAME, reader)
                .putExtra(MediaPlaybackService.EXTRA_READER_IMAGE, imageUrl)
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
                    pageLoadFinished = true
                    mainHandler.removeCallbacks(splashReadinessPoll)
                    mainHandler.post(splashReadinessPoll)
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
        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.WHITE)
            addView(webView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
        splashOverlay = createSplashOverlay()
        rootContainer.addView(splashOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setContentView(rootContainer)
        restorePositionOnLoad = intent?.getBooleanExtra(EXTRA_RESTORE_POSITION, false) == true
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

    private fun createSplashOverlay(): View {
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.WHITE)
            elevation = 1000f
        }
        val logo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            try {
                val svg = SVG.getFromAsset(assets, "splash_logo.svg")
                setImageDrawable(PictureDrawable(svg.renderToPicture()))
            } catch (_: Exception) {
                setImageDrawable(null)
            }
        }
        val size = (190 * resources.displayMetrics.density).toInt()
        overlay.addView(logo, FrameLayout.LayoutParams(size, size, android.view.Gravity.CENTER))
        return overlay
    }

    private val splashReadinessPoll = object : Runnable {
        override fun run() {
            if (splashDismissed || !pageLoadFinished || !::webView.isInitialized) return
            webView.evaluateJavascript("""
                (function() {
                  try {
                    if (document.readyState !== 'complete' || !document.body) return false;
                    if (document.fonts && document.fonts.status !== 'loaded') return false;
                    var images = Array.prototype.slice.call(document.images || []);
                    var visibleImagesReady = images.every(function(img) {
                      var r = img.getBoundingClientRect();
                      var visible = r.width > 0 && r.height > 0 &&
                        r.bottom > 0 && r.right > 0 &&
                        r.top < window.innerHeight && r.left < window.innerWidth;
                      return !visible || img.complete;
                    });
                    if (!visibleImagesReady) return false;
                    var signature = [
                      document.documentElement.scrollWidth,
                      document.documentElement.scrollHeight,
                      document.body.scrollWidth,
                      document.body.scrollHeight,
                      window.innerWidth,
                      window.innerHeight,
                      images.filter(function(img) {
                        var r = img.getBoundingClientRect();
                        return r.width > 0 && r.height > 0 &&
                          r.bottom > 0 && r.right > 0 &&
                          r.top < window.innerHeight && r.left < window.innerWidth;
                      }).length
                    ].join(':');
                    if (window.__mishkatSplashSignature === signature) {
                      window.__mishkatSplashStable = (window.__mishkatSplashStable || 0) + 1;
                    } else {
                      window.__mishkatSplashSignature = signature;
                      window.__mishkatSplashStable = 0;
                    }
                    return window.__mishkatSplashStable >= 3;
                  } catch (e) { return false; }
                })();
            """.trimIndent()) { result ->
                if (splashDismissed) return@evaluateJavascript
                val ready = result == "true"
                if (ready && SystemClock.elapsedRealtime() - splashStartedAt >= 2000L) {
                    dismissSplashOverlay()
                } else {
                    mainHandler.postDelayed(this, 250L)
                }
            }
        }
    }

    private fun dismissSplashOverlay() {
        if (splashDismissed) return
        splashDismissed = true
        splashOverlay.animate()
            .alpha(0f)
            .setDuration(180L)
            .withEndAction {
                if (::rootContainer.isInitialized && splashOverlay.parent === rootContainer) {
                    rootContainer.removeView(splashOverlay)
                }
            }
            .start()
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
              var lastMetadata = '';
              var syncQueued = false;
              var saveQueued = false;

              function cleanText(value) {
                return (value || '').replace(/\\s+/g, ' ').trim();
              }

              function firstText(root, selectors) {
                for (var i = 0; i < selectors.length; i++) {
                  var el = root && root.querySelector(selectors[i]);
                  var value = cleanText(el && (el.getAttribute('data-title') || el.getAttribute('data-reader') || el.textContent));
                  if (value) return value;
                }
                return '';
              }

              function readMetadata(media) {
                var titleSelectors = '[data-track-title], [data-title], .track-title, .audio-title, .recitation-title, [class*="track-title"], [class*="audio-title"], [class*="recitation-title"]';
                var readerSelectors = '[data-reader], [data-reciter], [data-artist], .reader-name, .reciter-name, .artist-name, [class*="reader"], [class*="reciter"], [class*="artist"]';
                var title = '';
                var reader = '';
                var image = '';
                var node = media;
                for (var depth = 0; node && depth < 6; depth++, node = node.parentElement) {
                  if (!title) title = firstText(node, titleSelectors);
                  if (!reader) reader = firstText(node, readerSelectors);
                  if (!image) {
                    var img = node.querySelector('img');
                    if (img && img.currentSrc) image = img.currentSrc;
                  }
                  if (title && reader && image) break;
                }
                if (!title) {
                  var titleNode = document.querySelector(titleSelectors);
                  title = cleanText(titleNode && (titleNode.getAttribute('data-track-title') || titleNode.getAttribute('data-title') || titleNode.textContent));
                }
                if (!reader) {
                  var readerNode = document.querySelector(readerSelectors);
                  reader = cleanText(readerNode && (readerNode.getAttribute('data-reader') || readerNode.getAttribute('data-reciter') || readerNode.getAttribute('data-artist') || readerNode.textContent));
                }
                if (!image) {
                  var cover = document.querySelector('[class*="reader"] img, [class*="reciter"] img, [class*="cover"] img, [class*="avatar"] img');
                  if (cover) image = cover.currentSrc || cover.src || '';
                }
                if (!title && media && media.currentSrc) {
                  try { title = decodeURIComponent(media.currentSrc.split('/').pop().split('?')[0]).replace(/\\.[a-z0-9]+$/i, '').replace(/[-_]/g, ' '); } catch (e) {}
                }
                return { title: title || 'تشغيل التلاوة', reader: reader || 'مشكاة', image: image };
              }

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
                if (active && current) {
                  var meta = readMetadata(current);
                  var signature = [meta.title, meta.reader, meta.image].join('|');
                  if (signature !== lastMetadata) {
                    lastMetadata = signature;
                    try {
                      if (window.MishkatNative) window.MishkatNative.updatePlaybackMetadata(meta.title, meta.reader, meta.image);
                    } catch (e) {}
                  }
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
        mainHandler.removeCallbacks(splashReadinessPoll)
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
