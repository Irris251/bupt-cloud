package cn.edu.bupt.cloud.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

class WebViewController {
    internal var webView: WebView? = null
    internal var onManualAutoLogin: (() -> Unit)? = null

    fun canGoBack(): Boolean = webView?.canGoBack() == true
    fun goBack(): Boolean {
        val wv = webView ?: return false
        if (wv.canGoBack()) {
            wv.goBack()
            return true
        }
        return false
    }

    fun reload() {
        webView?.reload()
    }

    fun loadUrl(url: String) {
        webView?.loadUrl(url)
    }

    fun currentUrl(): String = webView?.url.orEmpty()

    fun triggerCasAutoFill() {
        onManualAutoLogin?.invoke()
    }
}

@Composable
fun rememberWebViewController(): WebViewController = remember { WebViewController() }

/**
 * Reusable embedded WebView supporting:
 * - Safe BUPT CAS (`auth.bupt.edu.cn/authserver/login`) credential auto-fill & submit
 * - Pre-synced host cookies via Android CookieManager
 * - Payment & system deep-link interception (`alipays://`, `weixin://`, `upwrp://`, `intent://`)
 * - HTML file chooser (`<input type="file">`) & external downloads
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun EmbeddedAuthWebView(
    url: String,
    modifier: Modifier = Modifier,
    controller: WebViewController = rememberWebViewController(),
    casUsername: String = "",
    casPassword: String = "",
    preSyncCookies: Map<String, List<Pair<String, String>>> = emptyMap(),
    enableAutoCasLogin: Boolean = true,
    allowNestedScroll: Boolean = false,
    onTitleChanged: (String) -> Unit = {},
    onUrlChanged: (String) -> Unit = {},
    onProgressChanged: (Int) -> Unit = {},
    onCanGoBackChanged: (Boolean) -> Unit = {},
    onStatusBanner: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val latestUser by rememberUpdatedState(casUsername)
    val latestPwd by rememberUpdatedState(casPassword)
    val latestAuto by rememberUpdatedState(enableAutoCasLogin)
    val latestOnTitle by rememberUpdatedState(onTitleChanged)
    val latestOnUrl by rememberUpdatedState(onUrlChanged)
    val latestOnProgress by rememberUpdatedState(onProgressChanged)
    val latestOnCanGoBack by rememberUpdatedState(onCanGoBackChanged)
    val latestOnBanner by rememberUpdatedState(onStatusBanner)

    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(uris.toTypedArray())
        pendingFileCallback = null
    }

    val autoSubmittedFlag = remember(url) { booleanArrayOf(false) }

    fun injectCasAutoFill(view: WebView, forceSubmit: Boolean) {
        val user = latestUser.trim()
        val pwd = latestPwd
        if (user.isEmpty() || pwd.isEmpty()) return
        if (!forceSubmit && autoSubmittedFlag[0]) return

        val quotedUser = JSONObject.quote(user)
        val quotedPwd = JSONObject.quote(pwd)
        val allowSubmitJs = if (forceSubmit) "true" else "true"

        val script = """
            (function() {
              try {
                var bodyText = (document.body && document.body.innerText) || '';
                if (!${forceSubmit} && (bodyText.indexOf('用户名或密码') >= 0 || bodyText.indexOf('账号或密码') >= 0 || bodyText.indexOf('验证码错误') >= 0 || bodyText.indexOf('Invalid credentials') >= 0)) {
                  return 'error_present';
                }
                var uInput = document.querySelector('input[name="username"], #username');
                var pInput = document.querySelector('input[name="password"], #password');
                if (!uInput || !pInput) return 'no_form';

                var nativeSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                function setVal(el, val) {
                  if (nativeSetter) nativeSetter.call(el, val); else el.value = val;
                  el.dispatchEvent(new Event('input', { bubbles: true }));
                  el.dispatchEvent(new Event('change', { bubbles: true }));
                }
                setVal(uInput, $quotedUser);
                setVal(pInput, $quotedPwd);

                var cap = document.querySelector('input[name="captcha"], #captcha');
                var capVisible = false;
                if (cap) {
                  var rect = cap.getBoundingClientRect();
                  var style = window.getComputedStyle(cap);
                  capVisible = rect.width > 0 && rect.height > 0 && style.display !== 'none' && style.visibility !== 'hidden';
                }
                if (capVisible) {
                  cap.focus();
                  return 'captcha_required';
                }
                if ($allowSubmitJs) {
                  var btn = document.querySelector('button[type="submit"], input[type="submit"], #submit, .submit-btn, .login-btn');
                  if (btn) {
                    btn.click();
                    return 'submitted';
                  }
                  if (uInput.form) {
                    uInput.form.submit();
                    return 'submitted';
                  }
                }
                return 'filled';
              } catch (e) {
                return 'err:' + e;
              }
            })();
        """.trimIndent()

        view.evaluateJavascript(script) { raw ->
            val result = raw?.trim()?.trim('"').orEmpty()
            when (result) {
                "submitted" -> {
                    autoSubmittedFlag[0] = true
                    latestOnBanner("已自动使用统一认证账号登录...")
                }
                "captcha_required" -> {
                    autoSubmittedFlag[0] = true
                    latestOnBanner("已自动填入统一认证账号，请输入验证码后登录")
                }
                "error_present" -> {
                    autoSubmittedFlag[0] = true
                    latestOnBanner("统一认证提示错误，请核对账号或验证码")
                }
            }
        }
    }

    val webView = remember(context) {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        preSyncCookies.forEach { (host, pairs) ->
            pairs.forEach { (k, v) ->
                cm.setCookie("https://$host", "$k=$v; Path=/; Secure")
            }
        }
        cm.flush()

        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            cm.setAcceptThirdPartyCookies(this, true)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                allowFileAccess = false
                allowContentAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            if (allowNestedScroll) {
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    false
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val targetUri = request?.url ?: return false
                    val scheme = targetUri.scheme?.lowercase().orEmpty()
                    if (scheme in setOf("http", "https")) {
                        return false
                    }
                    return try {
                        val intent = if (scheme == "intent") {
                            Intent.parseUri(targetUri.toString(), Intent.URI_INTENT_SCHEME)
                        } else {
                            Intent(Intent.ACTION_VIEW, targetUri)
                        }
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        true
                    } catch (_: Throwable) {
                        latestOnBanner("未安装对应支付或外部应用（$scheme）")
                        true
                    }
                }

                override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                    super.onPageFinished(view, finishedUrl)
                    val cur = finishedUrl.orEmpty()
                    latestOnUrl(cur)
                    latestOnCanGoBack(view?.canGoBack() == true)
                    CookieManager.getInstance().flush()
                    if (cur.contains("auth.bupt.edu.cn/authserver/login", ignoreCase = true)) {
                        if (latestAuto && view != null) {
                            view.postDelayed({ injectCasAutoFill(view, forceSubmit = false) }, 220L)
                        }
                    } else if (cur.contains("ucloud.bupt.edu.cn", ignoreCase = true) ||
                        cur.contains("app.bupt.edu.cn", ignoreCase = true)
                    ) {
                        latestOnBanner(null)
                    }
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    latestOnProgress(newProgress)
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) latestOnTitle(title)
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    pendingFileCallback?.onReceiveValue(null)
                    pendingFileCallback = filePathCallback
                    val accepts = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }?.toTypedArray()
                    fileChooserLauncher.launch(if (accepts.isNullOrEmpty()) arrayOf("*/*") else accepts)
                    return true
                }
            }
            setDownloadListener { downloadUrl, _, _, _, _ ->
                if (URLUtil.isNetworkUrl(downloadUrl)) {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    DisposableEffect(webView, url) {
        controller.webView = webView
        controller.onManualAutoLogin = {
            autoSubmittedFlag[0] = false
            injectCasAutoFill(webView, forceSubmit = true)
        }
        if (webView.url != url && url.isNotBlank()) {
            webView.loadUrl(url)
        }
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            controller.webView = null
            controller.onManualAutoLogin = null
            webView.stopLoading()
            webView.destroy()
        }
    }

    AndroidView(
        factory = { webView },
        modifier = modifier
    )
}
