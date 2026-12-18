package com.example.meetingai.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import com.example.meetingai.databinding.ActivitySettingsBinding

class SettingsActivity : BaseActivity() {
    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        show(binding.root)
        if (savedInstanceState == null) {
            binding.address.setText(intent.getStringExtra(EXTRA_ADDRESS))
        }

        // Écouteur anonyme
        binding.okButton.setOnClickListener(object : View.OnClickListener {
            override fun onClick(v: View) {
                val data = Intent()
                data.putExtra(EXTRA_ADDRESS, binding.address.text.toString())
                setResult(RESULT_OK, data)
                finish()
            }
        })
        binding.cancelButton.setOnClickListener {
            setResult(RESULT_CANCELED)
            finish()
        }
        binding.docsButton.setOnClickListener {
            val url = binding.address.text.toString().trim().trimEnd('/') + "/docs"
            open(Intent(Intent.ACTION_VIEW, Uri.parse(url))) // Intent implicite
        }
    }

    override fun showBusy(busy: Boolean) {}

    companion object {
        const val EXTRA_ADDRESS = "address"
    }
}
