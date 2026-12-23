package com.karanavi.app

import com.karanavi.app.cast.DlnaProtocolHelper
import com.karanavi.app.data.db.dao.CategoryWithCount
import com.karanavi.app.data.db.entity.CategoryEntity
import com.karanavi.app.data.db.entity.SongCategoryJoin
import com.karanavi.app.data.db.entity.SongEntity
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.AllFoldersAggregator
import com.karanavi.app.data.repository.BiliAuthRepository
import com.karanavi.app.data.repository.DuplicateDetector
import com.karanavi.app.data.repository.FolderRepository
import com.karanavi.app.domain.classifier.ArtistExtractor
import com.karanavi.app.domain.classifier.VocalSplitDetector
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.DefaultVocalTrack
import com.karanavi.app.domain.model.SongLanguage
import com.karanavi.app.domain.model.UserErrorFormatter
import com.karanavi.app.domain.model.VideoPageInfo
import com.karanavi.app.ui.common.CategoryDisplayEntry
import com.karanavi.app.ui.common.buildCategoryOverview
import com.karanavi.app.ui.common.sortSubCategoriesForParent
import com.karanavi.app.ui.components.buildFlatSortedCategoryEntries
import com.karanavi.app.ui.components.deduplicateSongsById
import com.karanavi.app.ui.components.pickNextRandomSong
import com.karanavi.app.ui.components.resolveDefaultPlayPage
import com.karanavi.app.ui.screen.category.CategoryViewModel
import com.karanavi.app.ui.screen.history.HistoryListItem
import com.karanavi.app.ui.screen.history.groupHistorySongsByDate
import com.karanavi.app.ui.screen.home.HomeViewModel
import com.karanavi.app.ui.screen.home.QuickFilter
import com.karanavi.app.ui.screen.home.SongSortOption
import com.karanavi.app.ui.screen.home.SongSortState
import com.karanavi.app.ui.util.BiliPlayerLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import kotlin.random.Random

class DomainAndFilterTest {

    @Test
    fun parseMediaId_supportsUrlMlAndPlainDigits() {
        assertEquals(123456789L, FolderRepository.parseMediaId("https://www.bilibili.com/medialist/detail/ml123456789"))
        assertEquals(123456789L, FolderRepository.parseMediaId("https://www.bilibili.com/medialist/play/ml123456789"))
        assertEquals(123456789L, FolderRepository.parseMediaId("ML123456789"))
        assertEquals(123456789L, FolderRepository.parseMediaId(" 123456789 "))
        assertNull(FolderRepository.parseMediaId("   "))
        assertNull(FolderRepository.parseMediaId("not-a-valid-id"))
    }

    @Test
    fun artistExtractor_extractsDashSeparatedArtistAndSong() {
        val result = ArtistExtractor.extract("周杰伦 - 晴天 (伴奏)")
        assertEquals("周杰伦", result.artist)
        assertEquals("晴天", result.songName)
    }

    @Test
    fun vocalSplitDetector_mergesPairedOffVocalAndOnVocalPages() {
        val pages = listOf(
            VideoPageInfo(cid = 101L, page = 1, part = "晴天 原唱", duration = 260),
            VideoPageInfo(cid = 102L, page = 2, part = "晴天 伴奏", duration = 260)
        )
        val parsed = VocalSplitDetector.parsePages("晴天 KTV", pages)
        assertEquals(1, parsed.size)
        val entry = parsed.first()
        assertTrue(entry.hasVocalVariants)
        assertEquals(2, entry.offVocalPageNum)
        assertEquals(1, entry.onVocalPageNum)

        // 适配 on_voval / off_vocal 等下划线与拼写变体
        val underscoreTypo = VocalSplitDetector.parsePages(
            "星间飞行 KTV",
            listOf(
                VideoPageInfo(cid = 201L, page = 1, part = "星间飞行_on_voval", duration = 230),
                VideoPageInfo(cid = 202L, page = 2, part = "星间飞行_off_vocal", duration = 230)
            )
        )
        assertEquals(1, underscoreTypo.size)
        assertTrue(underscoreTypo.first().hasVocalVariants)
        assertEquals(1, underscoreTypo.first().onVocalPageNum)
        assertEquals(2, underscoreTypo.first().offVocalPageNum)

        // 适配 无人声 / 带人声，且「无人声」不被误判为 onVocal
        val noVocalCn = VocalSplitDetector.parsePages(
            "红莲华",
            listOf(
                VideoPageInfo(cid = 301L, page = 1, part = "红莲华 无人声", duration = 240),
                VideoPageInfo(cid = 302L, page = 2, part = "红莲华 带人声", duration = 240)
            )
        )
        assertEquals(1, noVocalCn.size)
        assertTrue(noVocalCn.first().hasVocalVariants)
        assertEquals(1, noVocalCn.first().offVocalPageNum)
        assertEquals(2, noVocalCn.first().onVocalPageNum)

        // 含 K-ON! 的多首歌合集不应被误判为 on/off vocal 合并
        val konCompilation = VocalSplitDetector.parsePages(
            "轻音少女全曲",
            listOf(
                VideoPageInfo(cid = 401L, page = 1, part = "K-ON! Don't say lazy", duration = 250),
                VideoPageInfo(cid = 402L, page = 2, part = "K-ON! Cagayake!GIRLS", duration = 245)
            )
        )
        assertEquals(2, konCompilation.size)
        assertFalse(konCompilation.first().hasVocalVariants)
    }

