package com.skys1.geminivoice.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

data class PairedBtDevice(
    val name: String,
    val address: String,
    val isLikelySkyS1: Boolean
)

class SkyAudioRouter(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private var scoReceiverRegistered = false
    private var legacyScoCallback: ((Boolean) -> Unit)? = null

    private val scoStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED) return
            val state = intent.getIntExtra(
                AudioManager.EXTRA_SCO_AUDIO_STATE,
                AudioManager.SCO_AUDIO_STATE_ERROR
            )
            when (state) {
                AudioManager.SCO_AUDIO_STATE_CONNECTED -> legacyScoCallback?.invoke(true)
                AudioManager.SCO_AUDIO_STATE_DISCONNECTED,
                AudioManager.SCO_AUDIO_STATE_ERROR -> legacyScoCallback?.invoke(false)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<PairedBtDevice> {
        val adapter = bluetoothAdapter ?: return emptyList()
        return runCatching {
            adapter.bondedDevices.orEmpty().map { device ->
                val safeName = device.name?.takeIf { it.isNotBlank() } ?: "이름 없는 기기"
                PairedBtDevice(
                    name = safeName,
                    address = device.address,
                    isLikelySkyS1 = isSkyS1Name(safeName)
                )
            }.sortedWith(
                compareByDescending<PairedBtDevice> { it.isLikelySkyS1 }
                    .thenBy { it.name.lowercase() }
            )
        }.getOrDefault(emptyList())
    }

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun startBluetoothMicRouting(
        preferredAddress: String = "",
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        if (!isBluetoothEnabled()) {
            onResult(false, "블루투스가 꺼져 있어 스마트폰 마이크로 동작합니다.")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                val commDevices = audioManager.availableCommunicationDevices
                val btDevices = commDevices.filter {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                val target = btDevices.firstOrNull {
                    preferredAddress.isNotBlank() &&
                        it.address.equals(preferredAddress, ignoreCase = true)
                } ?: btDevices.firstOrNull()

                if (target != null) {
                    val ok = audioManager.setCommunicationDevice(target)
                    if (ok) {
                        val label = target.productName?.toString()?.ifBlank { "블루투스 안경" }
                            ?: "블루투스 안경"
                        onResult(true, "마이크 라우팅 연결됨: $label (API 31+)")
                    } else {
                        onResult(false, "setCommunicationDevice 전환 실패 (기본 마이크 사용)")
                    }
                } else {
                    onResult(false, "연결된 HFP/BLE 헤드셋 오디오 장치를 찾지 못했습니다.")
                }
            } catch (e: SecurityException) {
                onResult(false, "BLUETOOTH_CONNECT 권한이 필요합니다.")
            } catch (e: Exception) {
                onResult(false, "오디오 라우팅 오류: ${e.message}")
            }
        } else {
            @Suppress("DEPRECATION")
            try {
                legacyScoCallback = { connected ->
                    if (connected) {
                        onResult(true, "Bluetooth SCO 마이크 연결됨 (Legacy)")
                    } else {
                        onResult(false, "Bluetooth SCO 연결 해제됨")
                    }
                }
                registerScoReceiverIfNeeded()
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                audioManager.startBluetoothSco()
                audioManager.isBluetoothScoOn = true
            } catch (e: Exception) {
                onResult(false, "Legacy SCO 시작 오류: ${e.message}")
            }
        }
    }

    fun stopBluetoothMicRouting() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                audioManager.stopBluetoothSco()
                unregisterScoReceiverIfNeeded()
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {
            // 안전하게 무시
        }
    }

    fun getCurrentCommunicationDeviceLabel(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dev = audioManager.communicationDevice
            if (dev != null) {
                "${dev.productName ?: "알 수 없는 장치"} (${deviceTypeLabel(dev.type)})"
            } else {
                "기본 스마트폰 마이크"
            }
        } else {
            @Suppress("DEPRECATION")
            if (audioManager.isBluetoothScoOn) "Bluetooth SCO 활성화됨" else "기본 스마트폰 마이크"
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun measureMicLevelOnce(
        sampleRate: Int = 16000,
        onLevel: (normalized: Float, dbText: String) -> Unit,
        isRunning: () -> Boolean
    ) = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onLevel(0f, "오디오 버퍼 오류")
            return@withContext
        }
        val buffer = ShortArray(minBuf / 2)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
        } catch (e: Exception) {
            onLevel(0f, "마이크 접근 실패: ${e.message}")
            return@withContext
        }

        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                onLevel(0f, "마이크 초기화 실패")
                return@withContext
            }
            recorder.startRecording()
            while (isRunning()) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    var sum = 0.0
                    for (i in 0 until read) {
                        val s = buffer[i].toDouble()
                        sum += s * s
                    }
                    val rms = sqrt(sum / read)
                    val normalized = (rms / 8000.0).coerceIn(0.0, 1.0).toFloat()
                    val db = if (rms > 1.0) 20.0 * kotlin.math.log10(rms / 32767.0) else -90.0
                    onLevel(normalized, String.format("%.1f dBFS", db))
                }
            }
        } catch (_: Exception) {
            onLevel(0f, "측정 중단됨")
        } finally {
            runCatching {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
                recorder.release()
            }
        }
    }

    private fun registerScoReceiverIfNeeded() {
        if (scoReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(scoStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(scoStateReceiver, filter)
        }
        scoReceiverRegistered = true
    }

    private fun unregisterScoReceiverIfNeeded() {
        if (!scoReceiverRegistered) return
        runCatching { context.unregisterReceiver(scoStateReceiver) }
        scoReceiverRegistered = false
    }

    private fun deviceTypeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO/HFP"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE Headset"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "내장 마이크"
        else -> "기타 오디오"
    }

    companion object {
        private val SKY_HINTS = listOf("sky", "sg-s1", "s1", "fit", "스카이", "glass")

        fun isSkyS1Name(name: String): Boolean {
            val lower = name.lowercase()
            return SKY_HINTS.any { lower.contains(it) }
        }
    }
}
