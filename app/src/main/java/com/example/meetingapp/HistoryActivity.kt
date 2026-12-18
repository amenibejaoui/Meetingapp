package com.example.meetingai.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import com.example.meetingai.R
import com.example.meetingai.data.Summary
import com.example.meetingai.databinding.ActivityHistoryBinding

class HistoryActivity : BaseActivity() {
    private lateinit var binding: ActivityHistoryBinding
    private val adapter = MeetingAdapter()

    private val resultLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) toast(R.string.deleted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        show(binding.root)
        binding.list.adapter = adapter
        binding.searchButton.setOnClickListener { load() }
        binding.list.setOnItemClickListener { _, _, position, _ ->
            val intent = Intent(this, ResultActivity::class.java)
            intent.putExtra(ResultActivity.EXTRA_ID, adapter.getItem(position).id)
            resultLauncher.launch(intent)
        }
    }

    override fun onStart() {
        super.onStart()
        load() // la liste est à jour à chaque retour sur l'écran
    }

    private fun load() {
        val api = session.api()
        val query = binding.query.text.toString()
        background { api.meetings(query) }
    }

    override fun onSuccess(value: Any) {
        val meetings = (value as List<*>).filterIsInstance<Summary>()
        adapter.update(meetings)
        binding.emptyLabel.visibility = if (meetings.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun showBusy(busy: Boolean) {
        binding.progress.visibility = if (busy) View.VISIBLE else View.GONE
    }
}
