package com.example.meetingai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import androidx.appcompat.app.AlertDialog
import com.example.meetingai.R
import com.example.meetingai.data.Item
import com.example.meetingai.data.Meeting
import com.example.meetingai.databinding.ActivityResultBinding
import com.example.meetingai.databinding.ItemTaskBinding

class ResultActivity : BaseActivity(), AdapterView.OnItemSelectedListener {
    private lateinit var binding: ActivityResultBinding
    private var meeting: Meeting? = null
    private var meetingId = 0
    private var section = 0

    override val key get() = "result-$meetingId"

    override fun onCreate(savedInstanceState: Bundle?) {
        meetingId = intent.getIntExtra(EXTRA_ID, 0)
        super.onCreate(savedInstanceState)
        binding = ActivityResultBinding.inflate(layoutInflater)
        show(binding.root)
        section = savedInstanceState?.getInt(STATE_SECTION) ?: 0
        binding.sections.adapter = android.widget.ArrayAdapter.createFromResource(
            this, R.array.sections, android.R.layout.simple_spinner_dropdown_item)
        binding.sections.setSelection(section)
        binding.sections.onItemSelectedListener = this

        binding.rating.rating = session.rating(meetingId)
        binding.rating.setOnRatingBarChangeListener { _, value, fromUser ->
            if (fromUser) session.saveRating(meetingId, value)
        }
        binding.copyButton.setOnClickListener { copy() }
        binding.shareButton.setOnClickListener { share() }
        binding.mailButton.setOnClickListener { mail() }
        binding.deleteButton.setOnClickListener { confirmDelete() }
        enableActions(false)
    }

    override fun onStart() {
        super.onStart()
        if (meeting == null) load()
    }

    private fun load() {
        val api = session.api()
        val id = meetingId
        background { api.meeting(id) }
    }

    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
        section = position
        render()
    }

    override fun onNothingSelected(parent: AdapterView<*>?) {}

    override fun onSuccess(value: Any) {
        when (value) {
            is Meeting -> {
                meeting = value
                enableActions(true)
                render()
            }
            DELETED -> {
                setResult(RESULT_OK)
                finish()
            }
            else -> load() // tâche modifiée : recharger
        }
    }

    private fun render() {
        val m = meeting ?: return
        binding.title.text = m.title
        binding.decisionCount.text = m.decisions.size.toString()
        binding.taskCount.text = m.tasks.size.toString()
        binding.checkCount.text = (m.decisions + m.tasks).count { !it.verified }.toString()
        binding.taskList.removeAllViews()
        binding.content.text = when (section) {
            0 -> m.summary
            1 -> decisions(m.decisions)
            2 -> if (m.tasks.isEmpty()) getString(R.string.nothing) else ""
            else -> m.transcript
        }
        if (section == 2) m.tasks.forEach { addTask(it) }
    }

    private fun quote(item: Item): String {
        val status = getString(if (item.verified) R.string.quote_found else R.string.quote_missing)
        return "$status\n« ${item.quote} »"
    }

    private fun decisions(items: List<Item>): String =
        if (items.isEmpty()) getString(R.string.nothing)
        else items.joinToString("\n\n") { "• ${it.text}\n${quote(it)}" }

    private fun addTask(task: Item) {
        val row = ItemTaskBinding.inflate(layoutInflater, binding.taskList, true)
        val unknown = getString(R.string.unknown)
        row.taskCheck.text = task.text
        row.taskCheck.isSaveEnabled = false
        row.taskCheck.isChecked = task.done
        row.taskInfo.text = getString(R.string.owner_due, task.owner ?: unknown, task.due ?: unknown) +
            "\n" + quote(task)
        row.taskCheck.setOnCheckedChangeListener { _, checked ->
            val api = session.api()
            background { api.setTask(task.id, checked) }
        }
    }

    private fun copy() {
        val m = meeting ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(m.title, m.report))
        toast(R.string.copied)
    }

    private fun share() {
        val m = meeting ?: return
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = "text/plain"
        intent.putExtra(Intent.EXTRA_TEXT, m.report)
        open(Intent.createChooser(intent, getString(R.string.share)))
    }

    private fun mail() {
        val m = meeting ?: return
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        intent.putExtra(Intent.EXTRA_SUBJECT, m.title)
        intent.putExtra(Intent.EXTRA_TEXT, m.report)
        open(intent)
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setMessage(R.string.delete_question)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                val api = session.api()
                val id = meetingId
                background {
                    api.delete(id)
                    DELETED
                }
            }
            .show()
    }

    private fun enableActions(enabled: Boolean) {
        listOf(binding.copyButton, binding.shareButton, binding.mailButton, binding.deleteButton)
            .forEach { it.isEnabled = enabled }
    }

    override fun showBusy(busy: Boolean) {
        binding.progress.visibility = if (busy) View.VISIBLE else View.GONE
        enableActions(!busy && meeting != null)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_SECTION, section)
        super.onSaveInstanceState(outState)
    }

    companion object {
        const val EXTRA_ID = "meeting_id"
        private const val STATE_SECTION = "section"
        private const val DELETED = "deleted"
    }
}
