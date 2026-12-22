package com.karanavi.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.karanavi.app.KaraNaviApp
import com.karanavi.app.MainActivity
import com.karanavi.app.data.repository.AiConfig
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.data.repository.LibrarySyncOrchestrator
import com.karanavi.app.data.repository.SyncStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class SyncService : Service() {
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var activeTaskJob: Job? = null
    private lateinit var syncOrchestrator: LibrarySyncOrchestrator
    private lateinit var preferencesStore: AppPreferencesStore
    private lateinit var syncStateHolder: SyncStateHolder
    private lateinit var notificationManager: NotificationManager

    companion object {
        private const val TAG = "KaraNaviSync"
        private const val CHANNEL_ID = "sync_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_CANCEL_SYNC = "com.karanavi.app.action.CANCEL_SYNC"
        private const val EXTRA_MEDIA_ID = "extra_media_id"
        private const val EXTRA_MEDIA_IDS = "extra_media_ids"
        private const val EXTRA_API_KEY = "extra_api_key"
        private const val EXTRA_BASE_URL = "extra_base_url"
        private const val EXTRA_MODEL = "extra_model"

        fun startSync(
            context: Context,
            mediaId: Long,
            apiKey: String = "",
            baseUrl: String = AppPreferencesStore.DEFAULT_AI_BASE_URL,
            model: String = AppPreferencesStore.DEFAULT_AI_MODEL
        ) {
            val intent = Intent(context, SyncService::class.java).apply {
                putExtra(EXTRA_MEDIA_ID, mediaId)
                putExtra(EXTRA_API_KEY, apiKey)
                putExtra(EXTRA_BASE_URL, baseUrl)
                putExtra(EXTRA_MODEL, model)
            }
            launchServiceSafely(context, intent)
        }

        fun startBatchSync(
            context: Context,
            mediaIds: List<Long>,
            apiKey: String = "",
            baseUrl: String = AppPreferencesStore.DEFAULT_AI_BASE_URL,
            model: String = AppPreferencesStore.DEFAULT_AI_MODEL
        ) {
            val validIds = mediaIds.filter { it > 0L }.distinct()
            if (validIds.isEmpty()) return
            if (validIds.size == 1) {
                startSync(context, validIds.first(), apiKey, baseUrl, model)
                return
            }
            val intent = Intent(context, SyncService::class.java).apply {
                putExtra(EXTRA_MEDIA_IDS, validIds.toLongArray())
                putExtra(EXTRA_API_KEY, apiKey)
                putExtra(EXTRA_BASE_URL, baseUrl)
                putExtra(EXTRA_MODEL, model)
            }
            launchServiceSafely(context, intent)
        }

        fun cancelSync(context: Context) {
            val app = context.applicationContext as? KaraNaviApp
            app?.container?.syncOrchestrator?.cancelActiveSync()
            runCatching {
                context.stopService(Intent(context, SyncService::class.java))
            }
        }

        private fun launchServiceSafely(context: Context, intent: Intent) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start foreground SyncService: ${e.message}", e)
                val app = context.applicationContext as? KaraNaviApp
                app?.container?.syncStateHolder?.setState(
                    com.karanavi.app.data.repository.SyncState(
                        isSyncing = false,
                        error = "无法在后台启动同步服务，请保持应用在前台重试"
                    )
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()

        val container = (application as KaraNaviApp).container
        syncOrchestrator = container.syncOrchestrator
        preferencesStore = container.preferencesStore
        syncStateHolder = container.syncStateHolder

        startForeground(NOTIFICATION_ID, buildNotification("正在准备同步曲库...", 0, 0))

        var sawSyncing = false
        var lastNotifyMs = 0L
        serviceScope.launch {
            syncStateHolder.syncState.collectLatest { state ->
                if (state.isSyncing) {
                    sawSyncing = true
                    val now = SystemClock.elapsedRealtime()
                    val isTerminalProgress = state.total > 0 && state.current >= state.total
                    if (now - lastNotifyMs >= 300L || isTerminalProgress) {
                        lastNotifyMs = now
                        val notif = buildNotification(state.message, state.current, state.total)
                        notificationManager.notify(NOTIFICATION_ID, notif)
                    }
                } else if (sawSyncing) {
                    stopForegroundAndSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL_SYNC) {
            syncOrchestrator.cancelActiveSync()
            activeTaskJob?.cancel()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        val batchIds = intent?.getLongArrayExtra(EXTRA_MEDIA_IDS)
            ?.filter { it > 0L }
            ?.distinct()
            .orEmpty()

        val savedAi = preferencesStore.aiConfig.value
        val apiKey = (intent?.getStringExtra(EXTRA_API_KEY) ?: "").ifBlank { savedAi.apiKey }
        val baseUrl = (intent?.getStringExtra(EXTRA_BASE_URL) ?: "").ifBlank { savedAi.baseUrl }
        val model = (intent?.getStringExtra(EXTRA_MODEL) ?: "").ifBlank { savedAi.model }
        val aiConfig = AiConfig(apiKey = apiKey, baseUrl = baseUrl, model = model)

        if (batchIds.size >= 2) {
            Log.d(TAG, "SyncService started batch: count=${batchIds.size}, ids=$batchIds")
            activeTaskJob = serviceScope.launch {
                val started = syncOrchestrator.syncFavoriteBatch(mediaIds = batchIds, aiConfig = aiConfig)
                if (!started && !syncStateHolder.syncState.value.isSyncing) {
                    stopForegroundAndSelf()
                }
            }
            return START_NOT_STICKY
        }

        val mediaId = batchIds.firstOrNull()
            ?: intent?.getLongExtra(EXTRA_MEDIA_ID, 0L)?.takeIf { it > 0L }
            ?: preferencesStore.activeFolderId.value.takeIf { it > 0L }
            ?: FolderRepository.parseMediaId(preferencesStore.mediaInput.value)
        if (mediaId == null) {
            Log.w(TAG, "SyncService aborted: no valid mediaId configured")
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        Log.d(TAG, "SyncService started: mediaId=$mediaId, hasApiKey=${apiKey.isNotBlank()}, baseUrl=$baseUrl, model=$model")

        activeTaskJob = serviceScope.launch {
            val started = syncOrchestrator.syncFavorites(
                mediaId = mediaId,
                aiConfig = aiConfig
            )
            if (!started && !syncStateHolder.syncState.value.isSyncing) {
                stopForegroundAndSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "SyncService dataSync FGS timeout reached (startId=$startId)")
        syncOrchestrator.cancelActiveSync()
        activeTaskJob?.cancel()
        stopForegroundAndSelf()
    }

    override fun onDestroy() {
        activeTaskJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopForegroundAndSelf() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun buildNotification(message: String, current: Int, total: Int): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, SyncService::class.java).apply {
            action = ACTION_CANCEL_SYNC
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("KaraNavi 曲库同步中")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "取消同步", cancelPendingIntent)

        if (total > 0) {
            builder.setProgress(total, current, false)
        } else {
            builder.setProgress(0, 0, true)
        }

        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "曲库同步",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Bilibili卡拉OK曲库后台同步通知"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
