package aam.netstat.internal

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

internal object NetstatJson {
    val moshi: Moshi = Moshi.Builder().build()

    val headersAdapter: JsonAdapter<Map<String, List<String>>> = moshi.adapter(
        Types.newParameterizedType(
            Map::class.java,
            String::class.java,
            Types.newParameterizedType(List::class.java, String::class.java),
        )
    )
}
