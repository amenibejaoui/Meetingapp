package com.example.meetingai.data

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Enregistrement du micro. Un seul à la fois. */
object Recorder {
    private var recorder: MediaRecorder? = null

    val isRecording get() = recorder != null

    fun file(context: Context) = File(context.filesDir, "enregistrement.m4a")

    fun start(context: Context): Boolean {
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context.applicationContext)
        else MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44_100)
            r.setAudioEncodingBitRate(96_000)
            r.setOutputFile(file(context).absolutePath)
            r.prepare()
            r.start()
            recorder = r
            true
        } catch (e: Exception) {
            r.release()
            false
        }
    }

    fun stop(context: Context) {
        val r = recorder ?: return
        recorder = null
        try {
            r.stop()
        } catch (e: RuntimeException) {
            file(context).delete() // enregistrement trop court
        } finally {
            r.release()
        }
    }
}
