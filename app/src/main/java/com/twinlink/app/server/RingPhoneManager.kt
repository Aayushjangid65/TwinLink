package com.twinlink.app.server

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.twinlink.app.data.repository.TwinLinkRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RingPhoneManager(
    private val context: Context,
    private val repository: TwinLinkRepository
) {
    private var mediaPlayer: MediaPlayer? = null
    private var previousAlarmVolume: Int? = null
    private var strobeJob: Job? = null
    private var torchCameraId: String? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isRinging: Boolean = false
        private set

    @Synchronized
    fun startRinging(flashAndVibrate: Boolean = true): Pair<Boolean, String> {
        if (isRinging) return true to "A30s is already ringing."

        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            previousAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)

            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, alarmUri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = player
            isRinging = true

            if (flashAndVibrate) {
                startVibration()
                startFlashlightStrobe()
            }

            val suffix = if (flashAndVibrate) " with flashlight strobe & vibration." else "."
            true to "Ringing A30s at maximum alarm volume$suffix"
        } catch (e: Throwable) {
            isRinging = false
            false to (e.localizedMessage ?: "Failed to ring A30s.")
        }
    }

    private fun startFlashlightStrobe() {
        strobeJob?.cancel()
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val rearCamId = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            }
        }.getOrNull() ?: return

        torchCameraId = rearCamId
        strobeJob = scope.launch {
            var torchOn = false
            while (isActive && isRinging) {
                torchOn = !torchOn
                runCatching { cm.setTorchMode(rearCamId, torchOn) }
                delay(350L)
            }
            runCatching { cm.setTorchMode(rearCamId, false) }
        }
    }

    private fun startVibration() {
        val pattern = longArrayOf(0L, 400L, 300L)
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, 0)
            }
        }
    }

    private fun stopFlashlightAndVibration() {
        strobeJob?.cancel()
        strobeJob = null
        torchCameraId?.let { camId ->
            runCatching {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                cm?.setTorchMode(camId, false)
            }
        }
        torchCameraId = null
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.cancel()
        }
    }

    @Synchronized
    suspend fun stopRinging(): Pair<Boolean, String> {
        return try {
            isRinging = false
            stopFlashlightAndVibration()

            mediaPlayer?.let { player ->
                if (player.isPlaying) player.stop()
                player.release()
            }
            mediaPlayer = null

            previousAlarmVolume?.let { prev ->
                val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0)
            }
            previousAlarmVolume = null
            repository.updateRingingState(false)
            true to "Stopped ringing & flashlight strobe on A30s."
        } catch (e: Throwable) {
            isRinging = false
            stopFlashlightAndVibration()
            false to (e.localizedMessage ?: "Failed to stop ringtone.")
        }
    }
}