    @Test
    fun vocalSplitDetector_resolvesBv1Zm4y137nuAndMultiPageVariantsAccurately() {
        // 真实案例 BV1Zm4y137nu：P1 未打标原唱，P2 instrumental，P3 live，应将原唱绑到 P1 而非 P2 或 P3
        val bv1Zm4y137nu = VocalSplitDetector.parsePages(
            "【卡拉OK字幕】 彩花の契り 碧蓝幻想角色曲",
            listOf(
                VideoPageInfo(cid = 1290681595L, page = 1, part = "彩花の契り", duration = 275),
                VideoPageInfo(cid = 1290685511L, page = 2, part = "彩花の契り(instrumental)", duration = 275),
                VideoPageInfo(cid = 42600303225L, page = 3, part = "彩花の契り(live)", duration = 275)
            )
        )
        assertEquals(1, bv1Zm4y137nu.size)
        val mainEntry = bv1Zm4y137nu.first()
        assertTrue(mainEntry.hasVocalVariants)
        assertEquals(1, mainEntry.onVocalPageNum)
        assertEquals(2, mainEntry.offVocalPageNum)

        // 4P 含升降调与和声变体时，优先挑选标准原调纯伴奏与标准原唱
        val keyAndChorus = VocalSplitDetector.parsePages(
            "夜に駆ける KTV",
            listOf(
                VideoPageInfo(cid = 501L, page = 1, part = "夜に駆ける (Off Vocal 降2key)", duration = 260),
                VideoPageInfo(cid = 502L, page = 2, part = "夜に駆ける (Off Vocal 带和声)", duration = 260),
                VideoPageInfo(cid = 503L, page = 3, part = "夜に駆ける (Off Vocal)", duration = 260),
                VideoPageInfo(cid = 504L, page = 4, part = "夜に駆ける (On Vocal)", duration = 260)
            )
        )
        assertEquals(1, keyAndChorus.size)
        assertTrue(keyAndChorus.first().hasVocalVariants)
        assertEquals(3, keyAndChorus.first().offVocalPageNum)
        assertEquals(4, keyAndChorus.first().onVocalPageNum)

        // 兼容日语 オフボ / オンボ 与 ボーカルなし / ボーカルあり 标注
        val jpTags = VocalSplitDetector.parsePages(
            "アイドル ニコカラ",
            listOf(
                VideoPageInfo(cid = 601L, page = 1, part = "アイドル オンボ", duration = 215),
                VideoPageInfo(cid = 602L, page = 2, part = "アイドル オフボ", duration = 215)
            )
        )
        assertEquals(1, jpTags.size)
        assertTrue(jpTags.first().hasVocalVariants)
        assertEquals(1, jpTags.first().onVocalPageNum)
        assertEquals(2, jpTags.first().offVocalPageNum)

        // 伴奏+导唱 属于伴奏变体，不应被误判为原唱而把未打标原曲反绑成伴奏
        val guideOffVocal = VocalSplitDetector.parsePages(
            "红莲华",
            listOf(
                VideoPageInfo(cid = 651L, page = 1, part = "红莲华", duration = 240),
                VideoPageInfo(cid = 652L, page = 2, part = "红莲华 (伴奏+导唱)", duration = 240)
            )
        )
        assertEquals(1, guideOffVocal.size)
        assertTrue(guideOffVocal.first().hasVocalVariants)
        assertEquals(1, guideOffVocal.first().onVocalPageNum)
        assertEquals(2, guideOffVocal.first().offVocalPageNum)

        // 3P 全为不同调性的纯伴奏视频：不应伪造指向伴奏的「原唱」按钮
        val allOffVocal = VocalSplitDetector.parsePages(
            "晴天 伴奏合集",
            listOf(
                VideoPageInfo(cid = 701L, page = 1, part = "晴天 原调伴奏", duration = 260),
                VideoPageInfo(cid = 702L, page = 2, part = "晴天 降2key伴奏", duration = 260),
                VideoPageInfo(cid = 703L, page = 3, part = "晴天 升2key伴奏", duration = 260)
            )
        )
        assertEquals(3, allOffVocal.size)
        assertTrue(allOffVocal.none { it.hasVocalVariants })

        // 多首不同歌曲的 3P 合集（其中一首恰好含 instrumental）不应误合并
        val multiSongCompilation = VocalSplitDetector.parsePages(
            "动漫歌曲精选",
            listOf(
                VideoPageInfo(cid = 801L, page = 1, part = "红莲华", duration = 240),
                VideoPageInfo(cid = 802L, page = 2, part = "青鸟 (instrumental)", duration = 215),
                VideoPageInfo(cid = 803L, page = 3, part = "残酷天使的行动纲领", duration = 245)
            )
        )
        assertEquals(3, multiSongCompilation.size)
        assertTrue(multiSongCompilation.none { it.hasVocalVariants })
    }

    @Test
    fun duplicateDetector_groupsSameNormalizedSongTitle() {
        val songA = SongEntity(
            id = 1L,
            bvid = "BV1xx",
            pageNum = 1,
            cid = 1L,
            partTitle = "晴天 (Off Vocal)",
            duration = 250,
            cleanSongName = "晴天",
            cleanArtist = "周杰伦",
            language = SongLanguage.MANDARIN.label
        )
        val songB = SongEntity(
            id = 2L,
            bvid = "BV2yy",
            pageNum = 1,
            cid = 2L,
            partTitle = "晴天 KTV伴奏",
            duration = 255,
            cleanSongName = "晴天",
            cleanArtist = "周杰伦",
            language = SongLanguage.MANDARIN.label
        )
        val distinct = SongEntity(
            id = 3L,
            bvid = "BV3zz",
            pageNum = 1,
            cid = 3L,
            partTitle = "夜曲",
            duration = 230,
            cleanSongName = "夜曲",
            cleanArtist = "周杰伦",
            language = SongLanguage.MANDARIN.label
        )

        val grouped = DuplicateDetector.assignDuplicateGroups(listOf(songA, songB, distinct))
        assertNotNull(grouped[0].duplicateGroupId)
        assertEquals(grouped[0].duplicateGroupId, grouped[1].duplicateGroupId)
        assertNull(grouped[2].duplicateGroupId)
    }

