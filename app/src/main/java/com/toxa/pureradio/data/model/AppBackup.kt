package com.toxa.pureradio.data.model

/**
 * Versioned, portable backup of the user's favourites and app settings.
 * Written as JSON so it can be stored on Google Drive or any other document
 * provider through the system file picker.
 */
data class AppBackup(
    val format: String? = FORMAT,
    val version: Int = CURRENT_VERSION,
    val createdAt: Long = 0L,
    val appVersion: String? = null,
    val favorites: List<Station>? = null,
    /** Favourite IDs are kept separately so a backup can still restore the set
     *  even if a station object is missing or was written by another version. */
    val favoriteUuids: List<String>? = null,
    val settings: BackupSettings? = null
) {
    companion object {
        const val FORMAT = "pure-car-radio-backup"
        const val CURRENT_VERSION = 1
    }
}

/**
 * All portable app settings. Every field is nullable so that an older or
 * partially edited backup only changes the values it actually contains.
 */
data class BackupSettings(
    val appTheme: String? = null,
    val appLanguage: String? = null,
    val defaultStartupCategory: String? = null,
    val quitConfirmation: Boolean? = null,
    val resumeLastStation: Boolean? = null,
    val waveformType: String? = null,
    val screensaverEnabled: Boolean? = null,
    val screensaverTimeoutMinutes: Int? = null,
    val screensaverMode: String? = null,
    val audioPassthrough: Boolean? = null,
    val autoUpdateIntervalHours: Int? = null,
    val autoUpdateCheck: Boolean? = null,
    val minTagFilter: Boolean? = null,
    val hideBrokenStations: Boolean? = null,
    val bitrateFilters: List<String>? = null,
    val visibleGenres: List<String>? = null,
    val visibleCountries: List<String>? = null
)
