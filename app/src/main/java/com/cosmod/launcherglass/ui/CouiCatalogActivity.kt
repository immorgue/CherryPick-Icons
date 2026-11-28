package com.cosmod.launcherglass.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import com.cosmod.launcherglass.R
import com.google.android.material.color.MaterialColors
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt
import com.google.android.material.R as M

/** Offline copy of the COUI reference and its original component demos. */
class CouiCatalogActivity : AppCompatActivity() {
    private data class Component(val slug: String, val title: String, val demo: String, val aliases: String, val html: String)
    private val components by lazy {
        val json = assets.open("coui/catalog.json").bufferedReader(Charsets.UTF_8).use {
            JSONObject(it.readText())
        }.getJSONArray("entries")
        List(json.length()) { index ->
            val item = json.getJSONObject(index)
            Component(item.getString("slug"), item.getString("title"), item.getString("demo"),
                item.getString("aliases"), item.getString("html"))
        }.associateBy { it.slug }
    }
    private val pages = mutableListOf(INDEX)
    private val current get() = pages.last()
    private lateinit var root: LinearLayout
    private lateinit var title: TextView
    private lateinit var content: FrameLayout
    private var browser: WebView? = null
    private var list: ListView? = null
    private var listPosition = 0
    private var listOffset = 0
    private var query = ""
    private val articleScroll = mutableMapOf<String, Int>()

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun color(attr: Int) = MaterialColors.getColor(this, attr, 0)
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(UiLanguage.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_LauncherGlass_Coui)
        super.onCreate(savedInstanceState)
        savedInstanceState?.getStringArrayList("pages")?.takeIf { it.isNotEmpty() }?.let {
            pages.clear()
            pages.addAll(it)
        }
        query = savedInstanceState?.getString("query").orEmpty()
        listPosition = savedInstanceState?.getInt("listPosition") ?: 0
        listOffset = savedInstanceState?.getInt("listOffset") ?: 0

