package com.skys1.geminivoice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skys1.geminivoice.assistant.GeminiLauncher
import com.skys1.geminivoice.bluetooth.PairedBtDevice
import com.skys1.geminivoice.bluetooth.SkyAudioRouter
import com.skys1.geminivoice.data.AppSettings
import com.skys1.geminivoice.data.UserConfig
import com.skys1.geminivoice.service.ServiceStateHolder
import com.skys1.geminivoice.service.VoiceTriggerService
import com.skys1.geminivoice.ui.MainScreen
import com.skys1.geminivoice.ui.theme.SkyS1Theme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var settings: AppSettings
    private lateinit var audioRouter: SkyAudioRouter

    private val hasAllPermissionsState = mutableStateOf(false)
    private val pairedDevicesState = mutableStateOf<List<PairedBtDevice>>(emptyList())

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasAllPermissionsState.value = checkRequiredPermissions()
        if (hasAllPermissionsState.value) {
            refreshPairedDevices()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        audioRouter = SkyAudioRouter(this)

        hasAllPermissionsState.value = checkRequiredPermissions()
        if (hasAllPermissionsState.value) {
            refreshPairedDevices()
        }

        setContent {
            SkyS1Theme {
                var config by remember { mutableStateOf(settings.load()) }
                val serviceState by ServiceStateHolder.state.collectAsStateWithLifecycle()
                val pairedDevices by pairedDevicesState
                val hasPermissions by hasAllPermissionsState

                var isMicTesting by remember { mutableStateOf(false) }
                var micLevel by remember { mutableFloatStateOf(0f) }
                var micDbText by remember { mutableStateOf("대기") }
                var activeRouteLabel by remember { mutableStateOf(audioRouter.getCurrentCommunicationDeviceLabel()) }
                var micTestJob by remember { mutableStateOf<Job?>(null) }
                val scope = rememberCoroutineScope()

                // 첫 기기 자동 선택 (스카이 S1 추천 우선)
                LaunchedEffect(pairedDevices) {
                    if (config.selectedDeviceAddress.isBlank() && pairedDevices.isNotEmpty()) {
                        val preferred = pairedDevices.firstOrNull { it.isLikelySkyS1 }
                        if (preferred != null) {
                            config = config.copy(
                                selectedDeviceAddress = preferred.address,
                                selectedDeviceName = preferred.name
                            )
                            settings.save(config)
                        }
                    }
                }

                MainScreen(
                    config = config,
                    serviceState = serviceState,
                    pairedDevices = pairedDevices,
                    hasAllPermissions = hasPermissions,
                    isMicTesting = isMicTesting,
                    micLevel = micLevel,
                    micDbText = micDbText,
                    activeRouteLabel = activeRouteLabel,
                    onRequestPermissions = { requestMissingPermissions() },
                    onRefreshDevices = {
                        refreshPairedDevices()
                        activeRouteLabel = audioRouter.getCurrentCommunicationDeviceLabel()
                    },
                    onUpdateConfig = { updated ->
                        config = updated
                        settings.save(updated)
                    },
                    onToggleService = {
                        if (!checkRequiredPermissions()) {
                            requestMissingPermissions()
                            return@MainScreen
                        }
                        if (serviceState.isRunning) {
                            VoiceTriggerService.stop(this)
                        } else {
                            // 마이크 테스트 중이면 충돌 방지 위해 먼저 종료
                            if (isMicTesting) {
                                isMicTesting = false
                                micTestJob?.cancel()
                                audioRouter.stopBluetoothMicRouting()
                            }
                            VoiceTriggerService.start(this)
                        }
                    },
                    onToggleMicTest = {
                        if (!checkRequiredPermissions()) {
                            requestMissingPermissions()
                            return@MainScreen
                        }
                        if (isMicTesting) {
                            isMicTesting = false
                            micTestJob?.cancel()
                            audioRouter.stopBluetoothMicRouting()
                            micLevel = 0f
                            micDbText = "중지됨"
                            activeRouteLabel = audioRouter.getCurrentCommunicationDeviceLabel()
                        } else {
                            isMicTesting = true
                            micDbText = "연결 중..."
                            audioRouter.startBluetoothMicRouting(config.selectedDeviceAddress) { _, msg ->
                                runOnUiThread {
                                    activeRouteLabel = audioRouter.getCurrentCommunicationDeviceLabel()
                                    ServiceStateHolder.addLog("마이크 테스트: $msg")
                                }
                            }
                            micTestJob = scope.launch {
                                audioRouter.measureMicLevelOnce(
                                    onLevel = { level, text ->
                                        runOnUiThread {
                                            micLevel = level
                                            micDbText = text
                                        }
                                    },
                                    isRunning = { isMicTesting }
                                )
                            }
                        }
                    },
                    onTestLaunchGemini = {
                        val result = GeminiLauncher.launch(this)
                        ServiceStateHolder.addLog("수동 호출 → ${result.method}: ${result.detail}")
                    },
                    onOpenAssistantSettings = {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                        }.onFailure {
                            startActivity(Intent(Settings.ACTION_SETTINGS))
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasAllPermissionsState.value = checkRequiredPermissions()
        if (hasAllPermissionsState.value) {
            refreshPairedDevices()
        }
    }

    private fun requiredPermissions(): List<String> {
        val list = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list
    }

    private fun checkRequiredPermissions(): Boolean {
        return requiredPermissions().all { perm ->
            ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestMissingPermissions() {
        val missing = requiredPermissions().filter { perm ->
            ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun refreshPairedDevices() {
        pairedDevicesState.value = audioRouter.getPairedDevices()
    }
}
