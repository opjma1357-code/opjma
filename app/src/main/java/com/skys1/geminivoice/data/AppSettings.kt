package com.skys1.geminivoice.data

import android.content.Context

enum class TriggerMode(val label: String, val description: String) {
    VOICE_KEYWORD("음성 키워드", "안경 마이크를 통해 호출 키워드를 상시 대기합니다."),
    GLASSES_BUTTON("안경 버튼", "안경다리 터치(재생/일시정지) 신호로 호출합니다."),
    BOTH("동시 사용", "음성 키워드와 안경 버튼 신호를 모두 감지합니다."),
    MANUAL_ONLY("수동 테스트", "백그라운드 대기 없이 버튼으로만 호출합니다.")
}

data class UserConfig(
    val selectedDeviceAddress: String = "",
    val selectedDeviceName: String = "",
    val triggerMode: TriggerMode = TriggerMode.BOTH,
    val wakeKeywordsCsv: String = "제미나이, 헤이 제미나이, 하이 제미나이, gemini, hey gemini",
    val requireDoubleTap: Boolean = true,
    val autoRouteSco: Boolean = true
) {
    fun parsedKeywords(): List<String> =
        wakeKeywordsCsv
            .split(",")
            .map { it.trim().lowercase().replace(" ", "") }
            .filter { it.isNotEmpty() }
}

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("sky_s1_gemini_prefs", Context.MODE_PRIVATE)

    fun load(): UserConfig {
        val modeName = prefs.getString(KEY_TRIGGER_MODE, TriggerMode.BOTH.name)
        val mode = runCatching { TriggerMode.valueOf(modeName ?: TriggerMode.BOTH.name) }
            .getOrDefault(TriggerMode.BOTH)
        return UserConfig(
            selectedDeviceAddress = prefs.getString(KEY_DEVICE_ADDRESS, "") ?: "",
            selectedDeviceName = prefs.getString(KEY_DEVICE_NAME, "") ?: "",
            triggerMode = mode,
            wakeKeywordsCsv = prefs.getString(
                KEY_WAKE_KEYWORDS,
                "제미나이, 헤이 제미나이, 하이 제미나이, gemini, hey gemini"
            ) ?: "제미나이, 헤이 제미나이, 하이 제미나이, gemini, hey gemini",
            requireDoubleTap = prefs.getBoolean(KEY_DOUBLE_TAP, true),
            autoRouteSco = prefs.getBoolean(KEY_AUTO_SCO, true)
        )
    }

    fun save(config: UserConfig) {
        prefs.edit()
            .putString(KEY_DEVICE_ADDRESS, config.selectedDeviceAddress)
            .putString(KEY_DEVICE_NAME, config.selectedDeviceName)
            .putString(KEY_TRIGGER_MODE, config.triggerMode.name)
            .putString(KEY_WAKE_KEYWORDS, config.wakeKeywordsCsv)
            .putBoolean(KEY_DOUBLE_TAP, config.requireDoubleTap)
            .putBoolean(KEY_AUTO_SCO, config.autoRouteSco)
            .apply()
    }

    companion object {
        private const val KEY_DEVICE_ADDRESS = "device_address"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_TRIGGER_MODE = "trigger_mode"
        private const val KEY_WAKE_KEYWORDS = "wake_keywords"
        private const val KEY_DOUBLE_TAP = "require_double_tap"
        private const val KEY_AUTO_SCO = "auto_route_sco"
    }
}
