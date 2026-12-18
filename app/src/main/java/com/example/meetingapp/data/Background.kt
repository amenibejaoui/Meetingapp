package com.example.meetingai.data

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * Exécute le réseau hors de l'écran. Le résultat est gardé si l'activité
 * n'est pas visible (rotation, autre application), puis livré à son retour.
 */
object Background {
    private val executor = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableMapOf<String, (Result<Any>) -> Unit>()
    private val pending = mutableMapOf<String, Result<Any>>()
    private val running = mutableSetOf<String>()
    private var generation = 0

    fun isRunning(key: String) = key in running

    fun run(key: String, work: () -> Any) {
        if (!running.add(key)) return
        val current = generation
        executor.execute {
            val result = runCatching(work)
            main.post {
                if (current != generation) return@post
                running.remove(key)
                val listener = listeners[key]
                if (listener != null) listener(result) else pending[key] = result
            }
        }
    }

    fun attach(key: String, listener: (Result<Any>) -> Unit) {
        listeners[key] = listener
        pending.remove(key)?.let(listener)
    }

    fun detach(key: String) {
        listeners.remove(key)
    }

    /** À la déconnexion : les anciens résultats sont abandonnés. */
    fun reset() {
        generation++
        pending.clear()
        running.clear()
    }
}
