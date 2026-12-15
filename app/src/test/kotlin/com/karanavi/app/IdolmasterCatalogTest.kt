package com.karanavi.app

import com.karanavi.app.domain.classifier.IdolmasterCatalog
import com.karanavi.app.domain.model.SongLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IdolmasterCatalogTest {

    private fun loadRealCatalog(): IdolmasterCatalog {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        )
        val assetsDir = candidates.firstOrNull { File(it, "idolmaster_songs.csv").exists() }
            ?: error("Could not locate assets directory from ${File(".").absolutePath}")

        return File(assetsDir, "idolmaster_songs.csv").inputStream().use { songs ->
            File(assetsDir, "idolmaster_cv.csv").inputStream().use { cvs ->
                IdolmasterCatalog.loadFromStreams(songs, cvs)
            }
        }
    }

    @Test
    fun loadCatalog_readsAllRowsAndFormatsCharacterWithCv() {
        val catalog = loadRealCatalog()
        assertEquals(2080, catalog.size)

        val aoiTori = catalog.match(
            partTitle = "【ニコカラ】蒼い鳥 [off vocal]",
            videoTitle = "【ニコカラ】蒼い鳥 [off vocal]",
            tags = listOf("アイマス")
        )
        assertNotNull(aoiTori)
        assertEquals("蒼い鳥", aoiTori!!.songName)
        assertEquals("如月千早(CV:今井麻美)", aoiTori.originalArtist)
        assertEquals(listOf(listOf("偶像大师")), aoiTori.ipPaths)
        assertFalse(aoiTori.isCover)

        val positive = catalog.match(
            partTitle = "ポジティブ！",
            videoTitle = "ポジティブ！ - 双海亜美 / 双海真美",
            tags = listOf("765")
        )
        assertNotNull(positive)
        assertEquals("双海亜美(CV:下田麻美)、双海真美(CV:下田麻美)", positive!!.originalArtist)

        val precog = catalog.match(
            partTitle = "プリコグ",
            videoTitle = "プリコグ / 水谷絵理",
            tags = listOf("偶像大师")
        )
        assertNotNull(precog)
        assertEquals("水谷絵理(CV:花澤香菜)", precog!!.originalArtist)
    }

    @Test
    fun shortCommonTitles_requireImasContext() {
        val catalog = loadRealCatalog()

        val nonImasSnow = catalog.match(
            partTitle = "中岛美嘉 - 雪",
            videoTitle = "【KTV伴奏】中岛美嘉 - 雪",
            tags = listOf("日文歌", "J-POP")
        )
        assertNull(nonImasSnow)

        val imasShort = catalog.match(
            partTitle = "i",
            videoTitle = "【アイマス】i (M@STER VERSION)",
            tags = listOf("偶像大师")
        )
        assertNotNull(imasShort)
        assertEquals("i", imasShort!!.songName)
    }

    @Test
    fun coverDetection_avoidsFalsePositiveOnUndiscoveredAndExtractsCoverArtist() {
        val catalog = loadRealCatalog()

        val undiscovered = catalog.match(
            partTitle = "Undiscovered WORLD",
            videoTitle = "Undiscovered WORLD / 古論クリス",
            tags = listOf("SideM")
        )
        assertNotNull(undiscovered)
        assertFalse(undiscovered!!.isCover)
        assertEquals("古論クリス(CV:駒田航)", undiscovered.originalArtist)
        assertEquals(listOf(listOf("偶像大师", "偶像大师 SideM")), undiscovered.ipPaths)

        val cover = catalog.match(
            partTitle = "【翻唱】蒼い鳥 - 测试唱见",
            videoTitle = "【偶像大师翻唱】蒼い鳥 - 测试唱见",
            tags = listOf("翻唱", "偶像大师")
        )
        assertNotNull(cover)
        assertTrue(cover!!.isCover)
        assertEquals("蒼い鳥", cover.songName)
        assertEquals(
            "测试唱见",
            IdolmasterCatalog.extractCoverArtist(
                partTitle = "【翻唱】蒼い鳥 - 测试唱见",
                videoTitle = "【偶像大师翻唱】蒼い鳥 - 测试唱见",
                knownSongName = cover.songName
            )
        )
    }

    @Test
    fun disambiguatesDuplicateTitlesByBranchHints() {
        val catalog = loadRealCatalog()

        val cgMemories = catalog.match(
            partTitle = "Memories",
            videoTitle = "【デレステ】Memories",
            tags = listOf("偶像大师灰姑娘女孩")
        )
        assertNotNull(cgMemories)
        assertEquals(listOf(listOf("偶像大师", "偶像大师 灰姑娘女孩")), cgMemories!!.ipPaths)

        val shinyKarma = catalog.match(
            partTitle = "Karma",
            videoTitle = "【シャニマス】Karma - 田中摩美々",
            tags = listOf("闪耀色彩")
        )
        assertNotNull(shinyKarma)
        assertEquals(listOf(listOf("偶像大师", "偶像大师 闪耀色彩")), shinyKarma!!.ipPaths)

        val krSong = catalog.match(
            partTitle = "Dream",
            videoTitle = "THE IDOLM@STER.KR - Dream",
            tags = listOf("idolmaster.kr")
        )
        assertNotNull(krSong)
        assertEquals(SongLanguage.KOREAN.label, krSong!!.language)
    }
}
