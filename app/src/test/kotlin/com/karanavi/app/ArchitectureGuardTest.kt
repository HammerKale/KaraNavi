package com.karanavi.app

import com.karanavi.app.data.api.BiliSessionStore
import com.karanavi.app.data.repository.RemoteFavDealResult
import com.karanavi.app.data.repository.SyncState
import com.karanavi.app.data.repository.SyncStateHolder
import com.karanavi.app.domain.model.VideoPageInfo
import com.karanavi.app.domain.sync.AiSongCleanerGateway
import com.karanavi.app.domain.sync.CleanedSongResult
import com.karanavi.app.domain.sync.FavoriteRemoteGateway
import com.karanavi.app.domain.sync.RemoteFavoritePage
import com.karanavi.app.domain.sync.RemoteFolderInfo
import com.karanavi.app.domain.sync.RemoteMediaItem
import com.karanavi.app.domain.sync.RemoteVideoDetailBundle
import com.karanavi.app.domain.sync.SongCleanInput
import com.karanavi.app.domain.sync.SyncAiConfig
import com.karanavi.app.domain.sync.SyncPipeline
import com.karanavi.app.ui.common.SongActionDelegate
import com.karanavi.app.ui.common.TabChromeController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 架构红线守卫测试（JVM 单测直接执行，纳入 CI）：
 * 防止循环依赖、跨页面互引、全局可变隐式状态与新增跨层越级依赖回潮。
 */
class ArchitectureGuardTest {

    private data class SourceFile(
        val relativePath: String,
        val packageName: String,
        val imports: List<String>,
        val content: String
    )

