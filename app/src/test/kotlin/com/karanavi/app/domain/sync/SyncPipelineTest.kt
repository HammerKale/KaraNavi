package com.karanavi.app.domain.sync

import com.karanavi.app.data.api.BiliPassportClient
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.data.api.ai.AiBatchCleaner
import com.karanavi.app.data.api.ai.AiCleanedSong
import com.karanavi.app.data.api.ai.SongToClean
import com.karanavi.app.data.api.model.FavResourceListData
import com.karanavi.app.data.api.model.PlayDurlItem
import com.karanavi.app.data.api.model.PlayUrlData
import com.karanavi.app.data.api.model.QrCodePollData
import com.karanavi.app.domain.classifier.ArtistExtractor
import com.karanavi.app.domain.classifier.IdolmasterCatalog
import com.karanavi.app.domain.classifier.IpClassifier
import com.karanavi.app.domain.classifier.LanguageClassifier
import com.karanavi.app.domain.dedup.DuplicateGroupAssigner
import com.karanavi.app.domain.dedup.DuplicateKeyItem
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.domain.model.VideoPageInfo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class SyncPipelineTest {

    private fun buildSampleCatalog(): IdolmasterCatalog {
        val songsCsv = """
            曲名,歌手,企划
            お願い！シンデレラ,渋谷凛/島村卯月,偶像大师 灰姑娘女孩
            Star!!,CINDERELLA PROJECT,偶像大师 灰姑娘女孩
        """.trimIndent()
        val cvCsv = """
            角色名,声优名
            渋谷凛,福原綾香
            島村卯月,大橋彩香
        """.trimIndent()
        return IdolmasterCatalog.loadFromStreams(
            songsStream = ByteArrayInputStream(songsCsv.toByteArray(Charsets.UTF_8)),
            cvStream = ByteArrayInputStream(cvCsv.toByteArray(Charsets.UTF_8))
        )
    }

    private val testJson = Json { ignoreUnknownKeys = true }

    @Test
    fun `processFetchedVideos skips AI on catalog direct hit, locks song and ip on cover, and formats trace report`() = runBlocking {
        val catalog = buildSampleCatalog()

        val directVideo = FetchedVideoData(
            media = RemoteMediaItem(
                id = 1001L,
                title = "【デレステ】お願い！シンデレラ 高音质伴奏",
                bvid = "BV1Direct001",
                upper = RemoteUpperInfo(mid = 1L, name = "Tester"),
                duration = 240,
                page = 1
            ),
            pages = listOf(VideoPageInfo(cid = 10L, page = 1, part = "お願い！シンデレラ", duration = 240)),
            tags = listOf("偶像大师", "灰姑娘女孩")
        )

        val coverVideo = FetchedVideoData(
            media = RemoteMediaItem(
                id = 1002L,
                title = "【翻唱】Star!! - 初音ミク cover",
                bvid = "BV1Cover002",
                upper = RemoteUpperInfo(mid = 2L, name = "SingerUP"),
                duration = 250,
                page = 1
            ),
            pages = listOf(VideoPageInfo(cid = 20L, page = 1, part = "Star!! cover", duration = 250)),
            tags = listOf("デレステ", "翻唱")
        )

        val result = SyncPipeline.processFetchedVideos(
            mediaId = 123456L,
            fetchedVideos = listOf(directVideo, coverVideo),
            catalog = catalog,
            aiConfig = SyncAiConfig() // 空 API Key，纯测试曲库与本地规则兜底
        )

        assertEquals(2, result.bundle.videos.size)
        assertEquals(2, result.bundle.songs.size)
        assertEquals(1, result.bundle.stats.catalogDirectHits)
        assertEquals(1, result.bundle.stats.catalogCoverHits)
        assertEquals(0, result.bundle.stats.aiCalledCount)

        val directSong = result.bundle.songs.first { it.bvid == "BV1Direct001" }
        assertEquals("お願い！シンデレラ", directSong.cleanSongName)
        assertTrue(directSong.cleanArtist?.contains("渋谷凛(CV:福原綾香)") == true)
        assertEquals(listOf(listOf("偶像大师", "偶像大师 灰姑娘女孩")), directSong.ipPaths)

        val coverSong = result.bundle.songs.first { it.bvid == "BV1Cover002" }
        assertEquals("Star!!", coverSong.cleanSongName)
        assertEquals(listOf(listOf("偶像大师", "偶像大师 灰姑娘女孩")), coverSong.ipPaths)

        val directTrace = result.traces.first { it.bvid == "BV1Direct001" }
        assertTrue(directTrace.catalog.matched)
        assertFalse(directTrace.catalog.isCover)
        assertEquals("SKIPPED_CATALOG_DIRECT", directTrace.ai.status)

        val encoded = testJson.encodeToString(LibraryExportBundle.serializer(), result.bundle)
        val decoded = testJson.decodeFromString(LibraryExportBundle.serializer(), encoded)
        assertEquals(result.bundle, decoded)
    }

    @Test
    fun `compilation video does not leak multi-branch IP across parts and parseMediaId supports fid url`() = runBlocking {
        val songsCsv = """
            曲名,歌手,企划
            AnemoneStar,渋谷凛,偶像大师 灰姑娘女孩
            なんどでも笑おう,アイマス15周年記念曲,偶像大师 灰姑娘女孩/偶像大师 SideM
            Trust me,安部菜々,偶像大师 灰姑娘女孩
            SOS,黛冬優子,偶像大师 闪耀色彩
        """.trimIndent()
        val cvCsv = """
            角色名,声优名
            渋谷凛,福原綾香
            黛冬優子,幸村恵理
        """.trimIndent()
        val catalog = IdolmasterCatalog.loadFromStreams(
            songsStream = ByteArrayInputStream(songsCsv.toByteArray(Charsets.UTF_8)),
            cvStream = ByteArrayInputStream(cvCsv.toByteArray(Charsets.UTF_8))
        )

        val compilation = FetchedVideoData(
            media = RemoteMediaItem(
                id = 2001L,
                title = "灰灰カラオケ字幕",
                bvid = "BV1Comp001",
                duration = 1000,
                page = 4
            ),
            pages = listOf(
                VideoPageInfo(cid = 1L, page = 1, part = "AnemoneStar", duration = 250),
                VideoPageInfo(cid = 2L, page = 2, part = "なんどでも笑おう", duration = 250),
                VideoPageInfo(cid = 3L, page = 3, part = "Trust me", duration = 250),
                VideoPageInfo(cid = 4L, page = 4, part = "SOS 黛冬优子", duration = 250)
            ),
            tags = listOf("二次元")
        )

        val result = SyncPipeline.processFetchedVideos(
            mediaId = 987654321L,
            fetchedVideos = listOf(compilation),
            catalog = catalog
        )

        val anemone = result.bundle.songs.first { it.pageNum == 1 }
        assertEquals(listOf(listOf("偶像大师", "偶像大师 灰姑娘女孩")), anemone.ipPaths)

        val trustMe = result.bundle.songs.first { it.pageNum == 3 }
        assertEquals("Trust me", trustMe.cleanSongName)
        assertEquals(listOf(listOf("偶像大师", "偶像大师 灰姑娘女孩")), trustMe.ipPaths)

        val sos = result.bundle.songs.first { it.pageNum == 4 }
        assertEquals("SOS", sos.cleanSongName)
        assertEquals(listOf(listOf("偶像大师", "偶像大师 闪耀色彩")), sos.ipPaths)

        assertEquals(
            987654321L,
            SyncPipeline.parseMediaId("https://space.bilibili.com/1000000/favlist?fid=987654321")
        )
    }

    @Test
    fun `catalog handles underscore, time-like titles, parens, leetspeak, bracket aliases and rejects branch-conflicting slices`() = runBlocking {
        val songsCsv = """
            曲名,歌手,企划
            9:02pm,三浦あずさ,偶像大师
            arcadia,如月千早,偶像大师
            プラリネ,(ソロ)ジュリア,偶像大师 百万现场
            SOS,(ソロ)黛冬優子,偶像大师 闪耀色彩
            Timeless Shooting Star,ストレイライト,偶像大师 闪耀色彩
            Star!!,CINDERELLA PROJECT,偶像大师 灰姑娘女孩
            Hungry?,THE 虎牙道,偶像大师 SideM
            ToP!!!!!!!!!!!!!,765PRO ALLSTARS,偶像大师 百万现场
            "Kosmos, Cosmos〈MA09 Ver.〉",萩原雪歩,偶像大师
        """.trimIndent()
        val cvCsv = """
            角色名,声优名
            黛冬優子,幸村恵理
            萩原雪歩,浅倉杏美
        """.trimIndent()
        val catalog = IdolmasterCatalog.loadFromStreams(
            songsStream = ByteArrayInputStream(songsCsv.toByteArray(Charsets.UTF_8)),
            cvStream = ByteArrayInputStream(cvCsv.toByteArray(Charsets.UTF_8))
        )

        val video = FetchedVideoData(
            media = RemoteMediaItem(
                id = 3001L,
                title = "【卡拉OK字幕】1M@5测试",
                bvid = "BV1Edge001",
                duration = 1500,
                page = 7
            ),
            pages = listOf(
                VideoPageInfo(cid = 1L, page = 1, part = "9:02pm-初星", duration = 200),
                VideoPageInfo(cid = 2L, page = 2, part = "arcadia_替换伴奏", duration = 200),
                VideoPageInfo(cid = 3L, page = 3, part = "プラリネ（杏仁糖）--≡君彩≡", duration = 200),
                VideoPageInfo(cid = 4L, page = 4, part = "【シャニマス】SOS（歌：黛 冬優子） - オリジナルMV（卡拉OK字幕）", duration = 200),
                VideoPageInfo(cid = 5L, page = 5, part = "T1meless Shooting Star", duration = 200),
                VideoPageInfo(cid = 6L, page = 6, part = "Hungry Babmi", duration = 200),
                VideoPageInfo(cid = 7L, page = 7, part = "Kosmos, Cosmos-浅仓杏美", duration = 200),
                VideoPageInfo(cid = 8L, page = 8, part = "【ニコカラ/纯k自用】ToP!!!!!!!!!!!!! ML10th-Act3 DAY1", duration = 200)
            ),
            tags = listOf("偶像大师")
        )
        val cgVideo = FetchedVideoData(
            media = RemoteMediaItem(
                id = 3002L,
                title = "灰姑娘合集",
                bvid = "BV1CG002",
                duration = 200,
                page = 1
            ),
            pages = listOf(VideoPageInfo(cid = 8L, page = 1, part = "Hungry Babmi", duration = 200)),
            tags = listOf("偶像大师灰姑娘", "CGSS")
        )

        val result = SyncPipeline.processFetchedVideos(
            mediaId = 3000L,
            fetchedVideos = listOf(video, cgVideo),
            catalog = catalog
        )

        assertEquals("9:02pm", result.bundle.songs.first { it.bvid == "BV1Edge001" && it.pageNum == 1 }.cleanSongName)
        assertEquals("arcadia", result.bundle.songs.first { it.bvid == "BV1Edge001" && it.pageNum == 2 }.cleanSongName)
        assertEquals("プラリネ", result.bundle.songs.first { it.bvid == "BV1Edge001" && it.pageNum == 3 }.cleanSongName)
        assertEquals("SOS", result.bundle.songs.first { it.bvid == "BV1Edge001" && it.pageNum == 4 }.cleanSongName)
        assertEquals("Timeless Shooting Star", result.bundle.songs.first { it.bvid == "BV1Edge001" && it.pageNum == 5 }.cleanSongName)
        assertEquals("Kosmos, Cosmos〈MA09 Ver.〉", result.bundle.songs.first { it.bvid == "BV1Edge001" && it.pageNum == 7 }.cleanSongName)
        assertEquals("ToP!!!!!!!!!!!!!", result.bundle.songs.first { it.bvid == "BV1Edge001" && it.pageNum == 8 }.cleanSongName)

        val hungryTrace = result.traces.first { it.bvid == "BV1CG002" }
        assertFalse(hungryTrace.catalog.matched)
    }

    @Test
    fun `classifyFavoriteDiff checks title pageCount duration songCount and detects removed videos`() {
        val targetMediaId = 123456789L
        val localSnapshots = mapOf(
            "BV1Same" to ExistingVideoSnapshot("BV1Same", "未改动歌曲", 2, 240, songCount = 1, mediaId = targetMediaId),
            "BV1Title" to ExistingVideoSnapshot("BV1Title", "原标题", 1, 200, songCount = 1, mediaId = targetMediaId),
            "BV1Page" to ExistingVideoSnapshot("BV1Page", "分P变化", 2, 400, songCount = 2, mediaId = targetMediaId),
            "BV1Dur" to ExistingVideoSnapshot("BV1Dur", "时长变化", 1, 200, songCount = 1, mediaId = targetMediaId),
            "BV1Empty" to ExistingVideoSnapshot("BV1Empty", "无歌曲记录", 1, 180, songCount = 0, mediaId = targetMediaId),
            "BV1Unfav" to ExistingVideoSnapshot("BV1Unfav", "已被取消收藏", 1, 210, songCount = 1, mediaId = targetMediaId),
            "BV1OtherFav" to ExistingVideoSnapshot("BV1OtherFav", "其他收藏夹视频", 1, 210, songCount = 1, mediaId = 9999L)
        )

        val remoteMedias = listOf(
            RemoteMediaItem(id = 1L, bvid = "BV1Same", title = "未改动歌曲", page = 2, duration = 240),
            RemoteMediaItem(id = 2L, bvid = "BV1Title", title = "新标题", page = 1, duration = 200),
            RemoteMediaItem(id = 3L, bvid = "BV1Page", title = "分P变化", page = 3, duration = 400),
            RemoteMediaItem(id = 4L, bvid = "BV1Dur", title = "时长变化", page = 1, duration = 205),
            RemoteMediaItem(id = 5L, bvid = "BV1Empty", title = "无歌曲记录", page = 1, duration = 180),
            RemoteMediaItem(id = 6L, bvid = "BV1New", title = "新收藏视频", page = 1, duration = 260)
        )

        val diff = SyncPipeline.classifyFavoriteDiff(
            remoteMedias = remoteMedias,
            localSnapshots = localSnapshots,
            targetMediaId = targetMediaId
        )

        assertEquals(listOf("BV1Same"), diff.unchangedMedias.map { it.bvid })
        assertEquals(
            listOf("BV1Title", "BV1Page", "BV1Dur", "BV1Empty", "BV1New"),
            diff.changedOrNewMedias.map { it.bvid }
        )
        assertEquals(listOf("BV1Unfav"), diff.removedBvids)

        // 已在待确认中清理屏蔽的失效视频：远端仍失效时跳过，远端移除时不报取消收藏，远端恢复正常时自动复活
        val invalidSnapshots = mapOf(
            "BV1MutedStayInvalid" to ExistingVideoSnapshot("BV1MutedStayInvalid", "已失效视频", 1, 0, songCount = 0, mediaId = targetMediaId, isInvalid = true),
            "BV1MutedRemovedRemote" to ExistingVideoSnapshot("BV1MutedRemovedRemote", "已失效视频", 1, 0, songCount = 0, mediaId = targetMediaId, isInvalid = true),
            "BV1MutedRevived" to ExistingVideoSnapshot("BV1MutedRevived", "已失效视频", 1, 0, songCount = 0, mediaId = targetMediaId, isInvalid = true)
        )
        val invalidRemote = listOf(
            RemoteMediaItem(id = 10L, bvid = "BV1MutedStayInvalid", title = "已失效视频", attr = 9, page = 1, duration = 0),
            RemoteMediaItem(id = 11L, bvid = "BV1MutedRevived", title = "恢复正常的歌曲", attr = 0, page = 1, duration = 220)
        )
        val invalidDiff = SyncPipeline.classifyFavoriteDiff(
            remoteMedias = invalidRemote,
            localSnapshots = invalidSnapshots,
            targetMediaId = targetMediaId
        )
        assertEquals(listOf("BV1MutedStayInvalid"), invalidDiff.unchangedMedias.map { it.bvid })
        assertEquals(listOf("BV1MutedRevived"), invalidDiff.changedOrNewMedias.map { it.bvid })
        assertTrue(invalidDiff.removedBvids.isEmpty())
    }

    @Test
    fun `reconcileGroupIds ignores resolved clusters unless touched by new or updated song`() {
        val items = listOf(
            // 0 & 1: 之前已人工点击“全部保留”的旧组合 -> 应继续保持 null
            DuplicateKeyItem("Snow halation", "Snow halation"),
            DuplicateKeyItem("Snow halation", "Snow halation [KTV]"),
            // 2 & 3: 原本处于待审状态的旧组合 -> 保留待审状态
            DuplicateKeyItem("Connect", "Connect"),
            DuplicateKeyItem("Connect", "Connect off vocal"),
            // 4 & 5: 旧曲(4) 与新同步曲目(5) 重名 -> 4 和 5 都应标为同组待确认
            DuplicateKeyItem("Blue Bird", "Blue Bird"),
            DuplicateKeyItem("Blue Bird", "Blue Bird 伴奏")
        )
        val existingGroups = listOf(null, null, 7, 7, null, null)
        val touchedFlags = listOf(false, false, false, false, false, true)

        val result = DuplicateGroupAssigner.reconcileGroupIds(
            items = items,
            existingGroupIds = existingGroups,
            touchedFlags = touchedFlags
        )

        assertNull(result[0])
        assertNull(result[1])
        assertNotNull(result[2])
        assertEquals(result[2], result[3])
        assertNotNull(result[4])
        assertEquals(result[4], result[5])
        assertTrue(result[2] != result[4])

        // 多个已失效视频不可被误合并为同一重复曲目组
        val invalidItems = listOf(
            DuplicateKeyItem("已失效视频", "已失效视频"),
            DuplicateKeyItem("已失效视频", "已失效视频"),
            DuplicateKeyItem("红莲华", "红莲华"),
            DuplicateKeyItem("红莲华", "红莲华 KTV")
        )
        val invalidGrouped = DuplicateGroupAssigner.computeGroupIds(invalidItems)
        assertNull(invalidGrouped[0])
        assertNull(invalidGrouped[1])
        assertNotNull(invalidGrouped[2])
        assertEquals(invalidGrouped[2], invalidGrouped[3])
    }

    @Test
    fun `parseAiJsonSafely extracts multiple concatenated JSON blocks and handles Long ids`() {
        val rawReply = """
            好的，这是第一批清洗结果：
            ```json
            {
              "items": [
                { "id": 1001, "song": "红莲华", "artist": "LiSA", "ip": "鬼灭之刃", "lang": "日语" }
              ]
            }
            ```
            以下是第二批：
            ```json
            [
              { "id": "9876543210", "song": "晴天", "artist": "周杰伦", "ip": "null", "lang": "国语" },
              { "song": "MissingIdSong", "artist": null }
            ]
            ```
            希望能帮到你！
        """.trimIndent()

        val parsed = AiBatchCleaner.parseAiJsonSafely(rawReply)
        assertEquals(3, parsed.size)
        assertEquals(1001L, parsed[0].id)
        assertEquals("红莲华", parsed[0].song)
        assertEquals("鬼灭之刃", parsed[0].ip)

        assertEquals(9876543210L, parsed[1].id)
        assertEquals("晴天", parsed[1].song)
        assertNull(parsed[1].ip)

        assertEquals(-1L, parsed[2].id)
        assertEquals("MissingIdSong", parsed[2].song)
    }

    @Test
    fun `collectAiPromptCandidates skips catalog direct hits and cached entries while normalizeLabel handles aliases`() {
        val catalog = buildSampleCatalog()
        val directVideo = FetchedVideoData(
            media = RemoteMediaItem(id = 1L, title = "【デレステ】お願い！シンデレラ", bvid = "BV1Cat", page = 1),
            pages = listOf(VideoPageInfo(cid = 1L, page = 1, part = "お願い！シンデレラ", duration = 200)),
            tags = listOf("偶像大师")
        )
        val popVideo = FetchedVideoData(
            media = RemoteMediaItem(id = 2L, title = "【KTV】晴天 - 周杰伦", bvid = "BV1Pop", page = 1),
            pages = listOf(VideoPageInfo(cid = 2L, page = 1, part = "晴天", duration = 240)),
            tags = listOf("华语")
        )
        val cachedPopVideo = FetchedVideoData(
            media = RemoteMediaItem(id = 3L, title = "Lemon - 米津玄师", bvid = "BV1Cached", page = 1),
            pages = listOf(VideoPageInfo(cid = 3L, page = 1, part = "Lemon", duration = 250)),
            tags = listOf("日语")
        )

        val cacheKey = SyncPipeline.aiCacheKey("Lemon - 米津玄师 - Lemon", listOf("日语"))
        val aiCache = mapOf(cacheKey to AiCleanedSong(id = 0L, song = "Lemon", artist = "米津玄师", lang = "日语"))

        val candidates = SyncPipeline.collectAiPromptCandidates(
            fetchedVideos = listOf(directVideo, popVideo, cachedPopVideo),
            catalog = catalog,
            aiCache = aiCache,
            useAiCache = true
        )

        assertEquals(1, candidates.size)
        assertEquals(1L, candidates[0].id)
        assertTrue(candidates[0].rawTitle.contains("晴天"))

        val prompt = AiBatchCleaner.buildCleaningPrompt(candidates)
        assertTrue(prompt.contains("\"id\":1"))
        assertTrue(prompt.contains("保持 ID 原样"))

        assertEquals("日语", SongLanguage.normalizeLabel("日文"))
        assertEquals("国语", SongLanguage.normalizeLabel("中文"))
        assertEquals("英语", SongLanguage.normalizeLabel("English"))
        assertNull(SongLanguage.normalizeLabel("unknown-lang"))
    }

    @Test
    fun `parseAiJsonSafely salvages completed items from truncated JSON tail`() {
        val truncated = """
            ```json
            {
              "items": [
                { "id": 10, "song": "星間飛行", "artist": "中島愛", "ip": "超时空要塞F", "lang": "日语" },
                { "id": 11, "song": "ライオン", "artist": "May'n、中島愛", "ip": "超时空要塞F", "lang": "日语" },
                { "id": 12, "song": "未写完的歌
        """.trimIndent()

        val parsed = AiBatchCleaner.parseAiJsonSafely(truncated)
        assertEquals(2, parsed.size)
        assertEquals(10L, parsed[0].id)
        assertEquals("星間飛行", parsed[0].song)
        assertEquals(11L, parsed[1].id)
        assertEquals("ライオン", parsed[1].song)
    }

    @Test
    fun `FavFolderInfo and LibraryExportBundle deserialize folder metadata with backwards compatibility`() {
        val json = Json { ignoreUnknownKeys = true }
        val apiJson = """
            {
              "info": {
                "id": 987654321,
                "title": "Vocaloid 练歌房",
                "media_count": 42,
                "upper": { "mid": 10086, "name": "TestCreator" }
              },
              "has_more": false
            }
        """.trimIndent()
        val parsedList = json.decodeFromString(FavResourceListData.serializer(), apiJson)
        assertEquals(987654321L, parsedList.info?.id)
        assertEquals("Vocaloid 练歌房", parsedList.info?.title)
        assertEquals(42, parsedList.info?.mediaCount)
        assertEquals("TestCreator", parsedList.info?.upper?.name)
        assertEquals(10086L, parsedList.info?.upper?.mid)

        val legacyExportJson = """
            {
              "mediaId": 112233,
              "exportedAt": 1700000000000,
              "videos": [],
              "songs": []
            }
        """.trimIndent()
        val legacyBundle = json.decodeFromString(LibraryExportBundle.serializer(), legacyExportJson)
        assertEquals(112233L, legacyBundle.mediaId)
        assertEquals("", legacyBundle.folderTitle)
        assertEquals("", legacyBundle.creatorName)
        assertEquals(0L, legacyBundle.creatorMid)
        assertEquals(0, legacyBundle.folderMediaCount)
    }

    @Test
    fun `BiliPassportClient normalizes Cookie header input and extracts cookies from Set-Cookie and crossDomainUrl`() {
        assertEquals("SESSDATA=abc123", BiliPassportClient.normalizeCookieInput("abc123"))
        assertEquals(
            "SESSDATA=s1; bili_jct=j1",
            BiliPassportClient.normalizeCookieInput("Cookie: SESSDATA=s1\nbili_jct=j1")
        )
        assertEquals("", BiliPassportClient.normalizeCookieInput("   "))

        val extracted = BiliPassportClient.extractCookies(
            setCookieHeaders = listOf(
                "SESSDATA=sess_from_header%2C1; Path=/; HttpOnly",
                "bili_jct=csrf_token; Path=/"
            ),
            crossDomainUrl = "https://passport.biligame.com/x/passport-login/web/crossDomain?DedeUserID=998877&SESSDATA=fallback_sess&other=ignored"
        )
        assertTrue(extracted.contains("SESSDATA=sess_from_header%2C1"))
        assertTrue(extracted.contains("bili_jct=csrf_token"))
        assertTrue(extracted.contains("DedeUserID=998877"))
        assertFalse(extracted.contains("other=ignored"))
    }

    @Test
    fun `PlayUrlData and QrCodePollData deserialize playurl durl streams and qr status codes`() {
        val playJson = """
            {
              "quality": 80,
              "format": "mp4",
              "timelength": 215000,
              "durl": [
                {
                  "order": 1,
                  "length": 215000,
                  "size": 18234567,
                  "url": "https://upos-sz-mirror.bilivideo.com/main.mp4?e=1",
                  "backup_url": ["https://upos-hz-mirror.bilivideo.com/backup.mp4?e=1"]
                }
              ]
            }
        """.trimIndent()
        val parsedPlay = testJson.decodeFromString(PlayUrlData.serializer(), playJson)
        assertEquals(80, parsedPlay.quality)
        assertEquals("mp4", parsedPlay.format)
        assertEquals(215000L, parsedPlay.timelength)
        assertEquals(1, parsedPlay.durl?.size)
        assertEquals("https://upos-sz-mirror.bilivideo.com/main.mp4?e=1", parsedPlay.durl?.first()?.url)
        assertEquals(
            listOf("https://upos-hz-mirror.bilivideo.com/backup.mp4?e=1"),
            parsedPlay.durl?.first()?.backupUrl
        )

        val pollJson = """
            {
              "url": "https://passport.biligame.com/x/passport-login/web/crossDomain?SESSDATA=ok",
              "refresh_token": "refresh_xyz",
              "timestamp": 1700000123000,
              "code": 0,
              "message": ""
            }
        """.trimIndent()
        val parsedPoll = testJson.decodeFromString(QrCodePollData.serializer(), pollJson)
        assertEquals(0, parsedPoll.code)
        assertEquals("refresh_xyz", parsedPoll.refreshToken)
        assertTrue(parsedPoll.url.contains("SESSDATA=ok"))
    }

    @Test
    fun `BiliPlayUrlResolver prefers upos mp4 CDN over mcdn and downgrades direct TV url to http`() {
        val mcdnUrl = "https://1-2-3-4.mcdn.bilivideo.cn:4483/upgcxcode/123.m4s?os=mcdn"
        val uposUrl = "https://upos-sz-mirrorcos.bilivideo.com/upgcxcode/123-1-208.mp4?os=cos&platform=html5"
        val edgeMp4 = "https://cn-sccd-ct-02-20.bilivideo.com/upgcxcode/123-1-192.mp4?os=bcache"

        val (best, backups) = BiliPlayUrlResolver.selectBestMp4Urls(
            PlayDurlItem(
                url = mcdnUrl,
                backupUrl = listOf(edgeMp4, uposUrl)
            )
        )
        assertEquals(uposUrl, best)
        assertEquals(listOf(edgeMp4, mcdnUrl), backups)

        assertEquals(
            "http://upos-sz-mirrorcos.bilivideo.com/upgcxcode/123-1-208.mp4?os=cos&platform=html5",
            BiliPlayUrlResolver.toTvDirectHttpUrl(uposUrl)
        )
        assertEquals(
            "http://already-http.example.com/a.mp4",
            BiliPlayUrlResolver.toTvDirectHttpUrl("http://already-http.example.com/a.mp4")
        )
    }

    @Test
    fun `BiliPlayUrlResolver ports PiliNara bv2av appSign and getPiliNaraCdnUrl rewrite`() {
        assertEquals(2L, BiliPlayUrlResolver.bv2av("BV1xx411c7mD"))
        assertNull(BiliPlayUrlResolver.bv2av("invalid"))

        val signed = BiliPlayUrlResolver.appSign(
            params = mapOf("cid" to "62131", "object_id" to "170001", "is_proj" to "1"),
            tsSeconds = 1700000000L
        )
        assertEquals("dfca71928277209b", signed["appkey"])
        assertEquals("1700000000", signed["ts"])
        assertEquals(32, signed["sign"]?.length)

        val rawIpUpgcxcode = "http://222.210.39.13:8080/upgcxcode/93/68/43827986893-1-192.mp4?ua=tvproj&orderid=0,4"
        assertEquals(
            "http://upos-sz-mirrorali.bilivideo.com/upgcxcode/93/68/43827986893-1-192.mp4?ua=tvproj&orderid=0,4",
            BiliPlayUrlResolver.getPiliNaraCdnUrl(listOf(rawIpUpgcxcode))
        )

        val mcdnUpgcxcode = "https://upos-sz-mirrorcoso1.bilivideo.com/upgcxcode/123.mp4?os=mcdn&e=1"
        assertEquals(
            "https://upos-sz-mirrorali.bilivideo.com/upgcxcode/123.mp4?os=mcdn&e=1",
            BiliPlayUrlResolver.getPiliNaraCdnUrl(listOf(mcdnUpgcxcode))
        )
    }

    @Test
    fun `upgraded local cleaning handles CV formatting, JP vs CN direction, protected tokens, 300+ IP rules, parent attachment, obscure fallback and JP language signals`() {
        assertTrue("Expected ~300 IP rules, actual=${IpClassifier.ruleCount()}", IpClassifier.ruleCount() >= 280)

        // 1. CV 规范化与多人合唱（不再剥离 CV:，且放宽长度限制）
        val cvSong = ArtistExtractor.extract(
            rawTitle = "【日罗中字幕】【TV Size】青空Jumping Heart / 高海千歌(cv.伊波杏树) / 樱内梨子（CV：逢田梨香子）",
            videoTitle = "【LoveLive! Sunshine!! OP】青空Jumping Heart",
            tags = listOf("Aqours", "日罗中字幕")
        )
        assertEquals("青空Jumping Heart", cvSong.songName)
        assertEquals("高海千歌(CV:伊波杏树)、樱内梨子(CV:逢田梨香子)", cvSong.artist)

        // 2. 日系斜杠 & NicoKara 未知歌手默认「歌名 / 歌手」，华语常规横杠默认「歌手 - 歌名」
        val jpSlashUnknown = ArtistExtractor.extract(
            rawTitle = "【ニコカラ】星屑のメロディ / 未知新人歌手 [Off Vocal]",
            videoTitle = "【ニコカラ】星屑のメロディ",
            tags = listOf("ニコカラ")
        )
        assertEquals("星屑のメロディ", jpSlashUnknown.songName)
        assertEquals("未知新人歌手", jpSlashUnknown.artist)

        val cnDashUnknown = ArtistExtractor.extract(
            rawTitle = "未知独立乐队 - 城市晚风 (KTV伴奏)",
            videoTitle = "未知独立乐队 - 城市晚风",
            tags = listOf("华语")
        )
        assertEquals("城市晚风", cnDashUnknown.songName)
        assertEquals("未知独立乐队", cnDashUnknown.artist)

        // 3. 受保护斜杠词元（Leo/need）不被拆碎，并识别为歌手，IP 归入世界计划（团体不作子企划）
        val pjskSong = ArtistExtractor.extract(
            rawTitle = "【世界计划】ステラ / Leo/need (Full Ver.)",
            videoTitle = "【プロセカ】ステラ / Leo/need",
            tags = listOf("世界计划", "Leo/need")
        )
        assertEquals("ステラ", pjskSong.songName)
        assertEquals("Leo/need", pjskSong.artist)
        val pjskIps = IpClassifier.matchIpPaths(
            partTitle = "ステラ / Leo/need",
            videoTitle = "【プロセカ】ステラ / Leo/need",
            tags = listOf("Leo/need")
        )
        assertEquals(listOf(listOf("世界计划 多彩舞台")), pjskIps)

        // 4. 多 P 合集从主标题补全唯一乐队 + BanG Dream! 子企划自动附带父标签
        val mygoPart = ArtistExtractor.extract(
            rawTitle = "03. 影色舞 [日罗中字幕]",
            videoTitle = "【MyGO!!!!! 全曲KTV合集】",
            tags = listOf("MyGO!!!!!", "BanG Dream!")
        )
        assertEquals("影色舞", mygoPart.songName)
        assertEquals("MyGO!!!!!", mygoPart.artist)
        val mygoIps = IpClassifier.matchIpPaths(
            partTitle = "03. 影色舞",
            videoTitle = "【MyGO!!!!! 全曲KTV合集】",
            tags = listOf("MyGO!!!!!")
        )
        assertTrue(mygoIps.contains(listOf("BanG Dream!")))
        assertTrue(mygoIps.contains(listOf("BanG Dream!", "BanG Dream! It's MyGO!!!!!")))

        // 5. LoveLive! 子企划自动附带父标签，且不误伤 museum / Muse Dash；崩坏3不误归星铁
        val llSunshineIps = IpClassifier.matchIpPaths(
            partTitle = "青空Jumping Heart",
            videoTitle = "Aqours KTV",
            tags = listOf("Aqours")
        )
        assertTrue(llSunshineIps.contains(listOf("LoveLive!")))
        assertTrue(llSunshineIps.contains(listOf("LoveLive!", "LoveLive! Sunshine!!")))

        val museDashIps = IpClassifier.matchIpPaths(
            partTitle = "Museum Tour",
            videoTitle = "Muse Dash 曲包",
            tags = listOf("Muse Dash")
        )
        assertFalse(museDashIps.any { it.firstOrNull() == "LoveLive!" })
        assertTrue(museDashIps.contains(listOf("Muse Dash")))

        val hi3Ips = IpClassifier.matchIpPaths(
            partTitle = "Regression",
            videoTitle = "【崩坏3】印象曲 Regression",
            tags = listOf("崩坏3")
        )
        assertTrue(hi3Ips.contains(listOf("崩坏3")))
        assertFalse(hi3Ips.contains(listOf("崩坏：星穹铁道")))

        // 6. 冷门番兜底提取：【冷门作品名 OP】
        val obscureIps = IpClassifier.matchIpPaths(
            partTitle = "【星辰幻想物语 OP1】光之轨迹 [高音质]",
            videoTitle = "【星辰幻想物语 OP1】光之轨迹",
            tags = listOf("新番", "OP")
        )
        assertEquals(listOf(listOf("星辰幻想物语")), obscureIps)

        // 6.5 机动战士高达完整子条目树收录与播出时间顺序校验（Z高达 / G之复国运动 / SEED DESTINY / GQuuuuuuX 等均归入母条目）
        val zGundamIps = IpClassifier.matchIpPaths(
            partTitle = "水の星へ愛をこめて",
            videoTitle = "【机动战士Z高达 OP2】水の星へ愛をこめて",
            tags = listOf("机动战士Z高达")
        )
        assertTrue(zGundamIps.contains(listOf("机动战士高达")))
        assertTrue(zGundamIps.contains(listOf("机动战士高达", "机动战士Z高达")))

        val gRecoIps = IpClassifier.matchIpPaths(
            partTitle = "BLAZING",
            videoTitle = "【机动战士高达G之复国运动 OP1】BLAZING - GARNiDELiA",
            tags = listOf("G之复国运动")
        )
        assertTrue(gRecoIps.contains(listOf("机动战士高达")))
        assertTrue(gRecoIps.contains(listOf("机动战士高达", "高达G之复国运动")))
        assertEquals("高达G之复国运动", IpClassifier.resolveGundamSubSeries("机动战士高达G之复国运动")?.first)

        val order0079 = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", "机动战士高达 (0079)")!!
        val orderZ = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", "机动战士Z高达")!!
        val orderSeed = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", "机动战士高达SEED")!!
        val orderSeedDestiny = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", "机动战士高达SEED DESTINY")!!
        val order00 = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", "机动战士高达00")!!
        val orderGReco = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", "高达G之复国运动")!!
        val orderWfm = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", "机动战士高达 水星的魔女")!!
        val orderGqx = IpClassifier.getSubCategoryChronologicalOrder("机动战士高达", "机动战士高达 GQuuuuuuX")!!
        assertTrue(order0079 < orderZ && orderZ < orderSeed && orderSeed < orderSeedDestiny)
        assertTrue(orderSeedDestiny < order00 && order00 < orderGReco && orderGReco < orderWfm && orderWfm < orderGqx)

        // 7. 语种判定修正：纯汉字日文歌（打上花火 / 红莲华）与纯英文名日文歌（KICK BACK）不被误判，中文填词翻唱仍判国语
        assertEquals(
            SongLanguage.JAPANESE.label,
            LanguageClassifier.classify(
                partTitle = "红莲华",
                videoTitle = "【鬼灭之刃 OP】红莲华 - LiSA [日罗中字幕]",
                tags = listOf("鬼灭之刃", "OP"),
                matchedIpPaths = listOf(listOf("鬼灭之刃")),
                cleanArtist = "LiSA"
            )
        )
        assertEquals(
            SongLanguage.JAPANESE.label,
            LanguageClassifier.classify(
                partTitle = "KICK BACK",
                videoTitle = "KICK BACK - 米津玄师",
                tags = listOf("链锯人"),
                matchedIpPaths = listOf(listOf("链锯人")),
                cleanArtist = "米津玄师"
            )
        )
        assertEquals(
            SongLanguage.MANDARIN.label,
            LanguageClassifier.classify(
                partTitle = "【中文填词翻唱】红莲华",
                videoTitle = "【鬼灭之刃】红莲华 中文版翻唱",
                tags = listOf("鬼灭之刃", "中文翻唱"),
                matchedIpPaths = listOf(listOf("鬼灭之刃")),
                cleanArtist = "某翻唱UP"
            )
        )
        assertEquals(
            SongLanguage.ENGLISH.label,
            LanguageClassifier.classify(
                partTitle = "Numb",
                videoTitle = "Linkin Park - Numb (KTV)",
                tags = listOf("欧美"),
                matchedIpPaths = emptyList(),
                cleanArtist = "Linkin Park"
            )
        )
    }

    @Test
    fun `ipClassifier indexed matcher handles literals anchored regexes lookaheads and word boundaries`() {
        // 1. 纯字面量与含 \s* 锚点规则
        val million = IpClassifier.matchIpPaths("Thank You!", "MILLION  LIVE 10th", emptyList())
        assertTrue(million.contains(listOf("偶像大师")))
        assertTrue(million.contains(listOf("偶像大师", "偶像大师 百万现场")))

        // 2. 单词边界 \bimas\b 不误匹配 "primas"
        assertTrue(IpClassifier.matchIpPaths("test", "primas song", emptyList()).isEmpty())
        assertTrue(IpClassifier.matchIpPaths("test", "iMAS live", emptyList()).contains(listOf("偶像大师")))

        // 3. 负向前瞻白色相簿(?!2) vs 白色相簿2
        val wa2 = IpClassifier.matchIpPaths("届かない恋", "白色相簿2 OP", emptyList())
        assertTrue(wa2.contains(listOf("白色相簿2")))
        assertFalse(wa2.contains(listOf("白色相簿")))
        val wa1 = IpClassifier.matchIpPaths("深爱", "White Album OP", emptyList())
        assertTrue(wa1.contains(listOf("白色相簿")))
        assertFalse(wa1.contains(listOf("白色相簿2")))

        // 4. 正则分支含可选标点 + 嵌套组：LoveLive! Sunshine!! / Gundam Z
        val ll = IpClassifier.matchIpPaths("青空Jumping Heart", "Love Live! Sunshine OP", emptyList())
        assertTrue(ll.contains(listOf("LoveLive!", "LoveLive! Sunshine!!")))
        val gz = IpClassifier.matchIpPaths("水の星へ愛をこめて", "Gundam Z OP2", emptyList())
        assertTrue(gz.contains(listOf("机动战士高达", "机动战士Z高达")))
        assertTrue(IpClassifier.matchesKnownIpSegment("BanG Dream!"))
        assertEquals(listOf("LoveLive!", "LoveLive! Sunshine!!"), IpClassifier.resolveCanonicalPath("Aqours"))
    }

    @Test
    fun `parseAiJsonSafely recovers complete inner objects from truncated outer array`() {
        val truncated = """
            {"items":[
              {"id": 1, "song": "红莲华", "artist": "LiSA", "ip": "鬼灭之刃", "lang": "日语"},
              {"id": 2, "song": "晴天", "artist": "周杰伦", "ip": null, "lang": "国语"},
              {"id": 3, "song": "被截断的歌
        """.trimIndent()

        val parsed = AiBatchCleaner.parseAiJsonSafely(truncated)
        assertEquals(2, parsed.size)
        assertEquals(1L, parsed[0].id)
        assertEquals("红莲华", parsed[0].song)
        assertEquals(2L, parsed[1].id)
        assertEquals("晴天", parsed[1].song)
    }

    @Test
    fun `biliSearchClient expands queries cleanly strips html and dedupes interleaved top 10`() {
        assertEquals(
            listOf("晴天 KTV", "晴天 卡拉OK", "晴天 ニコカラ"),
            com.karanavi.app.data.api.BiliSearchClient.buildSearchQueries("晴天")
        )
        assertEquals(
            listOf("晴天 伴奏"),
            com.karanavi.app.data.api.BiliSearchClient.buildSearchQueries("晴天 伴奏")
        )
        assertEquals(
            listOf("紅蓮華 ニコカラ"),
            com.karanavi.app.data.api.BiliSearchClient.buildSearchQueries("紅蓮華 ニコカラ")
        )

        assertEquals(
            "【KTV】晴天 & 七里香",
            com.karanavi.app.data.api.BiliSearchClient.stripHtmlAndEntities("【<em class=\"keyword\">KTV</em>】晴天 &amp; 七里香")
        )
        assertEquals("https://i0.hdslb.com/a.jpg", com.karanavi.app.data.api.BiliSearchClient.normalizePicUrl("//i0.hdslb.com/a.jpg"))
        assertEquals(225, com.karanavi.app.data.api.BiliSearchClient.parseDurationToSeconds("3:45"))

        fun mk(bvid: String) = com.karanavi.app.data.api.BiliSearchVideoItem(
            aid = 1L, bvid = bvid, title = bvid, author = "UP",
            coverUrl = "", durationText = "3:00", durationSeconds = 180, playCount = 100, pubDate = 0L
        )
        val merged = com.karanavi.app.data.api.BiliSearchClient.mergeAndDedupeTop(
            listOf(
                listOf(mk("BV1A"), mk("BV1B"), mk("BV1C"), mk("BV1D")),
                listOf(mk("BV1B"), mk("BV1E"), mk("BV1F"), mk("BV1G")),
                listOf(mk("BV1H"), mk("BV1I"), mk("BV1J"), mk("BV1K"), mk("BV1L"))
            ),
            limit = 10
        )
        assertEquals(10, merged.size)
        assertEquals(listOf("BV1A", "BV1B", "BV1H", "BV1E", "BV1I", "BV1C", "BV1F", "BV1J", "BV1D", "BV1G"), merged.map { it.bvid })

        // 默认不截断（20 条/组去重后保留全部剩余结果）
        assertEquals(20, com.karanavi.app.data.api.BiliSearchClient.DEFAULT_PAGE_SIZE_PER_QUERY)
        val group1 = (1..20).map { mk("BV1G1_$it") }
        val group2 = (1..5).map { mk("BV1G1_$it") } + (6..20).map { mk("BV1G2_$it") }
        val group3 = (1..20).map { mk("BV1G3_$it") }
        val mergedAll = com.karanavi.app.data.api.BiliSearchClient.mergeAndDedupeTop(listOf(group1, group2, group3))
        assertEquals(55, mergedAll.size)
        assertEquals(55, mergedAll.map { it.bvid }.distinct().size)
    }

    @Test
    fun `appVersionComparator compares semantic versions accurately`() {
        assertTrue(com.karanavi.app.domain.model.AppVersionComparator.isNewer("v1.0.2", "1.0.1"))
        assertTrue(com.karanavi.app.domain.model.AppVersionComparator.isNewer("1.1.0", "v1.0.9"))
        assertTrue(com.karanavi.app.domain.model.AppVersionComparator.isNewer("v2.0.0", "1.9.9"))
        assertFalse(com.karanavi.app.domain.model.AppVersionComparator.isNewer("v1.0.1", "1.0.1"))
        assertFalse(com.karanavi.app.domain.model.AppVersionComparator.isNewer("v1.0.0", "1.0.1"))
    }

    @Test
    fun `customCsvCatalog reuses local matching rules alongside built-in idolmaster catalog`() = runBlocking {
        val customCsv = """
            曲名,演唱者,所属企划,语种,关键词
            Snow halation,μ's,LoveLive! > μ's,日语,ラブライブ/缪斯
            晴天,周杰伦,,国语,
            God knows...,涼宮ハルヒ(CV:平野綾),凉宫春日的忧郁,日语,凉宫春日/ハルヒ
        """.trimIndent()
        val summary = IdolmasterCatalog.parseCustomCsvSummary(customCsv)
        assertEquals(3, summary.songCount)

        val songsCsv = """
            曲名,歌手,企划
            お願い！シンデレラ,渋谷凛/島村卯月,偶像大师 灰姑娘女孩
        """.trimIndent()
        val cvCsv = """
            角色名,声优名
            渋谷凛,福原綾香
            島村卯月,大橋彩香
        """.trimIndent()
        val mergedCatalog = IdolmasterCatalog.loadFromStreams(
            songsStream = ByteArrayInputStream(songsCsv.toByteArray(Charsets.UTF_8)),
            cvStream = ByteArrayInputStream(cvCsv.toByteArray(Charsets.UTF_8)),
            customCsvPayloads = listOf(
                com.karanavi.app.domain.model.CustomCatalogCsvPayload(
                    id = "custom1",
                    displayName = "my_songs.csv",
                    csvContent = customCsv
                )
            )
        )
        assertEquals(1, mergedCatalog.builtInEntryCount)
        assertEquals(3, mergedCatalog.customEntryCount)

        // 1. 内置偶像大师曲库照常命中
        val imasHit = mergedCatalog.match("お願い！シンデレラ", "【デレステ】お願い！シンデレラ", listOf("偶像大师"))
        assertNotNull(imasHit)
        assertFalse(imasHit!!.isCustom)
        assertEquals("お願い！シンデレラ", imasHit.songName)

        // 2. 自定义短曲名配合歌手上下文精准命中，且不强加“偶像大师”IP
        val popHit = mergedCatalog.match("【KTV】周杰伦 - 晴天 (伴奏)", "【KTV】周杰伦 - 晴天 (伴奏)", emptyList())
        assertNotNull(popHit)
        assertTrue(popHit!!.isCustom)
        assertEquals("晴天", popHit.songName)
        assertEquals("周杰伦", popHit.originalArtist)
        assertEquals("国语", popHit.language)
        assertTrue(popHit.ipPaths.isEmpty())

        // 3. 无上下文干扰的不相关短标题不应误命中
        val unrelated = mergedCatalog.match("晴天娃娃的故事", "晴天娃娃的故事", emptyList())
        assertNull(unrelated)

        // 4. 多级 IP 路径、关键词上下文与翻唱检测复用
        val llCover = mergedCatalog.match("【翻唱】Snow halation - 初音ミク cover", "Snow halation", listOf("ラブライブ"))
        assertNotNull(llCover)
        assertTrue(llCover!!.isCustom)
        assertTrue(llCover.isCover)
        assertEquals("Snow halation", llCover.songName)
        assertEquals(listOf(listOf("LoveLive!", "μ's")), llCover.ipPaths)

        // 5. 验证 GB18030 与 UTF-8 BOM 解码兼容
        val gbkBytes = "曲名,演唱者\n晴天,周杰伦".toByteArray(java.nio.charset.Charset.forName("GB18030"))
        assertEquals("曲名,演唱者\n晴天,周杰伦", com.karanavi.app.data.repository.CustomCatalogRepository.decodeCsvBytes(gbkBytes))
        val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "曲名,演唱者\n晴天,周杰伦".toByteArray(Charsets.UTF_8)
        assertEquals("曲名,演唱者\n晴天,周杰伦", com.karanavi.app.data.repository.CustomCatalogRepository.decodeCsvBytes(bomBytes))
    }

    @Test
    fun `biliPassportClient extracts csrf token and cookie values`() {
        val cookie = "SESSDATA=abc123; bili_jct=csrf_token_xyz; DedeUserID=42"
        assertEquals("csrf_token_xyz", com.karanavi.app.data.api.BiliPassportClient.extractCsrfToken(cookie))
        assertEquals("42", com.karanavi.app.data.api.BiliPassportClient.extractCookieValue(cookie, "DedeUserID"))
        assertNull(com.karanavi.app.data.api.BiliPassportClient.extractCsrfToken("SESSDATA=only_sess"))
    }

    @Test
    fun `artistExtractor recognizes song titles wrapped in square brackets without misclassifying bracketed artists`() {
        val mj = ArtistExtractor.extract(
            rawTitle = "【英语卡拉OK】【Remember The Time】 Michael Jackson (P1原声 P2伴奏）"
        )
        assertEquals("Remember The Time", mj.songName)
        assertEquals("Michael Jackson", mj.artist)

        val sakanaction = ArtistExtractor.extract(
            rawTitle = "鱼韵Sakanaction 【プラトー】KTV字幕自用"
        )
        assertEquals("プラトー", sakanaction.songName)
        assertEquals("鱼韵Sakanaction", sakanaction.artist)

        val gakuen = ArtistExtractor.extract(
            rawTitle = "氷渡香名江 2DMV【メタモルフォーゼ】KTV字幕自用"
        )
        assertEquals("メタモルフォーゼ", gakuen.songName)
        assertEquals("氷渡香名江", gakuen.artist)

        val bracketedArtist = ArtistExtractor.extract(
            rawTitle = "【ニコカラ】快晴【OrangeStar】on/off vocal"
        )
        assertEquals("快晴", bracketedArtist.songName)
        assertEquals("OrangeStar", bracketedArtist.artist)
    }

    @Test
    fun `ipClassifier and syncPipeline normalize single-tier aliases and prevent duplicate IP categories`() {
        assertEquals(listOf("BEMANI音游"), IpClassifier.resolveCanonicalPath("BEMANI"))
        assertEquals(listOf("世界计划 多彩舞台"), IpClassifier.resolveCanonicalPath("世界计划 彩色舞台"))
        assertEquals(listOf("新世纪福音战士 EVA"), IpClassifier.resolveCanonicalPath("新世纪福音战士"))
        assertEquals(listOf("SSSS.古立特宇宙"), IpClassifier.resolveCanonicalPath("SSSS.GRIDMAN"))
        assertEquals(listOf("女神异闻录 Persona"), IpClassifier.resolveCanonicalPath("女神异闻录4"))
        assertEquals(listOf("VOCALOID/初音未来"), IpClassifier.resolveCanonicalPath("初音未来 歌姬计划"))
        assertEquals(listOf("机动战士高达", "机动战士Z高达"), IpClassifier.resolveCanonicalPath("机动战士高达Z"))
        assertEquals(listOf("机动战士高达", "∀高达"), IpClassifier.resolveCanonicalPath("机动战士高达∀"))
        assertEquals(listOf("偶像大师", "偶像大师 Pop Links"), IpClassifier.resolveCanonicalPath("偶像大师 Pop Links"))
        assertEquals(listOf("魔法骑士"), IpClassifier.resolveCanonicalPath("《魔法骑士》"))

        // 综合本地规则 + AI 别名：不得产生两条重复分类（如 BEMANI + BEMANI音游）
        val (_, bemaniPaths) = SyncPipeline.resolvePrunedIpPaths(
            partTitle = "【KTV字幕/カラオケ】カタルシスの月",
            videoTitle = "【KTV字幕/カラオケ】カタルシスの月",
            tags = listOf("BEMANI", "卡拉OK"),
            catalogMatch = null,
            aiIp = "BEMANI"
        )
        assertEquals(listOf(listOf("BEMANI音游")), bemaniPaths)

        // 纯乐队名被较差 AI 误填到 ip 时，不应生成同名 IP 分类
        val (_, bandPaths) = SyncPipeline.resolvePrunedIpPaths(
            partTitle = "相対性理論 - チャイナアドバイス",
            videoTitle = "相対性理論 - チャイナアドバイス",
            tags = listOf("ニコカラ"),
            catalogMatch = null,
            aiIp = "相対性理論",
            cleanArtist = "相対性理論"
        )
        assertTrue(bandPaths.isEmpty())
    }
}
