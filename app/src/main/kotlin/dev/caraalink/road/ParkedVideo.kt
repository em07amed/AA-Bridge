package dev.caraalink.road

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * YouTube on the car screen, over Android Auto, only while parked: the
 * overlay opens it from a chip when the car has stood still. When the car
 * moves the picture goes away and only the sound carries on ([hidden]). It is a plain mobile-site WebView in the view tree that
 * is encoded to the car, so the car's touches reach it like any other view.
 * Sound plays from the phone, the same way as Android Auto's.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class ParkedVideo(context: Context, unit: Float, private val onClose: () -> Unit) : FrameLayout(context) {

    private val web = WebView(context)
    private val buttons = LinearLayout(context)

    /** Sound only, picture gone (driving): Android Auto is back on the screen. */
    var hidden = false
        private set
    private var fullscreen: View? = null
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null

    init {
        setBackgroundColor(Color.BLACK)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.webViewClient = object : WebViewClient() {
            // Stay on YouTube inside the car screen; nothing opens on the phone.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val host = request.url.host ?: return true
                return !(host.endsWith("youtube.com") || host.endsWith("google.com") || host.endsWith("youtu.be") ||
                    host.endsWith("gstatic.com") || host.endsWith("ggpht.com") || host.endsWith("googlevideo.com"))
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            // The video's own fullscreen button.
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                fullscreen?.let { removeView(it) }
                fullscreen = view
                fullscreenDone = callback
                addView(view, 1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            }

            override fun onHideCustomView() = leaveFullscreen()
        }
        addView(web, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val gap = (unit * 1.5f).toInt()
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.addView(button("✕", unit, gap) { onClose() })
        buttons.addView(button("‹", unit, gap) { back() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { leftMargin = gap })
        addView(buttons, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.LEFT)
            .apply { setMargins(gap, gap, gap, gap) })

        web.loadUrl("https://m.youtube.com")
    }

    /**
     * The car moved: no picture. The page stays "visible" to itself (a 1-pixel,
     * transparent view) so YouTube doesn't pause, and takes no touches.
     */
    fun hide() {
        if (hidden) return
        hidden = true
        leaveFullscreen()
        buttons.visibility = View.GONE
        alpha = 0f
        layoutParams = (layoutParams as LayoutParams).apply { width = 1; height = 1 }
        setBackgroundColor(Color.TRANSPARENT)
    }

    /** Parked again: the picture comes back where it was. */
    fun show() {
        if (!hidden) return
        hidden = false
        buttons.visibility = View.VISIBLE
        alpha = 1f
        layoutParams = (layoutParams as LayoutParams).apply { width = LayoutParams.MATCH_PARENT; height = LayoutParams.MATCH_PARENT }
        setBackgroundColor(Color.BLACK)
    }

    private fun back() {
        when {
            fullscreen != null -> leaveFullscreen()
            web.canGoBack() -> web.goBack()
            else -> onClose()
        }
    }

    private fun leaveFullscreen() {
        fullscreen?.let { removeView(it) }
        fullscreen = null
        fullscreenDone?.onCustomViewHidden()
        fullscreenDone = null
    }

    private fun button(text: String, u: Float, gap: Int, onTap: () -> Unit) = TextView(context).apply {
        this.text = text
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, u * 6f)
        gravity = Gravity.CENTER
        minWidth = (u * 11).toInt()
        minHeight = (u * 11).toInt()
        setPadding(gap, 0, gap, 0)
        background = GradientDrawable().apply { cornerRadius = u * 3; setColor(0xCC111111.toInt()) }
        setOnClickListener { onTap() }
    }

    /** Stops the sound and frees the page. */
    fun destroy() {
        leaveFullscreen()
        web.loadUrl("about:blank")
        web.stopLoading()
        web.destroy()
    }
}