    @Test
    fun homeFilterSongs_appliesQuickFilterLanguageAndSearchQuery() {
        val items = listOf(
            sampleSongItem(id = 1L, name = "红莲华", artist = "LiSA", lang = SongLanguage.JAPANESE.label, isStarred = true, hasVocal = true, minCat = "鬼灭之刃"),
            sampleSongItem(id = 2L, name = "晴天", artist = "周杰伦", lang = SongLanguage.MANDARIN.label, isStarred = true, dupGroup = 1),
            sampleSongItem(id = 3L, name = "Numb", artist = "Linkin Park", lang = SongLanguage.ENGLISH.label)
        )

        val starredJapanese = HomeViewModel.filterSongs(
            allSongs = items,
            query = "鬼灭",
            filter = QuickFilter.STARRED,
            language = SongLanguage.JAPANESE
        )
        assertEquals(listOf(1L), starredJapanese.map { it.id })

        val vocalOnly = HomeViewModel.filterSongs(
            allSongs = items,
            query = "",
            filter = QuickFilter.VOCAL_SPLIT,
            language = null
        )
        assertEquals(listOf(1L), vocalOnly.map { it.id })
    }

    @Test
    fun categoryCollectDescendantIds_performsBreadthFirstTraversal() {
        val categories = listOf(
            CategoryWithCount(id = 1L, name = "动漫", type = "ip", parentId = null, iconEmoji = null, sortOrder = 0, songCount = 5),
            CategoryWithCount(id = 2L, name = "命运", type = "ip", parentId = 1L, iconEmoji = null, sortOrder = 0, songCount = 3),
            CategoryWithCount(id = 3L, name = "FSN", type = "ip", parentId = 2L, iconEmoji = null, sortOrder = 0, songCount = 2),
            CategoryWithCount(id = 4L, name = "游戏", type = "ip", parentId = null, iconEmoji = null, sortOrder = 1, songCount = 4)
        )
        val ids = CategoryViewModel.collectDescendantIds(1L, categories)
        assertEquals(listOf(1L, 2L, 3L), ids)

        // 验证高达子条目严格按播出时间顺序排序（而非按曲目数或字母顺序）
        val gundamChildren = listOf(
            CategoryWithCount(id = 10L, name = "机动战士高达 水星的魔女", type = "ip", parentId = 99L, iconEmoji = null, sortOrder = 0, songCount = 20),
            CategoryWithCount(id = 11L, name = "高达G之复国运动", type = "ip", parentId = 99L, iconEmoji = null, sortOrder = 0, songCount = 2),
            CategoryWithCount(id = 12L, name = "机动战士Z高达", type = "ip", parentId = 99L, iconEmoji = null, sortOrder = 0, songCount = 5),
            CategoryWithCount(id = 13L, name = "机动战士高达SEED", type = "ip", parentId = 99L, iconEmoji = null, sortOrder = 0, songCount = 15),
            CategoryWithCount(id = 14L, name = "机动战士高达 GQuuuuuuX", type = "ip", parentId = 99L, iconEmoji = null, sortOrder = 0, songCount = 8)
        )
        val sorted = sortSubCategoriesForParent("机动战士高达", gundamChildren)
        assertEquals(
            listOf(
                "机动战士Z高达",
                "机动战士高达SEED",
                "高达G之复国运动",
                "机动战士高达 水星的魔女",
                "机动战士高达 GQuuuuuuX"
            ),
            sorted.map { it.name }
        )
    }

