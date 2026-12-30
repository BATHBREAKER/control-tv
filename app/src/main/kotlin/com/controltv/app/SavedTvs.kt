package com.controltv.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Un televisor vinculado. [pin] es la huella de su certificado; [pointer] indica que el mouse ya se activó. */
data class Tv(val id: String, val name: String, val host: String, val pin: String, val pointer: Boolean = false)

class SavedTvs(context: Context) {
    private val prefs = context.getSharedPreferences("tvs", Context.MODE_PRIVATE)

    fun all(): List<Tv> = runCatching {
        val list = JSONArray(prefs.getString("list", "[]"))
        List(list.length()) { list.getJSONObject(it) }.map {
            Tv(it.getString("id"), it.getString("name"), it.getString("host"), it.getString("pin"), it.optBoolean("pointer"))
        }
    }.getOrDefault(emptyList())

    /** El último usado queda primero. */
    fun put(tv: Tv) = write(listOf(tv) + all().filter { it.id != tv.id })
    fun remove(id: String) = write(all().filter { it.id != id })

    private fun write(tvs: List<Tv>) {
        val list = JSONArray()
        tvs.forEach {
            list.put(JSONObject().put("id", it.id).put("name", it.name).put("host", it.host).put("pin", it.pin).put("pointer", it.pointer))
        }
        prefs.edit().putString("list", list.toString()).apply()
    }
}
