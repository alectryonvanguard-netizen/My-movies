package com.mymovie.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class JellyfinUser(
    val id: String = "",
    val name: String = ""
)

@Serializable
data class JellyfinItemsResponse(
    val items: List<JellyfinItem> = emptyList(),
    val totalRecordCount: Int = 0
)

@Serializable
data class JellyfinItem(
    val id: String = "",
    val name: String = "",
    val type: String = "",
    val overview: String? = null,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("RunTimeTicks") val runtimeTicks: Long? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("IndexNumber") val episodeNumber: Int? = null,
    @SerialName("ParentIndexNumber") val seasonNumber: Int? = null
) {
    val displayTitle: String
        get() = if (type.equals("Episode", true) && !seriesName.isNullOrBlank()) {
            "$seriesName · S${seasonNumber ?: 1} E${episodeNumber ?: 0} · $name"
        } else name
}
