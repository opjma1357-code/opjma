package com.skys1.geminivoice.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

object GeminiLauncher {

    private const val GEMINI_PACKAGE = "com.google.android.apps.bard"

    data class LaunchResult(
        val success: Boolean,
        val method: String,
        val detail: String
    )

    fun launch(context: Context): LaunchResult {
        vibrateConfirm(context)
        val pm = context.packageManager

        // 1차 시도: 기본 음성 명령 어시스턴트 호출 (사용자가 기본 어시스턴트를 Gemini로 지정한 경우 최적)
        val voiceCommandIntent = Intent(Intent.ACTION_VOICE_COMMAND).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (voiceCommandIntent.resolveActivity(pm) != null) {
            return try {
                context.startActivity(voiceCommandIntent)
                LaunchResult(true, "ACTION_VOICE_COMMAND", "시스템 기본 음성 어시스턴트(Gemini)를 호출했습니다.")
            } catch (e: Exception) {
                tryAssistFallback(context, e.message)
            }
        }

        return tryAssistFallback(context, "ACTION_VOICE_COMMAND 수신 앱 없음")
    }

    private fun tryAssistFallback(context: Context, prevReason: String?): LaunchResult {
        val pm = context.packageManager

        // 2차 시도: ACTION_ASSIST
        val assistIntent = Intent(Intent.ACTION_ASSIST).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (assistIntent.resolveActivity(pm) != null) {
            return try {
                context.startActivity(assistIntent)
                LaunchResult(true, "ACTION_ASSIST", "ACTION_ASSIST로 어시스턴트를 호출했습니다.")
            } catch (_: Exception) {
                tryDirectPackageFallback(context, prevReason)
            }
        }

        return tryDirectPackageFallback(context, prevReason)
    }

    private fun tryDirectPackageFallback(context: Context, prevReason: String?): LaunchResult {
        val pm = context.packageManager

        // 3차 시도: Google Gemini 공식 앱 패키지 직접 실행
        val geminiIntent = pm.getLaunchIntentForPackage(GEMINI_PACKAGE)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (geminiIntent != null) {
            return try {
                context.startActivity(geminiIntent)
                LaunchResult(true, "GEMINI_PACKAGE", "Gemini 앱을 직접 실행했습니다.")
            } catch (e: Exception) {
                LaunchResult(false, "ERROR", "Gemini 실행 실패: ${e.message ?: prevReason}")
            }
        }

        // 미설치 안내: Play 스토어로 이동 시도
        return try {
            val storeIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("market://details?id=$GEMINI_PACKAGE")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(storeIntent)
            LaunchResult(false, "NOT_INSTALLED", "Gemini 앱이 설치되지 않아 Play 스토어를 열었습니다.")
        } catch (_: Exception) {
            LaunchResult(false, "NOT_INSTALLED", "Gemini 앱 및 기본 음성 어시스턴트를 찾을 수 없습니다.")
        }
    }

    private fun vibrateConfirm(context: Context) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(
                VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } catch (_: Exception) {
            // 진동 미지원 환경 무시
        }
    }
}
