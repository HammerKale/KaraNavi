package com.karanavi.app.ui.common

import com.karanavi.app.data.repository.AiConfig

/**
 * 曲库后台同步调度抽象，隔离 UI / ViewModel 对 Android SyncService 与 Intent 的直接依赖。
 */
interface SyncScheduler {
    fun startSync(mediaId: Long, aiConfig: AiConfig = AiConfig())

    fun startSync(params: SyncRequestParams) {
        startSync(mediaId = params.mediaId, aiConfig = params.aiConfig)
    }

    fun startBatchSync(mediaIds: List<Long>, aiConfig: AiConfig = AiConfig())

    fun cancelSync() {}
}
