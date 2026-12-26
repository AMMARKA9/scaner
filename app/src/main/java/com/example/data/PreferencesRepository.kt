package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.EnhanceStrength
import com.example.model.PdfQuality
import com.example.model.ScanFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.snapDocDataStore: DataStore<Preferences> by preferencesDataStore(name = "snapdoc_prefs")

data class UserPreferences(
    /** null follows the system setting. */
    val isDarkMode: Boolean? = null,
    val appLockEnabled: Boolean = false,
    val loaded: Boolean = false,
    val defaultFilter: ScanFilter = ScanFilter.AUTO_ENHANCE,
    val defaultEnhanceStrength: EnhanceStrength = EnhanceStrength.MEDIUM,
    val defaultPdfQuality: PdfQuality = PdfQuality.MEDIUM,
    val confirmCropDefault: Boolean = true,
    val autoCaptureEnabled: Boolean = false,
    val searchablePdfEnabled: Boolean = true
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val APP_LOCK = booleanPreferencesKey("app_lock")
        val DEFAULT_FILTER = stringPreferencesKey("default_filter")
        val DEFAULT_STRENGTH = stringPreferencesKey("default_strength")
        val DEFAULT_PDF_QUALITY = stringPreferencesKey("default_pdf_quality")
        val CONFIRM_CROP = booleanPreferencesKey("confirm_crop")
        val AUTO_CAPTURE = booleanPreferencesKey("auto_capture")
        val SEARCHABLE_PDF = booleanPreferencesKey("searchable_pdf")
    }

    val preferencesFlow: Flow<UserPreferences> = context.snapDocDataStore.data
        .catch { e ->
            if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { prefs ->
            UserPreferences(
                isDarkMode = prefs[Keys.DARK_MODE],
                appLockEnabled = prefs[Keys.APP_LOCK] ?: false,
                loaded = true,
                defaultFilter = prefs[Keys.DEFAULT_FILTER]?.let {
                    runCatching { ScanFilter.valueOf(it) }.getOrNull()
                } ?: ScanFilter.AUTO_ENHANCE,
                defaultEnhanceStrength = prefs[Keys.DEFAULT_STRENGTH]?.let {
                    runCatching { EnhanceStrength.valueOf(it) }.getOrNull()
                } ?: EnhanceStrength.MEDIUM,
                defaultPdfQuality = prefs[Keys.DEFAULT_PDF_QUALITY]?.let {
                    runCatching { PdfQuality.valueOf(it) }.getOrNull()
                } ?: PdfQuality.MEDIUM,
                confirmCropDefault = prefs[Keys.CONFIRM_CROP] ?: true,
                autoCaptureEnabled = prefs[Keys.AUTO_CAPTURE] ?: false,
                searchablePdfEnabled = prefs[Keys.SEARCHABLE_PDF] ?: true
            )
        }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.snapDocDataStore.edit { it[Keys.APP_LOCK] = enabled }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.snapDocDataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setDefaultFilter(filter: ScanFilter) {
        context.snapDocDataStore.edit { it[Keys.DEFAULT_FILTER] = filter.name }
    }

    suspend fun setDefaultEnhanceStrength(strength: EnhanceStrength) {
        context.snapDocDataStore.edit { it[Keys.DEFAULT_STRENGTH] = strength.name }
    }

    suspend fun setDefaultPdfQuality(quality: PdfQuality) {
        context.snapDocDataStore.edit { it[Keys.DEFAULT_PDF_QUALITY] = quality.name }
    }

    suspend fun setConfirmCropDefault(confirm: Boolean) {
        context.snapDocDataStore.edit { it[Keys.CONFIRM_CROP] = confirm }
    }

    suspend fun setAutoCaptureEnabled(enabled: Boolean) {
        context.snapDocDataStore.edit { it[Keys.AUTO_CAPTURE] = enabled }
    }

    suspend fun setSearchablePdfEnabled(enabled: Boolean) {
        context.snapDocDataStore.edit { it[Keys.SEARCHABLE_PDF] = enabled }
    }
}
