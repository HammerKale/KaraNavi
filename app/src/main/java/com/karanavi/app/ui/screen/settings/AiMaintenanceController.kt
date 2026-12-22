package com.karanavi.app.ui.screen.settings

import com.karanavi.app.data.repository.AiConfig
import com.karanavi.app.data.repository.AppPreferencesStore
import com.karanavi.app.data.repository.LibraryAiCleanManager
import com.karanavi.app.data.repository.ManualAiImportResult
import com.karanavi.app.data.repository.ManualLlmPromptSummary
import com.karanavi.app.domain.model.UserErrorFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 封装设置页 AI 接口测速、模型拉取、本地重洗与对话式 LLM Prompt 导出/回填状态机。
 */
class AiMaintenanceController(
    private val aiCleanManager: LibraryAiCleanManager,
    private val preferencesStore: AppPreferencesStore,
    private val scope: CoroutineScope
) {
    val aiConfig: StateFlow<AiConfig> = preferencesStore.aiConfig

    val presets = listOf(
        AiPreset("DeepSeek", "https://api.deepseek.com", "deepseek-chat"),
        AiPreset("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
        AiPreset("Kimi", "https://api.moonshot.cn/v1", "moonshot-v1-8k"),
        AiPreset("通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
        AiPreset("智谱GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash"),
        AiPreset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        AiPreset("自定义", "", "")
    )

    private val _testFeedback = MutableStateFlow<TestFeedback?>(null)
    val testFeedback: StateFlow<TestFeedback?> = _testFeedback.asStateFlow()

    private val _isTesting = MutableStateFlow(false)
    val isTesting: StateFlow<Boolean> = _isTesting.asStateFlow()

    private val _availableModels = MutableStateFlow<List<String>>(emptyList())
    val availableModels: StateFlow<List<String>> = _availableModels.asStateFlow()

    private val _isFetchingModels = MutableStateFlow(false)
    val isFetchingModels: StateFlow<Boolean> = _isFetchingModels.asStateFlow()

    private val _isRecleaning = MutableStateFlow(false)
    val isRecleaning: StateFlow<Boolean> = _isRecleaning.asStateFlow()

    private val _recleanStatusText = MutableStateFlow("")
    val recleanStatusText: StateFlow<String> = _recleanStatusText.asStateFlow()

    private val _recleanProgressCurrent = MutableStateFlow(0)
    val recleanProgressCurrent: StateFlow<Int> = _recleanProgressCurrent.asStateFlow()

    private val _recleanProgressTotal = MutableStateFlow(0)
    val recleanProgressTotal: StateFlow<Int> = _recleanProgressTotal.asStateFlow()

    private val _recleanFeedback = MutableStateFlow<TestFeedback?>(null)
    val recleanFeedback: StateFlow<TestFeedback?> = _recleanFeedback.asStateFlow()

    private val _promptSummary = MutableStateFlow<ManualLlmPromptSummary?>(null)
    val promptSummary: StateFlow<ManualLlmPromptSummary?> = _promptSummary.asStateFlow()

    private val _isPreparingPrompts = MutableStateFlow(false)
    val isPreparingPrompts: StateFlow<Boolean> = _isPreparingPrompts.asStateFlow()

    private val _manualAiFeedback = MutableStateFlow<TestFeedback?>(null)
    val manualAiFeedback: StateFlow<TestFeedback?> = _manualAiFeedback.asStateFlow()

    private val _isApplyingManualAi = MutableStateFlow(false)
    val isApplyingManualAi: StateFlow<Boolean> = _isApplyingManualAi.asStateFlow()

    private var recleanJob: Job? = null

    fun clearFeedback() {
        _testFeedback.value = null
        _recleanFeedback.value = null
        _manualAiFeedback.value = null
    }

    fun saveAiConfig(apiKey: String, baseUrl: String, model: String) {
        preferencesStore.updateAiConfig(apiKey, baseUrl, model)
    }

    fun testConnection(apiKey: String, baseUrl: String, model: String) {
        val trimmedKey = apiKey.trim()
        val trimmedUrl = baseUrl.trim()
        val trimmedModel = model.trim()
        if (trimmedKey.isBlank()) {
            _testFeedback.value = TestFeedback(isSuccess = false, message = "请先填写 API Key")
            return
        }
        if (!isValidHttpUrl(trimmedUrl)) {
            _testFeedback.value = TestFeedback(isSuccess = false, message = "Base URL 需以 http:// 或 https:// 开头")
            return
        }
        if (trimmedModel.isBlank()) {
            _testFeedback.value = TestFeedback(isSuccess = false, message = "请先填写或选择模型名称")
            return
        }
        saveAiConfig(trimmedKey, trimmedUrl, trimmedModel)

        scope.launch {
            _isTesting.value = true
            _testFeedback.value = null
            try {
                val result = aiCleanManager.testConnection(
                    baseUrl = trimmedUrl,
                    apiKey = trimmedKey,
                    model = trimmedModel
                )
                result.fold(
                    onSuccess = { latency ->
                        _testFeedback.value = TestFeedback(
                            isSuccess = true,
                            message = "连通成功，延迟 ${latency}ms（模型: $trimmedModel）"
                        )
                    },
                    onFailure = { error ->
                        _testFeedback.value = TestFeedback(
                            isSuccess = false,
                            message = "连通失败：${UserErrorFormatter.format(error, "请检查接口地址与密钥")}"
                        )
                    }
                )
            } finally {
                _isTesting.value = false
            }
        }
    }

    fun fetchModels(apiKey: String, baseUrl: String, model: String, onComplete: () -> Unit = {}) {
        val trimmedKey = apiKey.trim()
        val trimmedUrl = baseUrl.trim()
        if (trimmedKey.isBlank()) {
            _testFeedback.value = TestFeedback(isSuccess = false, message = "请先填写 API Key")
            return
        }
        if (!isValidHttpUrl(trimmedUrl)) {
            _testFeedback.value = TestFeedback(isSuccess = false, message = "Base URL 需以 http:// 或 https:// 开头")
            return
        }
        saveAiConfig(trimmedKey, trimmedUrl, model.trim())

        scope.launch {
            _isFetchingModels.value = true
            _testFeedback.value = null
            try {
                val result = aiCleanManager.fetchAvailableModels(
                    baseUrl = trimmedUrl,
                    apiKey = trimmedKey
                )
                result.fold(
                    onSuccess = { models ->
                        _availableModels.value = models
                        if (models.isNotEmpty()) {
                            _testFeedback.value = TestFeedback(
                                isSuccess = true,
                                message = "获取到 ${models.size} 个可用模型"
                            )
                            onComplete()
                        } else {
                            _testFeedback.value = TestFeedback(
                                isSuccess = false,
                                isWarning = true,
                                message = "服务商未返回模型列表，请手动输入模型名称"
                            )
                        }
                    },
                    onFailure = { error ->
                        _testFeedback.value = TestFeedback(
                            isSuccess = false,
                            message = "获取模型失败：${UserErrorFormatter.format(error, "请检查接口地址与密钥")}"
                        )
                    }
                )
            } finally {
                _isFetchingModels.value = false
            }
        }
    }

    fun recleanLocalLibrary(apiKey: String, baseUrl: String, model: String) {
        if (_isRecleaning.value) return
        val trimmedKey = apiKey.trim()
        val trimmedBaseUrl = baseUrl.trim()
        val trimmedModel = model.trim()
        saveAiConfig(trimmedKey, trimmedBaseUrl, trimmedModel)

        recleanJob = scope.launch {
            _isRecleaning.value = true
            _recleanProgressCurrent.value = 0
            _recleanProgressTotal.value = 0
            _recleanStatusText.value = "正在准备清洗..."
            _recleanFeedback.value = null
            val targetMediaId = preferencesStore.activeFolderId.value.takeIf { it > 0L }
            try {
                val result = aiCleanManager.recleanLocalLibrary(
                    targetMediaId = targetMediaId,
                    aiConfig = AiConfig(
                        apiKey = trimmedKey,
                        baseUrl = trimmedBaseUrl,
                        model = trimmedModel
                    ),
                    onProgress = { current, total, msg ->
                        _recleanProgressCurrent.value = current
                        _recleanProgressTotal.value = total
                        _recleanStatusText.value = msg
                    }
                )
                result.fold(
                    onSuccess = { res ->
                        if (res.updatedCount == 0) {
                            _recleanFeedback.value = TestFeedback(
                                isSuccess = true,
                                isWarning = true,
                                message = if (res.skippedManualCount > 0) {
                                    "没有需要重新清洗的曲目（已跳过 ${res.skippedManualCount} 首手动编辑条目）"
                                } else {
                                    "当前范围内暂无已同步的本地曲目"
                                }
                            )
                        } else {
                            val extras = buildList {
                                if (res.aiSuccessCount > 0) add("AI精洗 ${res.aiSuccessCount} 首")
                                if (res.catalogDirectHitCount > 0) add("曲库直出 ${res.catalogDirectHitCount} 首")
                                if (res.skippedManualCount > 0) add("跳过手动编辑 ${res.skippedManualCount} 首")
                            }
                            val extraText = if (extras.isNotEmpty()) "（${extras.joinToString("，")}）" else ""
                            val cleanAiErr = res.lastAiError?.let { UserErrorFormatter.formatMessage(it, "未返回有效结果") }
                            _recleanFeedback.value = when {
                                res.aiCalledCount > 0 && res.aiSuccessCount == 0 -> TestFeedback(
                                    isSuccess = true,
                                    isWarning = true,
                                    message = "已按本地规则重新清洗 ${res.updatedCount} 首（AI调用失败：${cleanAiErr ?: "未返回有效结果"}）$extraText"
                                )
                                res.aiCalledCount > 0 && cleanAiErr != null -> TestFeedback(
                                    isSuccess = true,
                                    isWarning = true,
                                    message = "重新清洗完成：共更新 ${res.updatedCount} 首$extraText，部分批次异常：$cleanAiErr"
                                )
                                else -> TestFeedback(
                                    isSuccess = true,
                                    message = "重新清洗完成：共更新 ${res.updatedCount} 首$extraText"
                                )
                            }
                        }
                    },
                    onFailure = { err ->
                        _recleanFeedback.value = TestFeedback(
                            isSuccess = false,
                            message = "重新清洗失败：${UserErrorFormatter.format(err, "请稍后重试")}"
                        )
                    }
                )
            } catch (ce: CancellationException) {
                _recleanFeedback.value = TestFeedback(
                    isSuccess = false,
                    isWarning = true,
                    message = "已取消重新清洗"
                )
                throw ce
            } finally {
                _isRecleaning.value = false
                _recleanStatusText.value = ""
                _recleanProgressCurrent.value = 0
                _recleanProgressTotal.value = 0
                recleanJob = null
            }
        }
    }

    fun cancelReclean() {
        recleanJob?.cancel()
    }

    fun loadManualLlmPrompts(
        includeCatalogDirectHits: Boolean = false,
        batchSize: Int = 200
    ) {
        if (_isPreparingPrompts.value) return
        scope.launch {
            _isPreparingPrompts.value = true
            try {
                val targetMediaId = preferencesStore.activeFolderId.value.takeIf { it > 0L }
                _promptSummary.value = aiCleanManager.prepareManualLlmPromptBatches(
                    targetMediaId = targetMediaId,
                    includeCatalogDirectHits = includeCatalogDirectHits,
                    batchSize = batchSize
                )
            } finally {
                _isPreparingPrompts.value = false
            }
        }
    }

    fun applyManualAiText(rawText: String, onApplied: () -> Unit = {}) {
        if (_isApplyingManualAi.value) return
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            _manualAiFeedback.value = TestFeedback(
                isSuccess = false,
                isWarning = true,
                message = "请先粘贴AI返回的JSON结果"
            )
            return
        }
        scope.launch {
            _isApplyingManualAi.value = true
            _manualAiFeedback.value = null
            try {
                val result = aiCleanManager.parseAndApplyManualAiText(trimmed)
                if (result.totalParsedCount == 0) {
                    _manualAiFeedback.value = TestFeedback(
                        isSuccess = false,
                        message = "未在文本中识别到有效的清洗结果（需包含 {\"items\": [...]} 或 [...] JSON）"
                    )
                    return@launch
                }
                _manualAiFeedback.value = formatManualAiResultFeedback(result)
                if (result.appliedCount > 0) {
                    onApplied()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _manualAiFeedback.value = TestFeedback(
                    isSuccess = false,
                    message = "回填失败：${UserErrorFormatter.format(e, "解析异常")}"
                )
            } finally {
                _isApplyingManualAi.value = false
            }
        }
    }

    private fun formatManualAiResultFeedback(result: ManualAiImportResult): TestFeedback {
        val extras = buildList {
            if (result.skippedManualCount > 0) add("跳过人工编辑 ${result.skippedManualCount} 首")
            if (result.unmatchedCount > 0) add("未匹配ID ${result.unmatchedCount} 条")
        }
        val extraText = if (extras.isNotEmpty()) "（${extras.joinToString("，")}）" else ""
        return if (result.appliedCount > 0) {
            TestFeedback(
                isSuccess = true,
                message = "已应用 ${result.appliedCount} 首清洗结果（共解析 ${result.totalParsedCount} 条）$extraText"
            )
        } else {
            TestFeedback(
                isSuccess = false,
                isWarning = true,
                message = "没有更新任何曲目（共解析 ${result.totalParsedCount} 条）$extraText"
            )
        }
    }

    companion object {
        fun isValidHttpUrl(url: String): Boolean {
            val trimmed = url.trim()
            return trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
        }
    }
}
