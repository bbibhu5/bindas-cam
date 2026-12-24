package com.bindascam.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bindascam.domain.model.ColorGradeConfig
import com.bindascam.domain.model.GridOverlayMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray

private val Context.bindasCamDataStore by preferencesDataStore(name = "bindas_cam_settings")

/**
 * Persistent user preferences for Bindas Cam.
 */
data class CameraAppSettings(
    val darkProTheme: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val gridOverlay: GridOverlayMode = GridOverlayMode.RULE_OF_THIRDS,
    val showHistogram: Boolean = true,
    val showFocusPeaking: Boolean = false,
    val showZebra: Boolean = false,
    val showFalseColor: Boolean = false,
    val showHorizonLevel: Boolean = true,
    val watermarkEnabled: Boolean = false,
    val dateStampEnabled: Boolean = false,
    val rawPlusJpeg: Boolean = false,
    val thermalGuardEnabled: Boolean = true,
    val saveEditRecipeSidecar: Boolean = true,
    val aiUpscaleFactor: Int = 8
)

/**
 * Offline-first DataStore repository for Bindas Cam settings and user-defined JSON presets.
 */
class SettingsRepository(
    private val context: Context
) {
    private val KEY_DARK_THEME = booleanPreferencesKey("dark_pro_theme")
    private val KEY_ONBOARDING = booleanPreferencesKey("onboarding_done")
    private val KEY_GRID = stringPreferencesKey("grid_overlay")
    private val KEY_HIST = booleanPreferencesKey("show_histogram")
    private val KEY_PEAKING = booleanPreferencesKey("show_peaking")
    private val KEY_ZEBRA = booleanPreferencesKey("show_zebra")
    private val KEY_FALSE_COLOR = booleanPreferencesKey("show_false_color")
    private val KEY_HORIZON = booleanPreferencesKey("show_horizon")
    private val KEY_WATERMARK = booleanPreferencesKey("watermark_enabled")
    private val KEY_DATE_STAMP = booleanPreferencesKey("date_stamp_enabled")
    private val KEY_RAW_JPEG = booleanPreferencesKey("raw_plus_jpeg")
    private val KEY_THERMAL = booleanPreferencesKey("thermal_guard")
    private val KEY_SIDECAR = booleanPreferencesKey("save_recipe_sidecar")
    private val KEY_AI_UPSCALE = intPreferencesKey("ai_upscale_factor")
    private val KEY_USER_PRESETS = stringPreferencesKey("user_presets_json")

    val settingsFlow: Flow<CameraAppSettings> = context.bindasCamDataStore.data.map { p ->
        CameraAppSettings(
            darkProTheme = p[KEY_DARK_THEME] ?: true,
            onboardingCompleted = p[KEY_ONBOARDING] ?: false,
            gridOverlay = runCatching {
                GridOverlayMode.valueOf(p[KEY_GRID] ?: GridOverlayMode.RULE_OF_THIRDS.name)
            }.getOrDefault(GridOverlayMode.RULE_OF_THIRDS),
            showHistogram = p[KEY_HIST] ?: true,
            showFocusPeaking = p[KEY_PEAKING] ?: false,
            showZebra = p[KEY_ZEBRA] ?: false,
            showFalseColor = p[KEY_FALSE_COLOR] ?: false,
            showHorizonLevel = p[KEY_HORIZON] ?: true,
            watermarkEnabled = p[KEY_WATERMARK] ?: false,
            dateStampEnabled = p[KEY_DATE_STAMP] ?: false,
            rawPlusJpeg = p[KEY_RAW_JPEG] ?: false,
            thermalGuardEnabled = p[KEY_THERMAL] ?: true,
            saveEditRecipeSidecar = p[KEY_SIDECAR] ?: true,
            aiUpscaleFactor = p[KEY_AI_UPSCALE] ?: 8
        )
    }

    val userPresetsFlow: Flow<List<ColorGradeConfig>> = context.bindasCamDataStore.data.map { p ->
        parsePresetArray(p[KEY_USER_PRESETS] ?: "[]")
    }

    suspend fun updateSettings(transform: (CameraAppSettings) -> CameraAppSettings) {
        context.bindasCamDataStore.edit { p ->
            val cur = CameraAppSettings(
                darkProTheme = p[KEY_DARK_THEME] ?: true,
                onboardingCompleted = p[KEY_ONBOARDING] ?: false,
                gridOverlay = runCatching { GridOverlayMode.valueOf(p[KEY_GRID] ?: GridOverlayMode.RULE_OF_THIRDS.name) }.getOrDefault(GridOverlayMode.RULE_OF_THIRDS),
                showHistogram = p[KEY_HIST] ?: true,
                showFocusPeaking = p[KEY_PEAKING] ?: false,
                showZebra = p[KEY_ZEBRA] ?: false,
                showFalseColor = p[KEY_FALSE_COLOR] ?: false,
                showHorizonLevel = p[KEY_HORIZON] ?: true,
                watermarkEnabled = p[KEY_WATERMARK] ?: false,
                dateStampEnabled = p[KEY_DATE_STAMP] ?: false,
                rawPlusJpeg = p[KEY_RAW_JPEG] ?: false,
                thermalGuardEnabled = p[KEY_THERMAL] ?: true,
                saveEditRecipeSidecar = p[KEY_SIDECAR] ?: true,
                aiUpscaleFactor = p[KEY_AI_UPSCALE] ?: 8
            )
            val next = transform(cur)
            p[KEY_DARK_THEME] = next.darkProTheme
            p[KEY_ONBOARDING] = next.onboardingCompleted
            p[KEY_GRID] = next.gridOverlay.name
            p[KEY_HIST] = next.showHistogram
            p[KEY_PEAKING] = next.showFocusPeaking
            p[KEY_ZEBRA] = next.showZebra
            p[KEY_FALSE_COLOR] = next.showFalseColor
            p[KEY_HORIZON] = next.showHorizonLevel
            p[KEY_WATERMARK] = next.watermarkEnabled
            p[KEY_DATE_STAMP] = next.dateStampEnabled
            p[KEY_RAW_JPEG] = next.rawPlusJpeg
            p[KEY_THERMAL] = next.thermalGuardEnabled
            p[KEY_SIDECAR] = next.saveEditRecipeSidecar
            p[KEY_AI_UPSCALE] = next.aiUpscaleFactor
        }
    }

    suspend fun saveUserPreset(preset: ColorGradeConfig) {
        context.bindasCamDataStore.edit { p ->
            val list = parsePresetArray(p[KEY_USER_PRESETS] ?: "[]").toMutableList()
            val idx = list.indexOfFirst { it.id == preset.id }
            if (idx >= 0) list[idx] = preset else list.add(0, preset)
            val arr = JSONArray()
            list.forEach { arr.put(org.json.JSONObject(it.toJson())) }
            p[KEY_USER_PRESETS] = arr.toString()
        }
    }

    suspend fun deleteUserPreset(id: String) {
        context.bindasCamDataStore.edit { p ->
            val list = parsePresetArray(p[KEY_USER_PRESETS] ?: "[]").filterNot { it.id == id }
            val arr = JSONArray()
            list.forEach { arr.put(org.json.JSONObject(it.toJson())) }
            p[KEY_USER_PRESETS] = arr.toString()
        }
    }

    private fun parsePresetArray(raw: String): List<ColorGradeConfig> = runCatching {
        val arr = JSONArray(raw)
        val out = mutableListOf<ColorGradeConfig>()
        for (i in 0 until arr.length()) {
            ColorGradeConfig.fromJson(arr.getJSONObject(i).toString()).getOrNull()?.let { out.add(it) }
        }
        out
    }.getOrDefault(emptyList())
}
