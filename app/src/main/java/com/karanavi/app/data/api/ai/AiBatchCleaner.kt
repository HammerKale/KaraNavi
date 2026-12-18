package com.karanavi.app.data.api.ai

import com.karanavi.app.data.api.ApiClient
import com.karanavi.app.domain.sync.AiSongCleanerGateway
import com.karanavi.app.domain.sync.CleanedSongResult
import com.karanavi.app.domain.sync.SongCleanInput
import com.karanavi.app.domain.sync.SyncAiConfig
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

typealias SongToClean = SongCleanInput

class AiBatchCleaner(
    private val openAiClient: OpenAiCompatibleClient = OpenAiCompatibleClient()
) : AiSongCleanerGateway {

    override suspend fun cleanBatch(
        config: SyncAiConfig,
        items: List<SongCleanInput>,
        logger: (String) -> Unit
    ): Map<Long, CleanedSongResult> = cleanBatch(
        baseUrl = config.baseUrl,
        apiKey = config.apiKey,
        model = config.model,
        items = items,
        logger = logger
    )
    /**
     * 批量清洗分块列表，支持高度容错解析
     */
    suspend fun cleanBatch(
        baseUrl: String,
        apiKey: String,
        model: String,
        items: List<SongToClean>,
        logger: (String) -> Unit = {}
    ): Map<Long, AiCleanedSong> {
        if (items.isEmpty()) return emptyMap()

        val prompt = buildCleaningPrompt(items)

        logger("Requesting AI clean for ${items.size} items with model $model at $baseUrl")

        val rawResponse = openAiClient.chatCompletion(
            baseUrl = baseUrl,
            apiKey = apiKey,
            model = model,
            prompt = prompt
        )

        if (rawResponse.isNullOrBlank()) {
            logger("AI returned blank response")
            return emptyMap()
        }

        logger("AI response length: ${rawResponse.length}")

        val parsedList = parseAiJsonSafely(rawResponse, logger)
        logger("Successfully parsed ${parsedList.size} items from AI response")
        return parsedList.associateBy { it.id }
    }

    companion object {
        private val json get() = ApiClient.sharedJson

        /**
         * 构造统一的 LLM 曲目清洗提示词（API 自动调用与手动对话式清洗共用）
         */
        fun buildCleaningPrompt(items: List<SongToClean>): String {
        val jsonInput = buildJsonArray {
            items.forEach { item ->
                add(buildJsonObject {
                    put("id", item.id)
                    put("raw", item.rawTitle)
                    if (item.tags.isNotEmpty()) {
                        put("tags", buildJsonArray {
                            item.tags.forEach { add(JsonPrimitive(it)) }
                        })
                    }
                })
            }
        }.toString()

        return """
请根据以下卡拉OK视频的【标题（raw）】和【视频标签（tags）】进行深度数据清洗与结构化提取。

【清洗与提取规则】：
1. 噪声过滤：
   彻底去除所有无关噪声词缀，如【ニコカラ】、【ビリカラ】、【卡拉OK字幕】、【英语卡拉OK】、【纯k投屏】、【纯K投屏】、【自用】、【伴奏】、【KTV】、(P1原声P2伴奏)、2DMV、off vocal、on vocal、instrumental、4K、1080P、无损、自制、压制、搬运、合集、前后特殊修饰符（★、♪、~）等。

2. 歌名识别（song）【重点规则】：
   - 提取纯净正确的曲目原名，去除歌名外层的【】、「」、『』、《》等括号；
   - 【重要】B 站常见用【歌名】直接框住真实曲目的标题格式，遇到连续多个【】或“歌手【歌名】”结构时，切勿把框住歌名的【...】当作噪声删掉，而应准确取出其中的歌名：
     * 示例："【英语卡拉OK】【Remember The Time】 Michael Jackson (P1原声 P2伴奏）" -> song: "Remember The Time", artist: "Michael Jackson"；
     * 示例："鱼韵Sakanaction 【プラトー】KTV字幕自用" -> song: "プラトー", artist: "サカナクション"；
     * 示例："氷渡香名江 2DMV【メタモルフォーゼ】KTV字幕自用" -> song: "メタモルフォーゼ", artist: "氷渡香名江"；
   - 若标题同时含原文歌名与中文译名（如 "魂のルフラン 魂之轮回"、"你的体温 君の体温"），仅保留规范原曲名（"魂のルフラン"、"君の体温"），不要重复拼接；
   - 注意区分国内常见格式（歌手 - 歌名）与日系常见格式（歌名 / 歌手 或 歌名 / P主 feat. 歌手），结合 tags 标签准确认定歌名，切勿将歌名与歌手对调！

3. 歌手/演唱者判定（artist）【重点规则】：
   - 若为角色歌且包含角色名与声优信息，统一规范为【角色名(CV:声优名)】格式（半角括号 + 英文大写 CV:，多人用中文顿号「、」分隔，与本地内置曲库格式保持一致）：
     * 示例：若标题为 "美波(CV:高尾奏音)" 或 "新田美波（cv.洲崎绫）" -> artist 填写 "美波(CV:高尾奏音)" / "新田美波(CV:洲崎绫)"；
     * 示例：若标题为 "松田亜利沙 (CV.村川梨衣) / 矢吹可奈 (CV.木戸衣吹)" -> artist 填写 "松田亜利沙(CV:村川梨衣)、矢吹可奈(CV:木戸衣吹)"；
     * 若标题仅写出角色名但你能确切确认官方声优，可补全为「角色名(CV:声优名)」；若不确定声优则只保留角色名，切勿编造；
   - 若本身为真实流行歌手、声优个人名义、乐队、P主/翻唱或虚拟歌手（如周杰伦、米津玄师、YOASOBI、初音ミク、星街すいせい），保留其真实名义，多人合作时用「、」分隔；
   - 切勿拆散本身含 & 或逗号的单个乐队/组合专有名（如 "Earth, Wind & Fire"、"The Mamas & the Papas" 须保持完整）；
   - 若为未拆分到个人的动画/游戏组合名（如 Poppin'Party、Aqours、≡君彩≡），保留规范组合名；如无法识别任何演唱者则填 null。

4. 所属 IP/企划判定（ip）【重点规则】：
   - 充分利用提供的【tags 标签】与标题线索，识别歌曲所属的动画、游戏、跨媒体企划；不要在 ip 字段外加书名号《》或方括号【】；
   - 【重要】同一作品/企划在本批次内必须使用完全一致的标准全称，且优先对齐以下规范名称，避免产生同名/别名分裂分类：
     * 偶像大师系列："偶像大师"、"偶像大师 百万现场"（【ミリシタ】）、"偶像大师 灰姑娘女孩"（【デレステ】）、"偶像大师 闪耀色彩"、"学园偶像大师"、"偶像大师 星耀季节"、"偶像大师 SideM"、"偶像大师 vα-liv"；
     * 音乐企划/音游："世界计划 多彩舞台"（【プロセカ/PJSK】）、"VOCALOID/初音未来"（含歌姬计划）、"BEMANI音游"（含 BEMANI/beatmania/pop'n/SDVX 等）、"SEGA音游"（含 CHUNITHM/maimai/音击）、"LoveLive!"、"BanG Dream!"、"闪耀路标"；
     * 经典动画/游戏："新世纪福音战士 EVA"、"女神异闻录 Persona"、"SSSS.古立特宇宙"、"天元突破"、"命运石之门"、"机动战士高达"及具体子系列（如 "机动战士Z高达"、"机动战士高达ZZ"、"∀高达"、"机动战士高达0083 星尘的回忆"、"机动战士高达F91"、"机动战士高达 闪光的哈萨维"、"机动战士高达 GQuuuuuuX" 等）；
   - 若纯流行歌曲、独立乐队/歌手作品（如 Queen、サカナクション、相対性理論、Michael Jackson、邓丽君等）无所属动画/游戏 IP，务必填 null，切勿把歌手或乐队名填入 ip。

5. 语言判定（lang）："国语" | "粤语" | "日语" | "韩语" | "英语" | "其他"。

6. 保持 ID 原样：输出中每条记录的 "id" 必须与输入完全一致，切勿自行修改或重新编号。

输入数据：
$jsonInput

请严格只返回以下格式的纯 JSON 对象（不要写 ```json 标记，不要添加任何其他文字）：
{
  "items": [
    { "id": 0, "song": "歌曲名", "artist": "歌手名", "ip": "所属IP", "lang": "日语" }
  ]
}
""".trimIndent()
        }

        /**
         * 强容错 JSON 提取器：
     * 1. 自动剥离 ```json 等 markdown 标记及周围对话说明文字；
     * 2. 兼容单个或连续多个 {"items": [...]} / [...] JSON 块；
     * 3. 兼容 id 字段为整型或字符串；
     * 4. 字段缺失或包含 "null" 字符串时平滑兜底。
     */
    fun parseAiJsonSafely(
        rawText: String,
        logger: (String) -> Unit = {}
    ): List<AiCleanedSong> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val rootElements = extractTopLevelJsonElements(trimmed)
        if (rootElements.isEmpty()) {
            logger("Could not locate JSON block in text")
            return emptyList()
        }

        val results = mutableListOf<AiCleanedSong>()
        for (rootElement in rootElements) {
            when (rootElement) {
                is JsonArray -> {
                    for (element in rootElement) {
                        parseSingleCleanedElement(element)?.let { results.add(it) }
                    }
                }
                is JsonObject -> {
                    val arrayCandidate = rootElement["items"] ?: rootElement["songs"] ?: rootElement["data"]
                    if (arrayCandidate is JsonArray) {
                        for (element in arrayCandidate) {
                            parseSingleCleanedElement(element)?.let { results.add(it) }
                        }
                    } else {
                        // 兼容单条对象及外层容器在末尾截断后退化提取到的完整单条对象
                        parseSingleCleanedElement(rootElement)?.let { results.add(it) }
                    }
                }
                else -> Unit
            }
        }
        return results
    }

    private fun parseSingleCleanedElement(element: JsonElement): AiCleanedSong? {
        if (element !is JsonObject) return null

        val idVal = when (val idElem = element["id"]) {
            is JsonPrimitive -> idElem.content.toLongOrNull() ?: -1L
            else -> -1L
        }

        val songName = when (val sElem = element["song"]) {
            is JsonPrimitive -> sElem.content.trim()
            else -> ""
        }
        if (songName.isBlank() || songName.equals("null", ignoreCase = true)) {
            return null
        }

        fun optionalString(key: String): String? {
            val elem = element[key] as? JsonPrimitive ?: return null
            val str = elem.content.trim()
            return if (str.isEmpty() || str.equals("null", ignoreCase = true)) null else str
        }

        return AiCleanedSong(
            id = idVal,
            song = songName,
            artist = optionalString("artist"),
            ip = optionalString("ip"),
            lang = optionalString("lang")
        )
    }

    /**
     * 单遍 O(N) 预计算括号配对位置，再按顶层 JSON 对象或数组解析（避免重复 parseToJsonElement 及截断时的 O(N^2) 回扫）；
     * 若外层在末尾截断未闭合，会自动下钻提取内部已完整的 JSON 片段。
     */
    private fun extractTopLevelJsonElements(rawText: String): List<JsonElement> {
        val closePositions = computeBalancedClosePositions(rawText)
        if (closePositions.isEmpty()) return emptyList()

        val elements = mutableListOf<JsonElement>()
        var i = 0
        val len = rawText.length

        while (i < len) {
            val startChar = rawText[i]
            if (startChar != '{' && startChar != '[') {
                i++
                continue
            }

            val matchedEnd = closePositions[i]
            if (matchedEnd != null) {
                val candidate = rawText.substring(i, matchedEnd + 1)
                val parsed = try {
                    json.parseToJsonElement(candidate)
                } catch (_: Exception) {
                    null
                }
                if (parsed != null) {
                    elements.add(parsed)
                    i = matchedEnd + 1
                    continue
                }
            }
            i++
        }
        return elements
    }

    private fun computeBalancedClosePositions(text: String): HashMap<Int, Int> {
        val result = HashMap<Int, Int>()
        val openIndexStack = IntArray(64)
        val expectedCloseStack = CharArray(64)
        var stackSize = 0
        var openIdxBuf = openIndexStack
        var expectedBuf = expectedCloseStack

        var inString = false
        var escaped = false
        for (j in 0 until text.length) {
            val ch = text[j]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{', '[' -> {
                        if (stackSize == openIdxBuf.size) {
                            openIdxBuf = openIdxBuf.copyOf(stackSize * 2)
                            expectedBuf = expectedBuf.copyOf(stackSize * 2)
                        }
                        openIdxBuf[stackSize] = j
                        expectedBuf[stackSize] = if (ch == '{') '}' else ']'
                        stackSize++
                    }
                    '}', ']' -> {
                        if (stackSize > 0 && expectedBuf[stackSize - 1] == ch) {
                            stackSize--
                            result[openIdxBuf[stackSize]] = j
                        } else if (stackSize > 0) {
                            // 遇到不匹配的闭合括号时尝试回退栈，确保内部已完整对象不受影响
                            var matchDepth = stackSize - 1
                            while (matchDepth >= 0 && expectedBuf[matchDepth] != ch) {
                                matchDepth--
                            }
                            if (matchDepth >= 0) {
                                result[openIdxBuf[matchDepth]] = j
                                stackSize = matchDepth
                            }
                        }
                    }
                }
            }
        }
        return result
    }
    }
}
