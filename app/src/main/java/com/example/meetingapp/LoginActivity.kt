package com.example.meetingai.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Patterns
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import com.example.meetingai.R
import com.example.meetingai.databinding.ActivityLoginBinding

class LoginActivity : BaseActivity() {
    private lateinit var binding: ActivityLoginBinding

    // Retour de SettingsActivity (activité fille)
    private val settingsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val address = result.data?.getStringExtra(SettingsActivity.EXTRA_ADDRESS)
            if (result.resultCode == RESULT_OK && address != null) {
                session.server = address
                toast(R.string.saved)
            } else {
                toast(R.string.unchanged)
            }
        }

    // Écouteur sous forme de classe privée
    private inner class RegisterListener : View.OnClickListener {
        override fun onClick(v: View) = authenticate(register = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (session.token != null) {
            openMain()
            return
        }
        binding = ActivityLoginBinding.inflate(layoutInflater)
        show(binding.root)
        binding.loginButton.setOnClickListener(this::onLoginClicked) // référence de méthode
        binding.registerButton.setOnClickListener(RegisterListener())
        // Android 17 : accès au serveur sur le réseau local
        if (Build.VERSION.SDK_INT >= 37) {
            requestPermissions(arrayOf("android.permission.ACCESS_LOCAL_NETWORK"), 1)
        }
    }

    private fun onLoginClicked(view: View) = authenticate(register = false)

    /** Déclaré dans le XML avec android:onClick. */
    fun onOpenSettings(view: View) {
        val intent = Intent(this, SettingsActivity::class.java) // Intent explicite
        intent.putExtra(SettingsActivity.EXTRA_ADDRESS, session.server)
        settingsLauncher.launch(intent)
    }

    private fun authenticate(register: Boolean) {
        val email = binding.email.text.toString().trim()
        val password = binding.password.text.toString()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches() || password.length < 8) {
            toast(R.string.error_fields)
            return
        }
        val api = session.api()
        background { api.authenticate(register, email, password) }
    }

    override fun onSuccess(value: Any) {
        session.token = value as String
        openMain()
    }

    private fun openMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish() // on ne revient pas à l'écran de connexion
    }

    override fun showBusy(busy: Boolean) {
        if (!::binding.isInitialized) return
        binding.progress.visibility = if (busy) View.VISIBLE else View.GONE
        binding.loginButton.isEnabled = !busy
        binding.registerButton.isEnabled = !busy
    }
}