        WindowCompat.setDecorFitsSystemWindows(window, false)
        root = column().apply { setBackgroundColor(color(M.attr.colorSurface)); isFocusableInTouchMode = true }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(12), dp(4), dp(16), dp(8))
        }
        val ink = color(M.attr.colorOnSurface)
        header.addView(CouiIconButton(this, ink, color(M.attr.colorSurfaceContainer)).apply {
            setImageResource(R.drawable.ic_arrow_back)
            contentDescription = getString(R.string.ui_back)
            setOnClickListener { back() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        title = TextView(this).apply {
            textSize = 20f
            setTextColor(ink)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            isAccessibilityHeading = true
        }
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
        root.addView(header, LinearLayout.LayoutParams(-1, -2))
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.ime())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = back()
        })
        render()
    }

    private fun capsule(fill: Int) = GradientDrawable().apply {
        cornerRadius = dp(24).toFloat()
        setColor(fill)
    }

    private fun rememberPosition() {
        list?.let {
            listPosition = it.firstVisiblePosition
            listOffset = it.getChildAt(0)?.top ?: 0
        }
        browser?.takeIf { current in components }?.let { articleScroll[current] = it.scrollY }
    }

    private fun open(page: String) {
        if (current == page) return
        rememberPosition()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(content.windowToken, 0)
        pages.add(page)
        render()
    }

    private fun back() {
        if (pages.size == 1) {
            finish()
            return
        }
        rememberPosition()
        pages.removeAt(pages.lastIndex)
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        rememberPosition()
        outState.putStringArrayList("pages", ArrayList(pages))
        outState.putString("query", query)
        outState.putInt("listPosition", listPosition)
        outState.putInt("listOffset", listOffset)
        super.onSaveInstanceState(outState)
    }

    private fun render() {
        releaseBrowser()
        list = null
        content.removeAllViews()
        try {
            renderPage()
        } catch (error: IOException) {
            showCatalogFailure(error)
        } catch (error: JSONException) {
            showCatalogFailure(error)
        }
    }

    private fun renderPage() {
        when {
            current == INDEX -> showIndex()
            current == LICENSE -> showWeb(getString(R.string.ui_coui_catalog_license), "$ORIGIN/license")
            current.startsWith(DEMO) -> {
                val entry = components[current.removePrefix(DEMO)]
                val address = Uri.parse("$ORIGIN/demo/index.html").buildUpon()
                entry?.let { address.appendQueryParameter("id", it.demo) }
                showWeb(entry?.title ?: getString(R.string.ui_coui_catalog_examples), address.build().toString(), demo = true)
            }
            else -> {
                val entry = components.getValue(current)
                showWeb(entry.title, "$ORIGIN/reference/${entry.slug}", entry)
            }
        }
    }

    private fun showIndex() {
        title.setText(R.string.ui_coui_catalog_title)
        val body = column().apply { setPaddingRelative(dp(16), 0, dp(16), 0) }
        content.addView(body, FrameLayout.LayoutParams(-1, -1))
        val search = AppCompatEditText(this).apply {
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setHint(R.string.ui_coui_catalog_search)
            setText(query)
            setTextColor(color(M.attr.colorOnSurface))
            setHintTextColor(color(M.attr.colorOnSurfaceVariant))
            background = capsule(color(M.attr.colorSurfaceContainer))
            setPaddingRelative(dp(16), 0, dp(16), 0)
        }
        body.addView(search, LinearLayout.LayoutParams(-1, dp(48)))
        body.addView(CouiActionButton(this).apply {
            setText(R.string.ui_coui_catalog_examples)
            setOnClickListener { open(DEMO) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val count = TextView(this).apply {
            textSize = 13f
            setTextColor(color(M.attr.colorOnSurfaceVariant))
            setPaddingRelative(dp(8), dp(12), dp(8), dp(8))
        }
        body.addView(count, LinearLayout.LayoutParams(-1, -2))
        val adapter = ComponentAdapter()
        val listView = ListView(this).apply {
            this.adapter = adapter
            divider = android.graphics.drawable.ColorDrawable(color(M.attr.colorOutlineVariant))
            dividerHeight = 1
            setBackgroundColor(color(M.attr.colorSurfaceContainer))
            ContinuousOutline.apply(this) { dp(22).toFloat() }
            setOnItemClickListener { _, _, position, _ -> open(adapter.getItem(position).slug) }
        }
        list = listView
        body.addView(listView, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(8) })
        fun filter() {
            adapter.filter(query)
            val size = adapter.count
            count.text = if (size == 0) getString(R.string.ui_coui_catalog_empty)
                else resources.getQuantityString(R.plurals.ui_coui_catalog_count, size, size)
        }
        filter()
        listView.setSelectionFromTop(listPosition, listOffset)
        search.doAfterTextChanged {
            query = it.toString()
            filter()
            listView.setSelection(0)
        }
        root.requestFocus()
    }

    private inner class ComponentAdapter : BaseAdapter() {
        private var rows: List<Component> = emptyList()
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()

        fun filter(query: String) {
            val normalized = normalize(query)
            rows = components.values.filter { component ->
                normalized.isEmpty() || (sequenceOf(component.title, component.slug, component.demo) +
                    component.aliases.splitToSequence(' ')).any { normalize(it).contains(normalized) }
            }
            notifyDataSetChanged()
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView as? TextView ?: TextView(this@CouiCatalogActivity).apply {
                textSize = 16f
                setTextColor(color(M.attr.colorOnSurface))
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(52)
                setPaddingRelative(dp(16), dp(8), dp(16), dp(8))
            }
            view.text = getItem(position).title
            return view
        }
    }

    private fun normalize(text: String) = text.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    @Suppress("SetJavaScriptEnabled")
    private fun showWeb(heading: String, address: String, entry: Component? = null, demo: Boolean = false) {
        title.text = heading
        val body = column()
        content.addView(body, FrameLayout.LayoutParams(-1, -1))
        if (entry != null) {
            body.addView(CouiActionButton(this, CouiActionButton.Emphasis.PRIMARY).apply {
                setText(R.string.ui_coui_catalog_open_example)
                setOnClickListener { open(DEMO + entry.slug) }
            }, LinearLayout.LayoutParams(-1, -2).apply {
                marginStart = dp(16)
                marginEnd = dp(16)
                bottomMargin = dp(8)
            })
        }
        val frame = FrameLayout(this)
        body.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        val web = WebView(this)
        browser = web
        web.setBackgroundColor(color(M.attr.colorSurface))
        frame.addView(web, FrameLayout.LayoutParams(-1, -1))
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        frame.addView(progress, FrameLayout.LayoutParams(-1, dp(3), Gravity.TOP))
        web.settings.apply {
            javaScriptEnabled = demo
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                assetFor(request.url, demo)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                if (demo) return !isCatalogUri(uri) || uri.path != "/demo/index.html"
                if (!request.isForMainFrame) return true
                if (isCatalogUri(uri)) {
                    val slug = uri.path.orEmpty().removePrefix("/reference/")
                    when {
                        uri.path == "/license" -> open(LICENSE)
                        slug == current -> return false
                        slug in components -> open(slug)
                    }
                } else if (uri.scheme == "https" && request.hasGesture()) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: ActivityNotFoundException) {
                        android.widget.Toast.makeText(this@CouiCatalogActivity, R.string.ui_link_error,
                            android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                entry?.let { articleScroll[it.slug] }?.let { y -> view.post { view.scrollTo(0, y) } }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showFailure(view, frame)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                showFailure(view, frame)
                return true
            }
        }
        web.loadUrl(address)
    }

    private fun showFailure(web: WebView, frame: FrameLayout) {
        if (browser !== web) return
        releaseBrowser()
        frame.removeAllViews()
        addFailureMessage(frame)
    }

    private fun showCatalogFailure(error: Exception) {
        android.util.Log.e("CouiCatalog", "Could not read the bundled catalog", error)
        title.setText(R.string.ui_coui_catalog_title)
        list = null
        content.removeAllViews()
        addFailureMessage(content)
    }

    private fun addFailureMessage(frame: FrameLayout) {
        val message = column().apply {
            gravity = Gravity.CENTER
            setPaddingRelative(dp(16), 0, dp(16), 0)
            addView(TextView(context).apply {
                gravity = Gravity.CENTER
                setTextColor(color(M.attr.colorOnSurface))
                setText(R.string.ui_coui_catalog_load_error)
            })
            addView(CouiActionButton(context).apply {
                setText(R.string.ui_coui_catalog_retry)
                setOnClickListener { render() }
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
        }
        frame.addView(message, FrameLayout.LayoutParams(-1, -1))
    }

    private fun assetFor(uri: Uri, demo: Boolean): WebResourceResponse {
        if (isCatalogUri(uri)) when (val path = uri.path.orEmpty()) {
            "/demo/index.html" -> if (demo) return asset("demo/index.html", "text/html")
            "/demo/demo.js" -> if (demo) return asset("demo/demo.js", "application/javascript")
            "/demo/6e23e5428398b92da386.wasm" -> if (demo) return asset("demo/6e23e5428398b92da386.wasm", "application/wasm")
            "/reference.css" -> if (!demo) return asset("reference.css", "text/css")
            "/license" -> if (!demo) return asset("LICENSE", "text/plain")
            else -> if (!demo && path.startsWith("/reference/")) {
                components[path.removePrefix("/reference/")]?.let {
                    val html = """<!doctype html><html lang="en"><meta charset="utf-8">
                        <meta name="viewport" content="width=device-width, initial-scale=1">
                        <link rel="stylesheet" href="/reference.css">
                        <main>${it.html}</main><footer>COUI contributors · <a href="/license">Apache 2.0</a></footer></html>"""
                    return WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(html.toByteArray(Charsets.UTF_8)))
                }
            }
        }
        return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(),
            ByteArrayInputStream(ByteArray(0)))
    }

    private fun asset(path: String, mime: String) =
        WebResourceResponse(mime, if (mime == "application/wasm") null else "UTF-8", assets.open("coui/$path"))

    private fun isCatalogUri(uri: Uri) = uri.scheme == "https" && uri.host == "coui.cherrypick.invalid" &&
        uri.port == -1 && uri.userInfo == null

    private fun releaseBrowser() {
        browser?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
        browser = null
    }

    override fun onDestroy() {
        releaseBrowser()
        super.onDestroy()
    }

    private companion object {
        const val ORIGIN = "https://coui.cherrypick.invalid"
        const val INDEX = ""
        const val DEMO = "demo/"
        const val LICENSE = "license"
    }
}
