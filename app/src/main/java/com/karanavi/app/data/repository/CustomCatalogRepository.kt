package com.karanavi.app.data.repository

import android.content.Context
import com.karanavi.app.data.api.ApiClient
import com.karanavi.app.data.assets.AndroidIdolmasterCatalog
import com.karanavi.app.domain.classifier.IdolmasterCatalog
import com.karanavi.app.domain.model.CustomCatalogCsvPayload
import com.karanavi.app.domain.model.CustomCatalogInfo
import com.karanavi.app.domain.model.CustomCatalogTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * 本地自定义曲库 CSV 持久化与合并索引仓储：
 * 将用户导入的 CSV 保存在应用私有目录 `files/custom_catalogs/`，
 * 并在本地清洗/同步时与内置偶像大师曲库自动合并复用同一套识别规则。
 */
class CustomCatalogRepository(
    context: Context
) {
    private val appContext = context.applicationContext
    private val storageDir: File = File(appContext.filesDir, "custom_catalogs")
    private val indexFile: File = File(storageDir, "index.json")
    private val json = ApiClient.sharedJson
    private val lock = Any()

    private val _customCatalogs = MutableStateFlow<List<CustomCatalogInfo>>(readIndexFromDisk())
    val customCatalogs: StateFlow<List<CustomCatalogInfo>> = _customCatalogs.asStateFlow()

    private val _builtInSongCount = MutableStateFlow(0)
    val builtInSongCount: StateFlow<Int> = _builtInSongCount.asStateFlow()

    fun getMergedCatalog(): IdolmasterCatalog? {
        val payloads = loadCustomPayloads()
        val catalog = AndroidIdolmasterCatalog.getOrLoad(appContext, payloads)
        if (catalog != null && _builtInSongCount.value != catalog.builtInEntryCount) {
            _builtInSongCount.value = catalog.builtInEntryCount
        }
        return catalog
    }

    suspend fun ensureBuiltInCountLoaded() = withContext(Dispatchers.IO) {
        if (_builtInSongCount.value <= 0) {
            getMergedCatalog()
        }
    }

    suspend fun importCsvBytes(
        displayName: String,
        rawBytes: ByteArray
    ): Result<CustomCatalogInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val csvText = decodeCsvBytes(rawBytes)
            val summary = IdolmasterCatalog.parseCustomCsvSummary(csvText)
            require(summary.songCount > 0) {
                "未在 CSV 中解析到有效曲目，请检查首列是否为曲名（至少需包含 1 首非空曲目）"
            }

            val cleanName = displayName.trim().ifBlank { "自定义曲库.csv" }
            val id = UUID.randomUUID().toString().replace("-", "").take(12)
            val info = CustomCatalogInfo(
                id = id,
                displayName = cleanName,
                songCount = summary.songCount,
                importedAtMillis = System.currentTimeMillis()
            )

            synchronized(lock) {
                if (!storageDir.exists()) storageDir.mkdirs()
                File(storageDir, "$id.csv").writeText(csvText, StandardCharsets.UTF_8)
                val updated = listOf(info) + readIndexFromDisk().filterNot { it.id == id }
                writeIndexToDisk(updated)
                _customCatalogs.value = updated
                AndroidIdolmasterCatalog.invalidate()
            }
            info
        }
    }

    suspend fun deleteCatalog(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            synchronized(lock) {
                File(storageDir, "$id.csv").delete()
                val updated = readIndexFromDisk().filterNot { it.id == id }
                writeIndexToDisk(updated)
                _customCatalogs.value = updated
                AndroidIdolmasterCatalog.invalidate()
            }
        }
    }

    fun getTemplateCsvWithBom(): String = "\uFEFF" + CustomCatalogTemplate.SAMPLE_CSV_CONTENT

    private fun loadCustomPayloads(): List<CustomCatalogCsvPayload> = synchronized(lock) {
        val entries = readIndexFromDisk()
        entries.mapNotNull { info ->
            val file = File(storageDir, "${info.id}.csv")
            if (!file.isFile) return@mapNotNull null
            runCatching {
                CustomCatalogCsvPayload(
                    id = info.id,
                    displayName = info.displayName,
                    csvContent = file.readText(StandardCharsets.UTF_8)
                )
            }.getOrNull()
        }
    }

    private fun readIndexFromDisk(): List<CustomCatalogInfo> {
        if (!indexFile.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(
                ListSerializer(CustomCatalogInfo.serializer()),
                indexFile.readText(StandardCharsets.UTF_8)
            )
        }.getOrDefault(emptyList())
    }

    private fun writeIndexToDisk(items: List<CustomCatalogInfo>) {
        if (!storageDir.exists()) storageDir.mkdirs()
        indexFile.writeText(
            json.encodeToString(ListSerializer(CustomCatalogInfo.serializer()), items),
            StandardCharsets.UTF_8
        )
    }

    companion object {
        /**
         * 兼容 UTF-8（含/不含 BOM）与中文 Excel 默认导出的 GB18030/GBK 编码 CSV
         */
        fun decodeCsvBytes(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            // UTF-8 BOM 优先按 UTF-8 解码
            if (bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte()
            ) {
                return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
            }
            return try {
                StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            } catch (_: Exception) {
                val gb = runCatching { Charset.forName("GB18030") }.getOrDefault(StandardCharsets.UTF_8)
                String(bytes, gb)
            }
        }
    }
}