    @Test
    fun categoryOverview_promotesQualifyingArtistsAndSortsMixedBySongCountDesc() {
        val categories = listOf(
            CategoryWithCount(id = 1L, name = "动漫IP", type = "ip", parentId = null, iconEmoji = null, sortOrder = 0, songCount = 0),
            CategoryWithCount(id = 2L, name = "子企划", type = "ip", parentId = 1L, iconEmoji = null, sortOrder = 0, songCount = 5),
            CategoryWithCount(id = 3L, name = "小众IP", type = "ip", parentId = null, iconEmoji = null, sortOrder = 1, songCount = 2),
            CategoryWithCount(id = 4L, name = "空分类IP", type = "ip", parentId = null, iconEmoji = null, sortOrder = 2, songCount = 0)
        )

        val uncategorized = listOf(
            // 同歌手不同视频 2首 -> 应升格
            sampleSongItem(id = 10L, bvid = "BV_A1", name = "红莲华", artist = "LiSA", lang = SongLanguage.JAPANESE.label),
            sampleSongItem(id = 11L, bvid = "BV_A2", name = "炎", artist = "lisa ", lang = SongLanguage.JAPANESE.label),
            // 同歌手同视频 2分P -> 不足 3 首也不跨越视频，留在未分类
            sampleSongItem(id = 20L, bvid = "BV_B1", pageNum = 1, name = "歌B1", artist = "双P歌手", lang = SongLanguage.MANDARIN.label),
            sampleSongItem(id = 21L, bvid = "BV_B1", pageNum = 2, name = "歌B2", artist = "双P歌手", lang = SongLanguage.MANDARIN.label),
            // 同歌手同视频 3分P -> 满足 >= 3 条，应升格（且排在 2 首的小众IP之前）
            sampleSongItem(id = 30L, bvid = "BV_C1", pageNum = 1, name = "歌C1", artist = "三P歌手", lang = SongLanguage.MANDARIN.label),
            sampleSongItem(id = 31L, bvid = "BV_C1", pageNum = 2, name = "歌C2", artist = "三P歌手", lang = SongLanguage.MANDARIN.label),
            sampleSongItem(id = 32L, bvid = "BV_C1", pageNum = 3, name = "歌C3", artist = "三P歌手", lang = SongLanguage.MANDARIN.label),
            // 多人完整字符串不拆分，单首保留未分类；空歌手保留未分类
            sampleSongItem(id = 40L, bvid = "BV_D1", name = "合唱曲", artist = "周杰伦 / 费玉清", lang = SongLanguage.MANDARIN.label),
            sampleSongItem(id = 41L, bvid = "BV_E1", name = "无名曲", artist = null, lang = SongLanguage.OTHER.label)
        )

        val overview = buildCategoryOverview(categories, uncategorized)

        // 排序验证：动漫IP(5) > 三P歌手(3) > LiSA(2) vs 小众IP(2, 名称升序排序)
        assertEquals(4, overview.rootEntries.size)
        assertTrue(overview.rootEntries[0] is CategoryDisplayEntry.IpCategory)
        assertEquals(5, overview.rootEntries[0].songCount)
        assertTrue(overview.rootEntries[1] is CategoryDisplayEntry.ArtistCategory)
        assertEquals("三P歌手", overview.rootEntries[1].sortName)
        assertEquals(3, overview.rootEntries[1].songCount)

        val twoCountNames = overview.rootEntries.drop(2).map { it.sortName to it.songCount }
        assertTrue(twoCountNames.contains("LiSA" to 2))
        assertTrue(twoCountNames.contains("小众IP" to 2))

        // 升格曲目应从未分类中移除，其余留在未分类；曲目数为 0 的「空分类IP」应自动隐藏
        assertEquals(listOf(20L, 21L, 40L, 41L), overview.remainingUncategorized.map { it.id })
        assertFalse(overview.rootEntries.any { it.sortName == "空分类IP" })
        assertFalse(overview.artistBuckets.containsKey("双p歌手"))
        assertTrue(overview.artistBuckets.containsKey("lisa"))
        assertTrue(overview.artistBuckets.containsKey("三p歌手"))

        // 验证编辑分类选择器中，已选中分类无视条目数固定置顶
        val flatSorted = buildFlatSortedCategoryEntries(
            availableCategories = categories,
            selectedCategoryIds = setOf(4L, 3L)
        )
        assertEquals(listOf(3L, 4L, 2L, 1L), flatSorted.map { it.category.id })
    }

    @Test
    fun pickNextRandomSong_excludesCurrentItemButAllowsSiblingSongInSameBvid() {
        val currentWithVocalSplit = sampleSongItem(
            id = 100L,
            bvid = "BV_SAME",
            pageNum = 1,
            name = "晴天",
            artist = "周杰伦",
            lang = SongLanguage.MANDARIN.label,
            hasVocal = true
        )
        val siblingInSameBvid = sampleSongItem(
            id = 101L,
            bvid = "BV_SAME",
            pageNum = 3,
            name = "七里香",
            artist = "周杰伦",
            lang = SongLanguage.MANDARIN.label,
            hasVocal = false
        )
        val candidates = listOf(currentWithVocalSplit, siblingInSameBvid)

        repeat(10) { idx ->
            val picked = pickNextRandomSong(
                candidates = candidates,
                excludeSongId = currentWithVocalSplit.id,
                random = Random(idx)
            )
            assertNotNull(picked)
            assertNotEquals(currentWithVocalSplit.id, picked!!.id)
            assertEquals(siblingInSameBvid.id, picked.id)
        }
    }

    @Test
    fun biliPlayerLauncher_and_defaultTap_respectVocalVariantPagesWithoutCidConflict() {
        // 模拟 P1 为原唱、P2 为伴奏的双版本条目（主 pageNum/cid 记录的是 P2 伴奏）
        val dualVocalSong = sampleSongItem(
            id = 200L,
            bvid = "BV_DUAL",
            pageNum = 2,
            name = "鸟之诗",
            artist = "Lia",
            lang = SongLanguage.JAPANESE.label,
            hasVocal = true
        )

        // 点击歌曲名/默认播放：应默认跳转原唱分P (P1)
        val defaultPage = resolveDefaultPlayPage(dualVocalSong)
        assertEquals(1, defaultPage)

        val onVocalPlan = BiliPlayerLauncher.buildLaunchPlan(dualVocalSong, defaultPage)
        assertEquals(1, onVocalPlan.pageNum)
        assertEquals(0L, onVocalPlan.matchedCid)
        assertFalse(onVocalPlan.schemeUrl.contains("cid="))
        assertTrue(onVocalPlan.schemeUrl.contains("?p=1&page=1"))
        assertEquals("https://www.bilibili.com/video/BV_DUAL?p=1", onVocalPlan.webUrl)

        // 点击“伴奏”标签：应跳转伴奏分P (P2) 且保留匹配的 cid
        val offVocalPlan = BiliPlayerLauncher.buildLaunchPlan(dualVocalSong, dualVocalSong.offVocalPageNum)
        assertEquals(2, offVocalPlan.pageNum)
        assertEquals(dualVocalSong.cid, offVocalPlan.matchedCid)
        assertTrue(offVocalPlan.schemeUrl.contains("?p=2&page=2&cid=${dualVocalSong.cid}"))
        assertEquals("https://www.bilibili.com/video/BV_DUAL?p=2", offVocalPlan.webUrl)
    }

