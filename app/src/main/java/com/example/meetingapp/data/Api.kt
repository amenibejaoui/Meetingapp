package com.example.meetingai.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class Api(private val server: String, private val token: String?) {

    fun authenticate(register: Boolean, email: String, password: String): String {
        val path = if (register) "/auth/register" else "/auth/login"
        val body = JSONObject().put("email", email).put("password", password)
        return JSONObject(call("POST", path, body)).getString("token")
    }

    fun logout() {
        call("POST", "/auth/logout", JSONObject())
    }

    fun meetings(query: String): List<Summary> {
        val array = JSONArray(call("GET", "/meetings?q=" + URLEncoder.encode(query, "UTF-8")))
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            Summary(o.getInt("id"), o.getString("titre"), o.getString("date"))
        }
    }

    fun meeting(id: Int): Meeting = parse(call("GET", "/meetings/$id"))

    fun delete(id: Int) {
        call("DELETE", "/meetings/$id")
    }

    fun setTask(id: Int, done: Boolean) {
        call("POST", "/tasks/$id", JSONObject().put("fait", done))
    }

    fun analyzeText(text: String): Meeting =
        parse(call("POST", "/analyze/text", JSONObject().put("transcript", text)))

    fun analyzeAudio(fileName: String, audio: InputStream): Meeting {
        val boundary = "MeetingAI${System.currentTimeMillis()}"
        val type = "multipart/form-data; boundary=$boundary"
        return parse(send("POST", "/analyze/audio", type) { out ->
            val head = "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n"
            out.write(head.toByteArray())
            audio.copyTo(out)
            out.write("\r\n--$boundary--\r\n".toByteArray())
        })
    }

    private fun call(method: String, path: String, body: JSONObject? = null): String =
        send(method, path, "application/json; charset=utf-8", body?.let { json ->
            { out: OutputStream -> out.write(json.toString().toByteArray()) }
        })

    private fun send(
        method: String,
        path: String,
        type: String,
        write: ((OutputStream) -> Unit)?,
    ): String {
        var connection: HttpURLConnection? = null
        try {
            val c = URL(server + path).openConnection() as HttpURLConnection
            connection = c
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 20 * 60_000
            token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            if (write != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", type)
                c.setChunkedStreamingMode(0)
                c.outputStream.use(write)
            }
            val code = c.responseCode
            val stream = if (code == 200) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code != 200) {
                val detail = runCatching { JSONObject(body).get("detail") as? String }.getOrNull()
                throw ApiException(detail ?: "Demande refusée ($code). Vérifiez les champs.", code)
            }
            return body
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            throw ApiException("", -1)
        } catch (e: Exception) {
            throw ApiException("", -1)
        } finally {
            connection?.disconnect()
        }
    }

    private fun JSONObject.textOrNull(key: String): String? =
        if (isNull(key)) null else getString(key)

    private fun items(array: JSONArray): List<Item> =
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            Item(
                id = o.getInt("id"),
                text = o.getString("texte"),
                quote = o.getString("citation"),
                verified = o.getBoolean("verifie"),
                owner = o.textOrNull("responsable"),
                due = o.textOrNull("echeance"),
                done = o.getBoolean("fait"),
            )
        }

    private fun parse(body: String): Meeting {
        val o = JSONObject(body)
        return Meeting(
            id = o.getInt("id"),
            title = o.getString("titre"),
            summary = o.getString("resume"),
            decisions = items(o.getJSONArray("decisions")),
            tasks = items(o.getJSONArray("taches")),
            transcript = o.getString("transcript"),
            report = o.getString("compte_rendu"),
        )
    }
}

class ApiException(message: String, val code: Int = 0) : Exception(message)
