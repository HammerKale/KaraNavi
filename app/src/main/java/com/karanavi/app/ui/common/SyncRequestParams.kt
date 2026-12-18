package com.karanavi.app.ui.common

import com.karanavi.app.data.repository.AiConfig

data class SyncRequestParams(
    val mediaId: Long,
    val aiConfig: AiConfig
)
