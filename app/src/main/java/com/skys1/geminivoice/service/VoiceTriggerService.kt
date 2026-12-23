package com.skys1.geminivoice.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import com.skys1.geminivoice.MainActivity
import com.skys1.geminivoice.R
import com.skys1.geminivoice.assistant.GeminiLauncher
import com.skys1.geminivoice.bluetooth.SkyAudioRouter
import com.skys1.geminivoice.data.AppSettings
import com.skys1.geminivoice.data.TriggerMode
import com.skys1.geminivoice.data.UserConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ServiceUiState(
    val isRunning: Boolean = false,
    val statusText: String = "대기 중",
    val scoConnected: Boolean = false,
    val scoStatusText: String = "연결되지 않음",
    val lastHeardText: String = "",
    val logs: List<String> = emptyList()
)

object ServiceStateHolder {
    private val _state = MutableStateFlow(ServiceUiState())
    val state: StateFlow<ServiceUiState> = _state.asStateFlow()

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.KOREA)

    fun update(transform: (ServiceUiState) -> ServiceUiState) {
        _state.value = transform(_state.value)
    }

    fun addLog(message: String) {
        val stamp = timeFmt.format(Date())
        val entry = "[$stamp] $message"
        _state.value = _state.value.copy(
            logs = (listOf(entry) + _state.value.logs).take(12)
        )
    }
}

class VoiceTriggerService : Service() {

    private lateinit var audioRouter: SkyAudioRouter
    private lateinit var settings: AppSettings
    private var config: UserConfig = UserConfig()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var mediaSession: MediaSession? = null

    private var isListeningLoopActive = false
    private var lastTriggerTimeMs = 0L
    private var lastButtonTapMs = 0L
    private var isDestroyed = false

