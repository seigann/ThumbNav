package dev.thumbnav.app.search

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import dev.thumbnav.app.R
import dev.thumbnav.app.platform.message
import dev.thumbnav.app.platform.startSafely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Main-thread session shared by the ball host and its private search activity. */
internal object SearchPanelSession {
    private val current = MutableStateFlow<Long?>(null)
    val state = current.asStateFlow()
    private var next = 0L
    private var attached: Long? = null
    private val handler = Handler(Looper.getMainLooper())

    fun open(context: Context): Boolean {
        if (current.value != null) return true
        val token = ++next
        current.value = token
        val launch = Intent(context, AppSearchActivity::class.java)
            .putExtra(Token, token)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (context.startSafely(launch)) {
            val app = context.applicationContext
            handler.postDelayed({
                if (current.value == token && attached != token) {
                    close(token)
                    app.message(R.string.local_search_unavailable)
                }
            }, 1800)
            return true
        }
        close(token)
        return false
    }

    fun attach(token: Long) {
        if (token == current.value) attached = token
    }

    fun close(token: Long? = current.value) {
        if (token != current.value) return
        current.value = null
        attached = null
    }

    const val Token = "thumbnav.search.token"
}
