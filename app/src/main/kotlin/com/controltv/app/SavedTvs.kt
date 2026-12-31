package com.controltv.app

import android.content.Context
import com.controltv.core.Brand
import com.controltv.core.Credentials
import com.controltv.core.TvInfo
import org.json.JSONArray
import org.json.JSONObject

/** Un televisor vinculado. En Android TV, [pin] es la huella de su certificado y [pointer] indica que el mouse ya se activó; las otras marcas usan [credentials]. Por infrarrojo, [credentials] guarda las señales de cada botón y [pin], la marca que se eligió. Por Bluetooth, [host] es la dirección Bluetooth del televisor. */
data class Tv(
    val id: String, val name: String, val host: String, val pin: String, val pointer: Boolean = false,
    val brand: Brand = Brand.ANDROID, val credentials: Credentials? = null,
) {
    val info get() = TvInfo(id, name, host, brand)
}

class SavedTvs(context: Context) {
    private val prefs = context.getSharedPreferences("tvs", Context.MODE_PRIVATE)

    fun all(): List<Tv> = runCatching {
        val list = JSONArray(prefs.getString("list", "[]"))
        List(list.length()) { list.getJSONObject(it) }.map {
            Tv(
                it.getString("id"), it.getString("name"), it.getString("host"), it.getString("pin"), it.optBoolean("pointer"),
                Brand.entries.find { brand -> brand.name == it.optString("brand") } ?: Brand.ANDROID,
                it.optJSONObject("credentials")?.let { c -> Credentials(c.text("secret"), c.text("pin"), c.optBoolean("secure"), c.optString("macs").split(',').filter { mac -> mac.isNotEmpty() }) },
            )
        }
    }.getOrDefault(emptyList())

    /** El último usado queda primero. */
    fun put(tv: Tv) = write(listOf(tv) + all().filter { it.id != tv.id })
    fun remove(id: String) = write(all().filter { it.id != id })

    private fun JSONObject.text(name: String) = optString(name).ifEmpty { null }

    private fun write(tvs: List<Tv>) {
        val list = JSONArray()
        tvs.forEach {
            val tv = JSONObject().put("id", it.id).put("name", it.name).put("host", it.host).put("pin", it.pin).put("pointer", it.pointer).put("brand", it.brand.name)
            it.credentials?.let { c -> tv.put("credentials", JSONObject().put("secret", c.secret).put("pin", c.pin).put("secure", c.secure).put("macs", c.macs.joinToString(","))) }
            list.put(tv)
        }
        prefs.edit().putString("list", list.toString()).apply()
    }
}