    @Test
    fun deduplicateSongsById_removesDuplicateSongIdsWhilePreservingOrder() {
        val song1 = sampleSongItem(id = 10L, name = "晴天", artist = "周杰伦", lang = SongLanguage.MANDARIN.label)
        val song2 = sampleSongItem(id = 20L, name = "七里香", artist = "周杰伦", lang = SongLanguage.MANDARIN.label)
        val song1Again = sampleSongItem(id = 10L, name = "晴天", artist = "周杰伦", lang = SongLanguage.MANDARIN.label)

        val deduped = deduplicateSongsById(listOf(song1, song2, song1Again))
        assertEquals(listOf(10L, 20L), deduped.map { it.id })
    }

    @Test
    fun allFoldersAggregator_deduplicatesByBvidPreferringManualAndNewestSync() {
        val f1Manual = sampleSongItem(
            id = 101L,
            bvid = "BV_SHARED",
            name = "晴天(精修)",
            artist = "周杰伦",
            lang = SongLanguage.MANDARIN.label,
            mediaId = 100L,
            isManuallyEdited = true,
            isStarred = true,
            favTime = 1000L
        )
        val f2UneditedP1 = sampleSongItem(
            id = 201L,
            bvid = "BV_SHARED",
            pageNum = 1,
            name = "晴天",
            artist = "周杰伦",
            lang = SongLanguage.MANDARIN.label,
            mediaId = 200L,
            favTime = 2000L
        )
        val f2UneditedP2 = sampleSongItem(
            id = 202L,
            bvid = "BV_SHARED",
            pageNum = 2,
            name = "晴天 Part2",
            artist = "周杰伦",
            lang = SongLanguage.MANDARIN.label,
            mediaId = 200L,
            favTime = 2000L
        )

        val f1SyncOld = sampleSongItem(
            id = 105L,
            bvid = "BV_SYNC",
            name = "夜曲",
            artist = "周杰伦",
            lang = SongLanguage.MANDARIN.label,
            mediaId = 100L,
            favTime = 1500L
        )
        val f2SyncNew = sampleSongItem(
            id = 205L,
            bvid = "BV_SYNC",
            name = "夜曲",
            artist = "周杰伦",
            lang = SongLanguage.MANDARIN.label,
            mediaId = 200L,
            favTime = 1500L
        )

        val f1Only = sampleSongItem(
            id = 110L,
            bvid = "BV_ONLY1",
            name = "稻香",
            artist = "周杰伦",
            lang = SongLanguage.MANDARIN.label,
            mediaId = 100L
        )

        val deduped = AllFoldersAggregator.deduplicateSongsAcrossFolders(
            allSongs = listOf(f1Manual, f2UneditedP1, f2UneditedP2, f1SyncOld, f2SyncNew, f1Only),
            videoLastSyncByKey = mapOf(
                (100L to "BV_SYNC") to 1000L,
                (200L to "BV_SYNC") to 5000L
            )
        )

        assertEquals(setOf(101L, 205L, 110L), deduped.map { it.id }.toSet())
    }

    @Test
    fun allFoldersAggregator_mergesSamePathIpTreesAndAvoidsDoubleCountingDuplicates() {
        val catRoot1 = CategoryEntity(id = 1L, mediaId = 100L, name = "偶像大师", type = "ip", parentId = null)
        val catChild1 = CategoryEntity(id = 2L, mediaId = 100L, name = "灰姑娘女孩", type = "ip", parentId = 1L)
        val catRoot2 = CategoryEntity(id = 10L, mediaId = 200L, name = "偶像大师", type = "ip", parentId = null)
        val catChild2 = CategoryEntity(id = 20L, mediaId = 200L, name = "灰姑娘女孩", type = "ip", parentId = 10L)

        val s1Winner = sampleSongItem(
            id = 101L,
            bvid = "BV_DUP",
            name = "Star!!",
            artist = null,
            lang = SongLanguage.JAPANESE.label,
            mediaId = 100L
        )
        val s2Unique = sampleSongItem(
            id = 210L,
            bvid = "BV_F2",
            name = "お願い！シンデレラ",
            artist = null,
            lang = SongLanguage.JAPANESE.label,
            mediaId = 200L
        )
        val s3Uncat = sampleSongItem(
            id = 220L,
            bvid = "BV_UNCAT",
            name = "晴天",
            artist = "周杰伦",
            lang = SongLanguage.MANDARIN.label,
            mediaId = 200L
        )

        val joins = listOf(
            SongCategoryJoin(songId = 101L, categoryId = 2L, isAutoAssigned = true),
            SongCategoryJoin(songId = 201L, categoryId = 20L, isAutoAssigned = true), // loser from f2 should not count
            SongCategoryJoin(songId = 210L, categoryId = 20L, isAutoAssigned = true)
        )

        val deduped = listOf(s1Winner, s2Unique, s3Uncat)
        val merged = AllFoldersAggregator.buildMergedCategoryData(
            dedupedSongs = deduped,
            allCategories = listOf(catRoot1, catChild1, catRoot2, catChild2),
            allJoins = joins
        )

        // Merged into 2 nodes (root + child) instead of 4
        assertEquals(2, merged.categoriesWithCount.size)
        val mergedChild = merged.categoriesWithCount.first { it.name == "灰姑娘女孩" }
        assertEquals(2, mergedChild.songCount)
        assertEquals(listOf(220L), merged.uncategorizedSongs.map { it.id })

        val rawIds = merged.canonicalToRawCategoryIds[mergedChild.id].orEmpty()
        val matched = AllFoldersAggregator.filterSongsForCategoryIds(rawIds, deduped, joins)
        assertEquals(setOf(101L, 210L), matched.map { it.id }.toSet())
    }

