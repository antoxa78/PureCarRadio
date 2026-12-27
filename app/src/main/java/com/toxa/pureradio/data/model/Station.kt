package com.toxa.pureradio.data.model

import com.google.gson.annotations.SerializedName

data class Station(
    @SerializedName(value = "stationuuid", alternate = ["stationUuid"]) val stationUuid: String,
    @SerializedName("name") val name: String,
    @SerializedName("url") val url: String,
    @SerializedName("favicon") val favicon: String,
    @SerializedName("tags") val tags: String,
    @SerializedName("country") val country: String,
    @SerializedName(value = "countrycode", alternate = ["countryCode"]) val countryCode: String? = null,
    @SerializedName("language") val language: String,
    @SerializedName("votes") val votes: Int,
    @SerializedName("codec") val codec: String? = "",
    @SerializedName("bitrate") val bitrate: Int,
    /** Radio Browser's resolved stream URL; many `url` values are .pls/.m3u playlists. */
    @SerializedName(value = "url_resolved", alternate = ["urlResolved"]) val urlResolved: String? = null
) {
    /** Prefer the directly playable stream URL when the database resolved one. */
    val streamUrl: String get() = urlResolved?.takeIf { it.isNotBlank() } ?: url
}