    private val restartRunnable = Runnable {
        if (!isDestroyed && isListeningLoopActive) {
            startSpeechListeningOnce()
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioRouter = SkyAudioRouter(this)
        settings = AppSettings(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TRIGGER_NOW -> {
                triggerGemini("수동 테스트")
                return START_STICKY
            }
        }

        config = settings.load()
        startForegroundWithTypes(buildNotification("스카이 S1 대기 준비 중..."))

        ServiceStateHolder.update {
            it.copy(
                isRunning = true,
                statusText = "서비스 시작됨 (${config.triggerMode.label})"
            )
        }
        ServiceStateHolder.addLog("서비스 시작: 모드=${config.triggerMode.label}")

        val useVoice = config.triggerMode == TriggerMode.VOICE_KEYWORD ||
            config.triggerMode == TriggerMode.BOTH
        val useButton = config.triggerMode == TriggerMode.GLASSES_BUTTON ||
            config.triggerMode == TriggerMode.BOTH

        if (useButton) {
            setupMediaSession()
        } else {
            releaseMediaSession()
        }

        if (useVoice) {
            isListeningLoopActive = true
            if (config.autoRouteSco) {
                audioRouter.startBluetoothMicRouting(config.selectedDeviceAddress) { ok, msg ->
                    mainHandler.post {
                        ServiceStateHolder.update {
                            it.copy(scoConnected = ok, scoStatusText = msg)
                        }
                        ServiceStateHolder.addLog(msg)
                        if (isListeningLoopActive) {
                            updateNotification(if (ok) "스카이 S1 마이크로 음성 대기 중" else "스마트폰 마이크로 음성 대기 중")
                            startSpeechListeningOnce()
                        }
                    }
                }
            } else {
                startSpeechListeningOnce()
            }
        } else {
            isListeningLoopActive = false
            destroySpeechRecognizer()
            updateNotification("안경 터치 버튼 대기 중 (${if (config.requireDoubleTap) "더블탭" else "싱글탭"})")
            ServiceStateHolder.update {
                it.copy(statusText = "안경 터치 버튼 대기 중")
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        isDestroyed = true
        isListeningLoopActive = false
        mainHandler.removeCallbacksAndMessages(null)
        destroySpeechRecognizer()
        releaseMediaSession()
        audioRouter.stopBluetoothMicRouting()
        ServiceStateHolder.update {
            it.copy(
                isRunning = false,
                statusText = "중지됨",
                scoConnected = false,
                scoStatusText = "연결되지 않음"
            )
        }
        ServiceStateHolder.addLog("서비스가 중지되었습니다.")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundWithTypes(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun setupMediaSession() {
        if (mediaSession != null) return
        val session = MediaSession(this, "SkyS1GeminiMediaSession")
        session.setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                val event = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                if (event?.action == KeyEvent.ACTION_DOWN) {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_HEADSETHOOK,
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_MEDIA_PLAY,
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            handleGlassesButtonTap(event.keyCode)
                            return true
                        }
                    }
                }
                return super.onMediaButtonEvent(mediaButtonIntent)
            }
        })

        val state = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE
            )
            .setState(PlaybackState.STATE_PAUSED, 0L, 1.0f)
            .build()
        session.setPlaybackState(state)
        session.isActive = true
        mediaSession = session
        ServiceStateHolder.addLog(
            "안경 버튼 리스너 활성 (${if (config.requireDoubleTap) "더블탭" else "싱글탭"})"
        )
    }

    private fun handleGlassesButtonTap(keyCode: Int) {
        val now = System.currentTimeMillis()
        if (config.requireDoubleTap) {
            if (now - lastButtonTapMs in 80..650) {
                lastButtonTapMs = 0L
                triggerGemini("안경 터치 더블탭 (key=$keyCode)")
            } else {
                lastButtonTapMs = now
                ServiceStateHolder.addLog("안경 버튼 1회 탭 감지 (더블탭 대기 중)")
            }
        } else {
            triggerGemini("안경 터치 싱글탭 (key=$keyCode)")
        }
    }

    private fun releaseMediaSession() {
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
    }

    private fun startSpeechListeningOnce() {
        if (isDestroyed || !isListeningLoopActive) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            ServiceStateHolder.update {
                it.copy(statusText = "음성 인식 서비스를 사용할 수 없습니다.")
            }
            ServiceStateHolder.addLog("SpeechRecognizer 사용 불가 (Google 앱 확인 필요)")
            return
        }

        mainHandler.post {
            try {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                        setRecognitionListener(recognitionListener)
                    }
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(
                        RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                        1800L
                    )
                }
                speechRecognizer?.startListening(intent)
                ServiceStateHolder.update { it.copy(statusText = "호출 키워드 대기 중...") }
            } catch (e: Exception) {
                ServiceStateHolder.addLog("음성 인식 시작 실패: ${e.message}")
                scheduleRestart(1500L)
            }
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            val delay = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 350L
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1200L
                SpeechRecognizer.ERROR_AUDIO -> 1500L
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    ServiceStateHolder.addLog("마이크 권한이 부족하여 음성 대기를 중단합니다.")
                    isListeningLoopActive = false
                    return
                }
                else -> 1200L
            }
            scheduleRestart(delay)
        }

        override fun onResults(results: Bundle?) {
            val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            handleRecognizedTexts(texts)
            scheduleRestart(450L)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val texts = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            handleRecognizedTexts(texts)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun handleRecognizedTexts(texts: List<String>) {
        if (texts.isEmpty()) return
        val topText = texts.first()
        ServiceStateHolder.update { it.copy(lastHeardText = topText) }

        val keywords = config.parsedKeywords()
        val matched = texts.any { candidate ->
            val normalized = candidate.lowercase().replace(" ", "")
            keywords.any { kw -> normalized.contains(kw) }
        }
        if (matched) {
            triggerGemini("음성 키워드 감지: \"$topText\"")
        }
    }

    private fun triggerGemini(reason: String) {
        val now = System.currentTimeMillis()
        if (now - lastTriggerTimeMs < TRIGGER_COOLDOWN_MS) return
        lastTriggerTimeMs = now

        ServiceStateHolder.addLog("호출 트리거 → $reason")
        ServiceStateHolder.update { it.copy(statusText = "제미나이 호출 중...") }

        // Gemini가 안경 마이크를 점유할 수 있도록 먼저 Recognizer/SCO 해제
        val wasListening = isListeningLoopActive
        isListeningLoopActive = false
        mainHandler.removeCallbacks(restartRunnable)
        destroySpeechRecognizer()
        audioRouter.stopBluetoothMicRouting()

        val result = GeminiLauncher.launch(this)
        ServiceStateHolder.addLog("${result.method}: ${result.detail}")

        // 잠시 뒤 음성 대기 자동 복귀
        if (wasListening && !isDestroyed) {
            mainHandler.postDelayed({
                if (isDestroyed) return@postDelayed
                isListeningLoopActive = true
                if (config.autoRouteSco) {
                    audioRouter.startBluetoothMicRouting(config.selectedDeviceAddress) { ok, msg ->
                        mainHandler.post {
                            ServiceStateHolder.update {
                                it.copy(scoConnected = ok, scoStatusText = msg)
                            }
                            startSpeechListeningOnce()
                        }
                    }
                } else {
                    startSpeechListeningOnce()
                }
            }, RESUME_AFTER_LAUNCH_MS)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (!isDestroyed && isListeningLoopActive) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun destroySpeechRecognizer() {
        mainHandler.post {
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            }
            speechRecognizer = null
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, VoiceTriggerService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openPending)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "중지", stopPending)
            .build()
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    companion object {
        const val ACTION_START = "com.skys1.geminivoice.action.START"
        const val ACTION_STOP = "com.skys1.geminivoice.action.STOP"
        const val ACTION_TRIGGER_NOW = "com.skys1.geminivoice.action.TRIGGER_NOW"

        private const val CHANNEL_ID = "sky_s1_gemini_voice_channel"
        private const val NOTIFICATION_ID = 1001
        private const val TRIGGER_COOLDOWN_MS = 3000L
        private const val RESUME_AFTER_LAUNCH_MS = 6500L

        fun start(context: Context) {
            val intent = Intent(context, VoiceTriggerService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, VoiceTriggerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
