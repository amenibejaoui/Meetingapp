package com.example.meetingai.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import com.example.meetingai.R
import com.example.meetingai.data.ApiException
import com.example.meetingai.data.Meeting
import com.example.meetingai.data.Recorder
import com.example.meetingai.databinding.ActivityMainBinding

private val AUDIO = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "mp4")
private const val MAX_CHARS = 30_000

/** L'activité est elle-même l'écouteur des boutons. */
class MainActivity : BaseActivity(), View.OnClickListener {
    private lateinit var binding: ActivityMainBinding
    private var sendingRecording = false

    private val audioPicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri = result.data?.data
            if (result.resultCode == RESULT_OK && uri != null) sendAudio(uri)
        }

    private val textPicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri = result.data?.data
            if (result.resultCode == RESULT_OK && uri != null) importText(uri)
        }

    private val microphonePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startRecording() else {
                toast(R.string.error_mic)
                updateRecording()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (session.token == null) {
            if (intent.action == Intent.ACTION_SEND) toast(R.string.login_first)
            goToLogin()
            finish()
            return
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        show(binding.root)
        sendingRecording = savedInstanceState?.getBoolean(STATE_SENDING) ?: false

        listOf(
            binding.recordToggle, binding.analyzeRecordingButton, binding.deleteRecordingButton,
            binding.importAudioButton, binding.importTextButton, binding.analyzeTextButton,
            binding.historyButton, binding.logoutButton,
        ).forEach { it.setOnClickListener(this) }

        // Texte reçu d'une autre application (intent-filter SEND)
        if (savedInstanceState == null && intent.action == Intent.ACTION_SEND) {
            binding.transcript.setText(intent.getStringExtra(Intent.EXTRA_TEXT))
        }
    }

    override fun onClick(v: View) {
        when (v.id) {
            R.id.recordToggle -> toggleRecording()
            R.id.analyzeRecordingButton -> sendRecording()
            R.id.deleteRecordingButton -> {
                Recorder.file(this).delete()
                updateRecording()
            }
            R.id.importAudioButton -> pick(audioPicker, "*/*", arrayOf("audio/*", "video/mp4"))
            R.id.importTextButton -> pick(textPicker, "text/plain", null)
            R.id.analyzeTextButton -> sendText()
            R.id.historyButton -> startActivity(Intent(this, HistoryActivity::class.java))
            R.id.logoutButton -> logout()
        }
    }

    private fun pick(
        launcher: androidx.activity.result.ActivityResultLauncher<Intent>,
        type: String,
        types: Array<String>?,
    ) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = type
        if (types != null) intent.putExtra(Intent.EXTRA_MIME_TYPES, types)
        launcher.launch(intent)
    }

    private fun toggleRecording() {
        if (Recorder.isRecording) {
            Recorder.stop(this)
            updateRecording()
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startRecording()
        } else {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startRecording() {
        if (!Recorder.start(this)) toast(R.string.error_mic)
        updateRecording()
    }

    private fun updateRecording() {
        val recording = Recorder.isRecording
        val ready = !recording && Recorder.file(this).length() > 0
        binding.recordToggle.isChecked = recording
        binding.recordingLabel.visibility = if (recording) View.VISIBLE else View.GONE
        binding.analyzeRecordingButton.visibility = if (ready) View.VISIBLE else View.GONE
        binding.deleteRecordingButton.visibility = if (ready) View.VISIBLE else View.GONE
        binding.root.keepScreenOn = recording
    }

    private fun sendRecording() {
        val api = session.api()
        val file = Recorder.file(this)
        sendingRecording = true
        background { file.inputStream().use { api.analyzeAudio("audio.m4a", it) } }
    }

    private fun sendText() {
        val text = binding.transcript.text.toString().trim()
        if (text.length < 30) return toast(R.string.error_short)
        val api = session.api()
        sendingRecording = false
        background { api.analyzeText(text) }
    }

    private fun sendAudio(uri: Uri) {
        val api = session.api()
        val resolver = applicationContext.contentResolver
        val formatError = getString(R.string.error_format)
        val sizeError = getString(R.string.error_size)
        sendingRecording = false
        background {
            var name = ""
            var size = 0L
            resolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0) name = c.getString(n).orEmpty()
                    if (s >= 0) size = c.getLong(s)
                }
            }
            val extension = name.substringAfterLast('.', "").lowercase()
            if (extension !in AUDIO) throw ApiException(formatError)
            if (size > 100 * 1024 * 1024) throw ApiException(sizeError)
            val input = resolver.openInputStream(uri) ?: throw ApiException(formatError)
            input.use { api.analyzeAudio("audio.$extension", it) }
        }
    }

    private fun importText(uri: Uri) {
        try {
            val content = contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val buffer = CharArray(MAX_CHARS + 1)
                var total = 0
                while (total < buffer.size) {
                    val read = reader.read(buffer, total, buffer.size - total)
                    if (read < 0) break
                    total += read
                }
                String(buffer, 0, total)
            }.orEmpty()
            if (content.length > MAX_CHARS) toast(R.string.error_size)
            else binding.transcript.setText(content)
        } catch (e: Exception) {
            toast(R.string.error_generic)
        }
    }

    private fun logout() {
        val api = session.api()
        Thread { runCatching { api.logout() } }.start()
        Recorder.file(this).delete()
        goToLogin()
    }

    override fun onSuccess(value: Any) {
        val meeting = value as Meeting
        if (sendingRecording) Recorder.file(this).delete() else binding.transcript.setText("")
        sendingRecording = false
        updateRecording()
        val intent = Intent(this, ResultActivity::class.java)
        intent.putExtra(ResultActivity.EXTRA_ID, meeting.id)
        startActivity(intent)
    }

    override fun showBusy(busy: Boolean) {
        if (!::binding.isInitialized) return
        binding.progress.visibility = if (busy) View.VISIBLE else View.GONE
        listOf(
            binding.recordToggle, binding.analyzeRecordingButton, binding.deleteRecordingButton,
            binding.importAudioButton, binding.analyzeTextButton, binding.logoutButton,
        ).forEach { it.isEnabled = !busy }
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) updateRecording()
    }

    override fun onStop() {
        // Libérer le micro quand l'écran n'est plus visible (sauf simple rotation)
        if (!isChangingConfigurations && Recorder.isRecording) Recorder.stop(this)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_SENDING, sendingRecording)
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val STATE_SENDING = "sendingRecording"
    }
}