    @Test
    fun dlnaProtocolHelper_parsesSsdpHeadersDeviceDescriptionAndBuildsEscapedDidlSoap() {
        val rawSsdp = """
            HTTP/1.1 200 OK
            LOCATION: http://192.168.1.88:49152/description.xml
            ST: urn:schemas-upnp-org:service:AVTransport:1
            USN: uuid:tv-1234::urn:schemas-upnp-org:service:AVTransport:1
        """.trimIndent()
        val headers = DlnaProtocolHelper.parseSsdpHeaders(rawSsdp)
        assertEquals("http://192.168.1.88:49152/description.xml", headers["LOCATION"])
        assertEquals("urn:schemas-upnp-org:service:AVTransport:1", headers["ST"])

        val deviceXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>客厅小米电视</friendlyName>
                <UDN>uuid:mi-tv-88</UDN>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                    <controlURL>/upnp/control/render</controlURL>
                  </service>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>/upnp/control/avtransport</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()
        val device = DlnaProtocolHelper.parseDeviceDescriptionXml(
            xml = deviceXml,
            locationUrl = "http://192.168.1.88:49152/description.xml"
        )
        assertNotNull(device)
        assertEquals("客厅小米电视", device!!.friendlyName)
        assertEquals("uuid:mi-tv-88", device.udn)
        assertEquals("http://192.168.1.88:49152/upnp/control/avtransport", device.avTransportControlUrl)

        val didl = DlnaProtocolHelper.buildDidlLiteMetadata(
            title = "Gimme & <Star>'s",
            artist = "A&B",
            streamUrl = "http://upos-sz-mirrorali.bilivideo.com/a.mp4?k=1&v=2",
            dateIso = "2026-11-23T08:00:00Z"
        )
        assertTrue(didl.contains("<dc:title>Gimme &amp; &lt;Star&gt;&#39;s</dc:title>"))
        assertTrue(didl.contains("<upnp:artist>A&amp;B</upnp:artist>"))
        assertTrue(didl.contains("<dc:date>2026-11-23T08:00:00Z</dc:date>"))
        assertTrue(didl.contains("protocolInfo=\"http-get:*:*:*\""))
        assertTrue(didl.contains("http://upos-sz-mirrorali.bilivideo.com/a.mp4?k=1&amp;v=2"))

        val soapSet = DlnaProtocolHelper.buildSetAvTransportUriSoap(
            streamUrl = "http://upos-sz-mirrorali.bilivideo.com/a.mp4?k=1&v=2",
            title = "Test & TV",
            artist = null,
            dateIso = "2026-11-23T08:00:00Z"
        )
        assertTrue(soapSet.contains("standalone=\"yes\""))
        assertTrue(soapSet.contains("<CurrentURIMetaData>&lt;DIDL-Lite"))
        assertFalse(soapSet.contains("<CurrentURIMetaData><DIDL-Lite"))
        assertTrue(soapSet.contains("Test &amp;amp; TV"))
        assertTrue(soapSet.contains("&lt;upnp:artist&gt;unknow&lt;/upnp:artist&gt;"))

        val leboXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <URLBase>http://192.168.1.99:54321</URLBase>
              <device>
                <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
                <friendlyName>乐播投屏</friendlyName>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>_urn:schemas-upnp-org:service:AVTransport_control</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()
        val leboDevice = DlnaProtocolHelper.parseDeviceDescriptionXml(
            xml = leboXml,
            locationUrl = "http://192.168.1.99:54321/description.xml"
        )
        assertNotNull(leboDevice)
        assertEquals(
            "http://192.168.1.99:54321/_urn:schemas-upnp-org:service:AVTransport_control",
            leboDevice!!.avTransportControlUrl
        )

        val soap = DlnaProtocolHelper.buildSoapEnvelope(
            action = "Play",
            bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>"
        )
        assertTrue(soap.contains("<u:Play xmlns:u=\"urn:schemas-upnp-org:service:AVTransport:1\">"))
        assertTrue(soap.contains("<Speed>1</Speed>"))
    }

    @Test
    fun castQualityPreference_and_canModifyRemoteFolder_rulesWorkAsExpected() {
        assertEquals(CastQualityPreference.AUTO, CastQualityPreference.fromStoredName(null))
        assertEquals(CastQualityPreference.AUTO, CastQualityPreference.fromStoredName("INVALID"))
        assertEquals(CastQualityPreference.AUTO, CastQualityPreference.fromStoredName("Q_1080P"))
        assertEquals(CastQualityPreference.Q_360P, CastQualityPreference.fromStoredName("Q_480P"))
        assertEquals(64, CastQualityPreference.fromStoredName("Q_720P").targetQn)
        assertEquals(16, CastQualityPreference.fromStoredName("Q_360P").targetQn)
        assertEquals(listOf("自动", "720P", "360P"), CastQualityPreference.entries.map { it.label })

        val validCookie = "SESSDATA=aaa; bili_jct=bbb; DedeUserID=10086"
        assertTrue(
            BiliAuthRepository.canModifyRemoteFolder(
                folderCreatorMid = 10086L,
                cookie = validCookie,
                currentUserMid = 10086L,
                isCookieExpired = false
            )
        )
        // 非本人创建的订阅收藏夹不允许远端写操作
        assertFalse(
            BiliAuthRepository.canModifyRemoteFolder(
                folderCreatorMid = 99999L,
                cookie = validCookie,
                currentUserMid = 10086L,
                isCookieExpired = false
            )
        )
        // 缺少 bili_jct 或已过期时禁止
        assertFalse(
            BiliAuthRepository.canModifyRemoteFolder(
                folderCreatorMid = 10086L,
                cookie = "SESSDATA=aaa",
                currentUserMid = 10086L,
                isCookieExpired = false
            )
        )
        assertFalse(
            BiliAuthRepository.canModifyRemoteFolder(
                folderCreatorMid = 10086L,
                cookie = validCookie,
                currentUserMid = 10086L,
                isCookieExpired = true
            )
        )
    }

