package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.net.URLEncoder

/** Only relative reads on the fixed TMDB service are available. */
internal class CatalogLookup(profile: JSONObject) {
    private val spec = requireNotNull(profile.optJSONObject("lookup")) { "请从官方目录更新 TMDB 至 1.6.0" }
    private val find = spec.getString("find")
    init {
        require(spec.get("revision") == 1 && spec.getString("projection") == "searchThenSelectedDetail")
        require(find.startsWith("/3/find/{external}?") && find.length <= 256)
        for (key in listOf("movie","tv","movieYear","tvYear"))
            require(spec.getString(key).matches(Regex("[a-z_]{1,48}")))
    }
    fun year(type: String, value: Int?) =
        if (value == null || value == 0) "" else "&" + spec.getString(type + "Year") + "=" + value

    fun resolve(type: String, external: String, locale: String, read: (String) -> String): Int {
        require(external.length in 1..32 && external.all { it.isLetterOrDigit() })
        val route = find.expand(mapOf("external" to URLEncoder.encode(external,"UTF-8"),
            "locale" to URLEncoder.encode(locale,"UTF-8")))
        return JSONObject(read(route)).rows(spec.getString(type)).singleOrNull()
            ?.getInt("id")?.takeIf { it > 0 } ?: error("IMDb 未定位到唯一同类型 TMDB 作品")
    }
}