    private fun resolveMainSourceRoot(): File {
        val candidates = listOf(
            File("src/main/java/com/karanavi/app"),
            File("app/src/main/java/com/karanavi/app")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("无法定位源码目录，当前工作目录：${File(".").absolutePath}")
    }

    private fun loadSourceFiles(): List<SourceFile> {
        val root = resolveMainSourceRoot()
        return root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { file ->
                val text = file.readText()
                val lines = text.lines()
                val pkg = lines.firstOrNull { it.startsWith("package ") }
                    ?.removePrefix("package ")
                    ?.trim()
                    .orEmpty()
                val imports = lines.asSequence()
                    .map { it.trim() }
                    .filter { it.startsWith("import ") }
                    .map { it.removePrefix("import ").substringBefore(" as ").trim() }
                    .toList()
                val rel = file.relativeTo(root).invariantSeparatorsPath
                SourceFile(rel, pkg, imports, text)
            }
            .sortedBy { it.relativePath }
            .toList()
    }

    @Test
    fun repositoryAndCastMustNotDependOnEachOther() {
        val files = loadSourceFiles()
        val violations = mutableListOf<String>()

        for (file in files) {
            if (file.packageName.startsWith("com.karanavi.app.data.repository")) {
                file.imports
                    .filter { it.startsWith("com.karanavi.app.cast.") }
                    .forEach { violations += "${file.relativePath} 不允许依赖 $it" }
            }
            if (file.packageName.startsWith("com.karanavi.app.cast")) {
                file.imports
                    .filter { it.startsWith("com.karanavi.app.data.repository.") }
                    .forEach { violations += "${file.relativePath} 不允许依赖 $it" }
            }
        }

        assertTrue(
            "检测到 data.repository 与 cast 之间的禁区依赖：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun siblingFeatureScreensMustNotImportEachOther() {
        val files = loadSourceFiles()
        val screenPrefix = "com.karanavi.app.ui.screen."
        val violations = mutableListOf<String>()

        for (file in files) {
            if (!file.packageName.startsWith(screenPrefix)) continue
            val ownFeature = file.packageName.removePrefix(screenPrefix).substringBefore('.')
            for (imp in file.imports) {
                if (!imp.startsWith(screenPrefix)) continue
                val targetFeature = imp.removePrefix(screenPrefix).substringBefore('.')
                if (targetFeature != ownFeature) {
                    violations += "${file.relativePath} ($ownFeature) 不允许跨屏依赖 $imp"
                }
            }
        }

        assertTrue(
            "检测到同级 Screen 包之间存在跨屏耦合（共享代码应下沉至 ui.common 或 domain.model）：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun uiLayerMustNotDirectlyDependOnAndroidService() {
        val files = loadSourceFiles()
        val violations = mutableListOf<String>()

        for (file in files) {
            if (!file.packageName.startsWith("com.karanavi.app.ui")) continue
            file.imports
                .filter { it.startsWith("com.karanavi.app.service.") }
                .forEach { violations += "${file.relativePath} 不允许直接依赖 $it，请使用 SyncScheduler" }
        }

        assertTrue(
            "检测到 UI 层直接依赖 service 包：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun removedGlobalMutableSingletonsMustNotReappear() {
        val files = loadSourceFiles()
        val forbiddenPatterns = listOf(
            "ApiClient.cookieHeader",
            "ApiClient.buvid3Header",
            "ApiClient.enableHttpLogging",
            "ApiClient.bilibiliApi",
            "BiliPlayerLauncher.castManager",
            "BiliPlayerLauncher.castManagerProvider",
            "FavoriteRepository.globalSyncState"
        )
        val violations = mutableListOf<String>()

        for (file in files) {
            for (pattern in forbiddenPatterns) {
                if (file.content.contains(pattern)) {
                    violations += "${file.relativePath} 重新引入了已废弃全局状态：$pattern"
                }
            }
        }

        assertTrue(
            "检测到已拆除的全局可变状态或服务定位器回潮：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun domainLayerMustBePureKotlinWithoutDataOrAndroidDependencies() {
        val files = loadSourceFiles()
        val violations = mutableListOf<String>()

        for (file in files) {
            if (!file.packageName.startsWith("com.karanavi.app.domain")) continue
            file.imports
                .filter {
                    it.startsWith("com.karanavi.app.data.") ||
                        it.startsWith("com.karanavi.app.ui.") ||
                        it.startsWith("com.karanavi.app.cast.") ||
                        it.startsWith("com.karanavi.app.service.") ||
                        it.startsWith("android.") ||
                        it.startsWith("androidx.")
                }
                .forEach { violations += "${file.relativePath} 包含违规依赖：$it" }
        }

        assertTrue(
            "检测到 domain 层存在对外层或 Android 平台的违规依赖：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun uiLayerMustNotImportNetworkOrAiClients() {
        val forbiddenClients = setOf(
            "com.karanavi.app.data.api.ApiClient",
            "com.karanavi.app.data.api.BilibiliApi",
            "com.karanavi.app.data.api.BiliPassportClient",
            "com.karanavi.app.data.api.BiliPlayUrlResolver",
            "com.karanavi.app.data.api.BiliSearchClient",
            "com.karanavi.app.data.api.BiliSessionStore",
            "com.karanavi.app.data.api.ai.AiBatchCleaner",
            "com.karanavi.app.data.api.ai.OpenAiCompatibleClient"
        )
        val files = loadSourceFiles()
        val violations = mutableListOf<String>()

        for (file in files) {
            if (!file.packageName.startsWith("com.karanavi.app.ui")) continue
            file.imports
                .filter { it in forbiddenClients }
                .forEach { violations += "${file.relativePath} 不允许直接调用底层客户端：$it" }
        }

        assertTrue(
            "检测到 UI 层绕过仓储直连网络/AI 客户端：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun appPreferencesStoreMustStayPureLocalStorage() {
        val prefsFile = loadSourceFiles().firstOrNull {
            it.relativePath == "data/repository/AppPreferencesStore.kt"
        } ?: error("未找到 AppPreferencesStore.kt")

        val apiImports = prefsFile.imports.filter { it.startsWith("com.karanavi.app.data.api.") }
        assertTrue(
            "AppPreferencesStore 不允许耦合网络层依赖：\n${apiImports.joinToString("\n")}",
            apiImports.isEmpty()
        )
    }

    @Test
    fun uiLayerMustNotDependOnDataApiPackage() {
        val files = loadSourceFiles()
        val violations = mutableListOf<String>()

        for (file in files) {
            if (!file.packageName.startsWith("com.karanavi.app.ui")) continue
            file.imports
                .filter { it.startsWith("com.karanavi.app.data.api.") }
                .forEach { violations += "${file.relativePath} 不允许直接依赖网络层：$it" }
        }

        assertTrue(
            "检测到 UI 层直接依赖 data.api（应通过 domain.model / domain.sync 或 repository 暴露）：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun mainScreenMustNotSubscribeToChildViewModelDetailState() {
        val mainScreenFile = loadSourceFiles().firstOrNull {
            it.relativePath == "ui/MainScreen.kt"
        } ?: error("未找到 MainScreen.kt")

        val forbiddenChildBindings = listOf(
            "isSelectionMode",
            "selectedCategory",
            "selectedArtistKey",
            "viewingUncategorized",
            "selectedPlaylistId"
        )
        val violations = forbiddenChildBindings.filter { mainScreenFile.content.contains(it) }

        assertTrue(
            "MainScreen 壳层不允许直接订阅子页 ViewModel 私有状态（请通过 TabChromeController 上报）：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun networkAndAiClientsMustBeInjectableClassesNotSingletons() {
        val targetClients = mapOf(
            "data/api/AppUpdateChecker.kt" to listOf("AppUpdateChecker"),
            "data/api/BiliPlayUrlResolver.kt" to listOf("BiliPassportClient", "BiliPlayUrlResolver"),
            "data/api/BiliSearchClient.kt" to listOf("BiliSearchClient"),
            "data/api/ai/OpenAiCompatibleClient.kt" to listOf("OpenAiCompatibleClient"),
            "data/api/ai/AiBatchCleaner.kt" to listOf("AiBatchCleaner")
        )
        val filesByPath = loadSourceFiles().associateBy { it.relativePath }
        val violations = mutableListOf<String>()

        for ((path, classNames) in targetClients) {
            val file = filesByPath[path] ?: error("未找到 $path")
            for (name in classNames) {
                val singletonRegex = Regex("""\bobject\s+$name\b""")
                val classRegex = Regex("""\bclass\s+$name\b""")
                if (singletonRegex.containsMatchIn(file.content) || !classRegex.containsMatchIn(file.content)) {
                    violations += "$path 中的 $name 必须为可注入 class 而非全局 object 单例"
                }
            }
        }

        assertTrue(
            "检测到网络/AI 客户端退化为全局 object 单例：\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun syncPipeline_worksWithInjectedFakeGatewaysInPureJvmUnitTest() = runBlocking {
        val fakeGateway = object : FavoriteRemoteGateway {
            override suspend fun fetchFavoritePage(mediaId: Long, pageNum: Int, pageSize: Int): RemoteFavoritePage {
                return RemoteFavoritePage(
                    info = RemoteFolderInfo(id = mediaId, title = "测试歌单", mediaCount = 1),
                    medias = listOf(
                        RemoteMediaItem(
                            id = 9001L,
                            title = "【KTV】测试歌曲 - 测试歌手",
                            bvid = "BV1Fake001",
                            page = 1,
                            duration = 210
                        )
                    ),
                    hasMore = false
                )
            }

            override suspend fun fetchVideoDetailBundle(bvid: String): RemoteVideoDetailBundle? = null
            override suspend fun fetchVideoPages(bvid: String): List<VideoPageInfo> = emptyList()
            override suspend fun fetchVideoTags(aid: Long): List<String> = listOf("日语", "卡拉OK")
        }

        val fakeAiCleaner = object : AiSongCleanerGateway {
            override suspend fun cleanBatch(
                config: SyncAiConfig,
                items: List<SongCleanInput>,
                logger: (String) -> Unit
            ): Map<Long, CleanedSongResult> {
                return items.associate { item ->
                    item.id to CleanedSongResult(
                        id = item.id,
                        song = "AI清洗歌名",
                        artist = "AI清洗歌手",
                        ip = "测试企划",
                        lang = "日语"
                    )
                }
            }
        }

        val fetched = SyncPipeline.fetchRawFavoriteVideos(gateway = fakeGateway, mediaId = 777L)
        assertEquals(1, fetched.size)
        assertEquals(listOf("日语", "卡拉OK"), fetched.first().tags)

        val result = SyncPipeline.processFetchedVideos(
            mediaId = 777L,
            fetchedVideos = fetched,
            catalog = null,
            aiConfig = SyncAiConfig(apiKey = "test-key", baseUrl = "https://example.com", model = "test-model"),
            aiCleaner = fakeAiCleaner
        )
        assertEquals(1, result.aiSuccessCount)
        assertEquals("AI清洗歌名", result.bundle.songs.single().cleanSongName)
        assertEquals("AI清洗歌手", result.bundle.songs.single().cleanArtist)
        assertEquals(listOf(listOf("测试企划")), result.bundle.songs.single().ipPaths)
    }

    @Test
    fun tabChromeControllerAndSongActionDelegate_behaveDeterministically() {
        val chrome = TabChromeController()
        assertFalse(chrome.isBottomBarSuppressed)
        assertEquals(0, chrome.showBottomBarSignal)

        chrome.setBottomBarSuppressed(true)
        assertTrue(chrome.isBottomBarSuppressed)
        chrome.setBottomBarSuppressed(false)
        assertFalse(chrome.isBottomBarSuppressed)

        val listState = androidx.compose.foundation.lazy.LazyListState()
        chrome.reportActiveListState(listState, resetBottomBar = true)
        assertEquals(listState, chrome.activeListState)
        assertEquals(1, chrome.showBottomBarSignal)

        val dealMsg = SongActionDelegate.formatRemoteDealSuffix(
            RemoteFavDealResult(succeededCount = 2, skippedMultiPartCount = 1)
        )
        assertTrue(dealMsg.contains("2 个视频"))
        assertTrue(dealMsg.contains("1 个多P视频"))
    }

    @Test
    fun biliSessionStoreAndSyncStateHolder_behaveDeterministically() {
        val session = BiliSessionStore()
        assertFalse(session.isLoggedIn)
        assertEquals("", session.effectiveCookieHeader())

        session.updateBuvid3("BUVID_TEST")
        assertEquals("buvid3=BUVID_TEST", session.effectiveCookieHeader())

        session.updateCookie("SESSDATA=abc; bili_jct=xyz")
        assertTrue(session.isLoggedIn)
        assertEquals("SESSDATA=abc; bili_jct=xyz; buvid3=BUVID_TEST", session.effectiveCookieHeader())

        session.updateCookie("SESSDATA=abc; buvid3=EXISTING")
        assertEquals("SESSDATA=abc; buvid3=EXISTING", session.effectiveCookieHeader())

        val holder = SyncStateHolder()
        assertTrue(holder.tryAcquireSyncLock())
        assertFalse(holder.tryAcquireSyncLock())
        holder.setState(SyncState(isSyncing = true, current = 1, total = 3, message = "syncing"))
        holder.clearFeedback()
        assertTrue(holder.syncState.value.isSyncing)

        holder.setState(SyncState(isSyncing = false, message = "done"))
        holder.releaseSyncLock()
        assertTrue(holder.tryAcquireSyncLock())
        holder.releaseSyncLock()
        holder.clearFeedback()
        assertEquals("", holder.syncState.value.message)
    }
}
