package com.karanavi.app.service

import android.content.Context
import com.karanavi.app.data.repository.AiConfig
import com.karanavi.app.ui.common.SyncScheduler

/**
 * 基于 Android 前台服务 SyncService 的同步调度实现。
 */
class AndroidSyncScheduler(
    private val appContext: Context
) : SyncScheduler {
    override fun startSync(mediaId: Long, aiConfig: AiConfig) {
        SyncService.startSync(
            context = appContext,
            mediaId = mediaId,
            apiKey = aiConfig.apiKey,
            baseUrl = aiConfig.baseUrl,
            model = aiConfig.model
        )
    }

    override fun startBatchSync(mediaIds: List<Long>, aiConfig: AiConfig) {
        SyncService.startBatchSync(
            context = appContext,
            mediaIds = mediaIds,
            apiKey = aiConfig.apiKey,
            baseUrl = aiConfig.baseUrl,
            model = aiConfig.model
        )
    }

    override fun cancelSync() {
        SyncService.cancelSync(appContext)
    }
}