    @Test
    fun homeViewModel_sortSongs_supportsFavoriteNameCategoryAndDurationWithReverse() {
        val categories = listOf(
            CategoryWithCount(id = 1L, name = "大IP", type = "ip", parentId = null, iconEmoji = null, sortOrder = 0, songCount = 5, mediaId = 100L),
            CategoryWithCount(id = 2L, name = "小IP", type = "ip", parentId = null, iconEmoji = null, sortOrder = 0, songCount = 2, mediaId = 100L)
        )
        val sIpBig = sampleSongItem(id = 1L, name = "晴天", artist = "A", lang = SongLanguage.MANDARIN.label, minCat = "大IP", favTime = 500L).copy(duration = 240)
        val sArtist1 = sampleSongItem(id = 2L, name = "红莲华", artist = "LiSA", lang = SongLanguage.JAPANESE.label, bvid = "BV_L1", minCat = null, favTime = 400L).copy(duration = 180)
        val sArtist2 = sampleSongItem(id = 3L, name = "炎", artist = "LiSA", lang = SongLanguage.JAPANESE.label, bvid = "BV_L2", minCat = null, favTime = 300L).copy(duration = 210)
        val sArtist3 = sampleSongItem(id = 4L, name = "Catch the Moment", artist = "LiSA", lang = SongLanguage.JAPANESE.label, bvid = "BV_L3", minCat = null, favTime = 200L).copy(duration = 260)
        val sIpSmall = sampleSongItem(id = 5L, name = "白日", artist = "B", lang = SongLanguage.JAPANESE.label, minCat = "小IP", favTime = 150L).copy(duration = 300)
        val sUncat = sampleSongItem(id = 6L, name = "零散曲", artist = "路人歌手", lang = SongLanguage.MANDARIN.label, bvid = "BV_U1", minCat = null, favTime = 100L).copy(duration = 150)

        val all = listOf(sIpBig, sArtist1, sArtist2, sArtist3, sIpSmall, sUncat)

        // 1. 收藏顺序（默认倒序=原顺序，正序=最早收藏在前）
        assertEquals(
            all.map { it.id },
            HomeViewModel.sortSongs(all, all, categories, SongSortState(SongSortOption.FAVORITE_ORDER, ascending = false)).map { it.id }
        )
        assertEquals(
            listOf(6L, 5L, 4L, 3L, 2L, 1L),
            HomeViewModel.sortSongs(all, all, categories, SongSortState(SongSortOption.FAVORITE_ORDER, ascending = true)).map { it.id }
        )

        // 2. 时长正序 / 倒序
        assertEquals(
            listOf(6L, 2L, 3L, 1L, 4L, 5L),
            HomeViewModel.sortSongs(all, all, categories, SongSortState(SongSortOption.DURATION, ascending = true)).map { it.id }
        )
        assertEquals(
            listOf(5L, 4L, 1L, 3L, 2L, 6L),
            HomeViewModel.sortSongs(all, all, categories, SongSortState(SongSortOption.DURATION, ascending = false)).map { it.id }
        )

        // 3. 歌曲名正序 / 倒序（英文/汉字拼音排序，倒序恰好相反）
        val nameAsc = HomeViewModel.sortSongs(all, all, categories, SongSortState(SongSortOption.SONG_NAME, ascending = true)).map { it.id }
        val nameDesc = HomeViewModel.sortSongs(all, all, categories, SongSortState(SongSortOption.SONG_NAME, ascending = false)).map { it.id }
        assertEquals(4L, nameAsc.first()) // "Catch the Moment" 排在汉字前
        assertEquals(nameAsc.reversed(), nameDesc)

        // 4. 分类名（与分类页一致：大IP(5) > LiSA升格歌手分类(3) > 小IP(2) > 未分类；倒序时分类反转，未分类仍在末尾）
        val catAsc = HomeViewModel.sortSongs(all, all, categories, SongSortState(SongSortOption.CATEGORY, ascending = true)).map { it.id }
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), catAsc)
        val catDesc = HomeViewModel.sortSongs(all, all, categories, SongSortState(SongSortOption.CATEGORY, ascending = false)).map { it.id }
        assertEquals(listOf(5L, 2L, 3L, 4L, 1L, 6L), catDesc)

        // 5. 排序项下拉全称与主界面筛选栏简称映射
        assertEquals("收藏顺序", SongSortOption.FAVORITE_ORDER.title)
        assertEquals("收藏", SongSortOption.FAVORITE_ORDER.chipTitle)
        assertEquals("歌曲名", SongSortOption.SONG_NAME.title)
        assertEquals("曲名", SongSortOption.SONG_NAME.chipTitle)
        assertEquals("分类名", SongSortOption.CATEGORY.title)
        assertEquals("分类", SongSortOption.CATEGORY.chipTitle)
        assertEquals("时长", SongSortOption.DURATION.title)
        assertEquals("时长", SongSortOption.DURATION.chipTitle)
    }

    @Test
    fun defaultVocalTrack_and_enhancedSearch_and_errorFormatter_and_dlnaHelpersWorkAsExpected() {
        val dualVocalSong = sampleSongItem(
            id = 300L,
            bvid = "BV1AB411c7mD",
            pageNum = 2,
            name = "アイドル",
            artist = "YOASOBI",
            lang = SongLanguage.JAPANESE.label,
            hasVocal = true
        )
        // 默认原唱 & 切换默认伴奏
        assertEquals(DefaultVocalTrack.ON_VOCAL, DefaultVocalTrack.fromStoredName(null))
        assertEquals(1, resolveDefaultPlayPage(dualVocalSong, DefaultVocalTrack.ON_VOCAL))
        assertEquals(2, resolveDefaultPlayPage(dualVocalSong, DefaultVocalTrack.OFF_VOCAL))

        // 搜索增强：多词空格组合、平/片假名互通、BV号匹配
        val songs = listOf(dualVocalSong)
        assertEquals(1, HomeViewModel.filterSongs(songs, "yoasobi あいどる", QuickFilter.ALL, null).size)
        assertEquals(1, HomeViewModel.filterSongs(songs, "BV1AB411c7mD", QuickFilter.ALL, null).size)
        assertEquals(0, HomeViewModel.filterSongs(songs, "yoasobi 不存在", QuickFilter.ALL, null).size)

        // 错误信息清理：不向用户泄露原始 HTML
        val htmlErr = UserErrorFormatter.formatHttpError(502, "<html><body>Bad Gateway</body></html>")
        assertFalse(htmlErr.contains("<html"))
        assertTrue(htmlErr.contains("502"))

        // DLNA RenderingControl 解析与时长/时间戳工具
        val deviceXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>测试电视</friendlyName>
                <UDN>uuid:test-tv-1</UDN>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                    <controlURL>/upnp/control/render</controlURL>
                  </service>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>/upnp/control/avtransport</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()
        val parsed = DlnaProtocolHelper.parseDeviceDescriptionXml(deviceXml, "http://192.168.1.10:49152/desc.xml")
        assertNotNull(parsed)
        assertEquals("http://192.168.1.10:49152/upnp/control/render", parsed!!.renderingControlUrl)
        assertEquals("0:03:25", DlnaProtocolHelper.formatDlnaTime(205))
        assertEquals(205, DlnaProtocolHelper.parseDlnaTimeToSeconds("00:03:25"))
        val didlWithDuration = DlnaProtocolHelper.buildDidlLiteMetadata(
            title = "Song",
            artist = "Singer",
            streamUrl = "http://example.com/a.mp4",
            durationMs = 205_000L
        )
        assertTrue(didlWithDuration.contains("duration=\"0:03:25\""))
    }

    @Test
    fun historyDateGrouping_insertsDateHeadersAndFormatsTimes() {
        val tz = TimeZone.getTimeZone("Asia/Tokyo")
        fun ts(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long {
            return Calendar.getInstance(tz).apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, second)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }

        val now = ts(2026, 1, 1, 15, 0, 30)
        val s1 = sampleSongItem(id = 1L, name = "Song1", artist = "A", lang = SongLanguage.JAPANESE.label)
        val s2 = sampleSongItem(id = 2L, name = "Song2", artist = "A", lang = SongLanguage.JAPANESE.label)
        val s3 = sampleSongItem(id = 3L, name = "Song3", artist = "B", lang = SongLanguage.MANDARIN.label)
        val s4 = sampleSongItem(id = 4L, name = "Song4", artist = "C", lang = SongLanguage.ENGLISH.label)

        val grouped = groupHistorySongsByDate(
            songs = listOf(s1, s2, s3, s4),
            playedAtMap = mapOf(
                1L to ts(2026, 1, 1, 15, 0, 0),   // 今天 (30s ago -> 刚刚)
                2L to ts(2026, 1, 1, 10, 15, 0),  // 今天 (10:15)
                3L to ts(2025, 12, 31, 22, 40, 0), // 跨年昨天 (昨天, 22:40)
                4L to ts(2025, 11, 5, 9, 5, 0)    // 去年其他日期 (2025年11月5日, 09:05)
            ),
            nowMs = now,
            timeZone = tz
        )

        val headers = grouped.filterIsInstance<HistoryListItem.DateHeader>()
        assertEquals(listOf("今天", "昨天", "2025年11月5日"), headers.map { it.label })
        assertEquals(listOf(2, 1, 1), headers.map { it.count })

        val entries = grouped.filterIsInstance<HistoryListItem.SongEntry>()
        assertEquals(listOf("刚刚", "10:15", "22:40", "09:05"), entries.map { it.timeLabel })
        assertEquals(7, grouped.size)
    }

    private fun sampleSongItem(
        id: Long,
        name: String,
        artist: String?,
        lang: String,
        bvid: String = "BV$id",
        pageNum: Int = 1,
        isStarred: Boolean = false,
        hasVocal: Boolean = false,
        dupGroup: Int? = null,
        minCat: String? = null,
        mediaId: Long = 0L,
        isManuallyEdited: Boolean = false,
        favTime: Long = 1700000000L
    ) = SongItem(
        id = id,
        mediaId = mediaId,
        bvid = bvid,
        pageNum = pageNum,
        cid = id * 10,
        partTitle = name,
        duration = 200,
        cleanSongName = name,
        cleanArtist = artist,
        language = lang,
        isManuallyEdited = isManuallyEdited,
        duplicateGroupId = dupGroup,
        isStarred = isStarred,
        hasVocalVariants = hasVocal,
        offVocalPageNum = if (hasVocal) 2 else null,
        onVocalPageNum = if (hasVocal) 1 else null,
        videoTitle = name,
        videoCoverUrl = "",
        upperName = "UP",
        pageCount = if (hasVocal) 2 else 1,
        favTime = favTime,
        minCategoryName = minCat
    )
}
