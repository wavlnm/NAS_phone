package com.wavlnm.nas_phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/**
 * 音乐播放期间的前台服务：持有 CPU 和 WiFi 锁，切到后台或锁屏后继续播放不中断。
 * 播放开始由 Dart 侧调用 [start]，暂停/停止/销毁页面时调用 [stop]。
 */
class MusicPlaybackService : Service() {
	companion object {
		private const val CHANNEL_ID = "nas_music_playback"
		private const val NOTIFICATION_ID = 0x4E44
		private const val ACTION_START = "com.wavlnm.nas_phone.music.START"
		private const val EXTRA_TEXT = "text"

		fun start(context: Context, text: String) {
			val intent = Intent(context, MusicPlaybackService::class.java).apply {
				action = ACTION_START
				putExtra(EXTRA_TEXT, text)
			}
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
				context.startForegroundService(intent)
			} else {
				@Suppress("DEPRECATION")
				context.startService(intent)
			}
		}

		fun stop(context: Context) {
			context.stopService(Intent(context, MusicPlaybackService::class.java))
		}
	}

	private var wakeLock: PowerManager.WakeLock? = null
	private var wifiLock: WifiManager.WifiLock? = null

	override fun onBind(intent: Intent?): IBinder? = null

	override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
		val text = intent?.getStringExtra(EXTRA_TEXT) ?: "正在播放"
		ensureChannel()
		startForeground(NOTIFICATION_ID, buildNotification(text))
		acquireLocks()
		return START_NOT_STICKY
	}

	override fun onDestroy() {
		releaseLocks()
		@Suppress("DEPRECATION")
		stopForeground(true)
		super.onDestroy()
	}

	private fun ensureChannel() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
			return
		}
		val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
		if (manager.getNotificationChannel(CHANNEL_ID) != null) {
			return
		}
		val channel = NotificationChannel(
			CHANNEL_ID,
			"音乐播放",
			NotificationManager.IMPORTANCE_LOW
		).apply {
			description = "后台播放音乐时保持播放不中断"
			setShowBadge(false)
		}
		manager.createNotificationChannel(channel)
	}

	private fun buildNotification(text: String): Notification {
		val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
		val pendingIntent = launchIntent?.let {
			PendingIntent.getActivity(
				this,
				0,
				it,
				PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
			)
		}

		val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			Notification.Builder(this, CHANNEL_ID)
		} else {
			@Suppress("DEPRECATION")
			Notification.Builder(this)
		}

		return builder
			.setContentTitle("千私云 · 正在播放")
			.setContentText(text)
			.setSmallIcon(android.R.drawable.ic_media_play)
			.setOngoing(true)
			.setOnlyAlertOnce(true)
			.setShowWhen(false)
			.setContentIntent(pendingIntent)
			.build()
	}

	private fun acquireLocks() {
		if (wakeLock == null) {
			val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
			wakeLock = powerManager
				.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nas_phone:music")
				.apply {
					setReferenceCounted(false)
					acquire()
				}
		}

		if (wifiLock == null) {
			val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
			wifiLock = wifiManager
				?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "nas_phone:music")
				?.apply {
					setReferenceCounted(false)
					acquire()
				}
		}
	}

	private fun releaseLocks() {
		wakeLock?.let { if (it.isHeld) it.release() }
		wakeLock = null
		wifiLock?.let { if (it.isHeld) it.release() }
		wifiLock = null
	}
}
