package com.example.meetingai.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.meetingai.R
import com.example.meetingai.data.ApiException
import com.example.meetingai.data.Background
import com.example.meetingai.data.Session

/** Code commun : cycle de vie (visible dans Logcat, filtre « Cycle »), attente, erreurs. */
abstract class BaseActivity : AppCompatActivity() {
    protected lateinit var session: Session

    /** Identifie les tâches de fond de cet écran. */
    protected open val key: String get() = javaClass.simpleName

    protected abstract fun showBusy(busy: Boolean)
    protected open fun onSuccess(value: Any) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = Session(this)
        log("onCreate")
    }

    override fun onStart() {
        super.onStart()
        log("onStart")
        showBusy(Background.isRunning(key))
        Background.attach(key) { result ->
            showBusy(false)
            result.onSuccess { onSuccess(it) }.onFailure { showError(it) }
        }
    }

    override fun onResume() {
        super.onResume()
        log("onResume")
    }

    override fun onPause() {
        super.onPause()
        log("onPause")
    }

    override fun onStop() {
        super.onStop()
        log("onStop")
        Background.detach(key)
    }

    override fun onRestart() {
        super.onRestart()
        log("onRestart")
    }

    override fun onDestroy() {
        super.onDestroy()
        log("onDestroy")
    }

    private fun log(method: String) {
        Log.d("Cycle", "${javaClass.simpleName} : $method")
    }

    protected fun background(work: () -> Any) {
        showBusy(true)
        Background.run(key, work)
    }

    /** Évite que l'écran passe sous les barres système ou le clavier. */
    protected fun show(root: View) {
        setContentView(root)
        val left = root.paddingLeft
        val top = root.paddingTop
        val right = root.paddingRight
        val bottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
            insets
        }
    }

    protected fun toast(resource: Int) {
        Toast.makeText(this, resource, Toast.LENGTH_LONG).show()
    }

    protected fun showError(error: Throwable) {
        if (error is ApiException) {
            if (error.code == -1) return toast(R.string.error_connection)
            if (error.code == 401 && session.token != null) goToLogin()
            Toast.makeText(this, error.message, Toast.LENGTH_LONG).show()
        } else {
            toast(R.string.error_generic)
        }
    }

    protected fun goToLogin() {
        session.token = null
        Background.reset()
        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
    }

    /** Lance un Intent implicite en gérant l'absence d'application. */
    protected fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.no_app)
        }
    }
}
