package com.example.meetingai.ui

import android.os.Bundle
import android.util.Patterns
import android.view.View
import com.example.meetingai.R
import com.example.meetingai.databinding.ActivityRegisterBinding

/** Écran de création de compte, lancé par LoginActivity (activité fille). */
class RegisterActivity : BaseActivity() {
    private lateinit var binding: ActivityRegisterBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        show(binding.root)
        if (savedInstanceState == null) {
            binding.email.setText(intent.getStringExtra(EXTRA_EMAIL)) // reçu de la mère
        }
        binding.createButton.setOnClickListener { createAccount() }
        binding.loginLink.setOnClickListener {
            setResult(RESULT_CANCELED)
            finish() // retour à l'écran de connexion
        }
    }

    private fun createAccount() {
        val email = binding.email.text.toString().trim()
        val password = binding.password.text.toString()
        val confirm = binding.confirm.text.toString()
        binding.email.error = null
        binding.password.error = null
        binding.confirm.error = null
        when {
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() ->
                binding.email.error = getString(R.string.error_email)
            password.length < 8 ->
                binding.password.error = getString(R.string.error_password)
            password != confirm ->
                binding.confirm.error = getString(R.string.error_mismatch)
            else -> {
                val api = session.api()
                background { api.authenticate(true, email, password) }
            }
        }
    }

    override fun onSuccess(value: Any) {
        session.token = value as String
        setResult(RESULT_OK) // LoginActivity ouvre alors l'écran principal
        finish()
    }

    override fun showBusy(busy: Boolean) {
        binding.progress.visibility = if (busy) View.VISIBLE else View.GONE
        binding.createButton.isEnabled = !busy
        binding.loginLink.isEnabled = !busy
    }

    companion object {
        const val EXTRA_EMAIL = "email"
    }
}
