package com.karanavi.app.domain.classifier

object ArtistExtractor {
    data class ExtractedResult(
        val artist: String?,
        val songName: String
    )

    // 括号块噪声正则：严格避免误删含 CV / feat / 演唱者信息的括号！
    private val bracketBlockRegex = Regex("([【\\[(（])([^】\\])）]{1,80})([】\\])）])")

    private val cvInsideBracketRegex = Regex("(?i)(?:\\bcv\\b|\\bfeat\\.?|\\bft\\.?|声优|聲優|歌[:：]|唱[:：]|演唱[:：]|vocal[:：])")

    private val bracketNoiseKeywordRegex = Regex(
        "(?i)(卡拉OK|KTV|字幕|日罗中|日罗|罗马音|中日双语|中日字幕|中文字幕|双语字幕|假名|熟肉|自用|伴奏|原唱|原声|原版|无损|自制|自製|搬运|转载|合集|补档|上古老物|压制|提取|高音质|高清|超清|重制|重置|修复|AI修复|纯享|纯K|投屏|官方MV|2DMV|3DMV|Official|Audio|Lyric|\\bMV\\b|\\bPV\\b|\\bAMV\\b|\\bMAD\\b|4K|8K|1080P|60fps|60帧|Hi-Res|FLAC|歌词|动态歌词|\\bLRC\\b|(?:off|on|no|with)[\\s_\\-./]*(?:vocal|voval|voacl|vocla|vocl|vcal)|instrumental|(?<![a-z0-9])inst(?![a-z0-9])|伴奏带|纯伴奏|消音|无人声|去人声|ニコカラ|ビリカラ|nikokara|birikara|カラオケ|カラマス|パート分け|分词|音源|自作|再録|FA-kara|Lin-K|IWSF\\d*|P\\d+原声|P\\d+伴奏|(?:灰|百|ML)\\d+(?:st|nd|rd|th)|TV\\s*Size|Full\\s*Ver|Full\\s*Size|完整版|短版|现场版|演唱会|升调|降调|练歌|学唱|教程|翻唱|\\bcover\\b|插曲|片头曲|片尾曲|主题曲|角色歌|印象曲|\\bOP\\d*\\b|\\bED\\d*\\b|\\bOST\\b|\\bLIVE\\b)"
    )

    private val inlineNoisePattern = Regex(
        "(?i)(?:英语卡拉OK|日语卡拉OK|中文卡拉OK|卡拉OK字幕|卡拉OK版|卡拉OK音源|卡拉OK|KTV字幕自用|KTV字幕|KTV版|KTV|纯K投屏用|纯K投屏|投屏自用|投屏|日罗中字幕|中日双语字幕|中日字幕|中文字幕|双语字幕|罗马音字幕|自用字幕|自用|原版伴奏|纯伴奏|消音伴奏|伴奏带|伴奏|无损音质|高音质|无损|2DMV|3DMV|官方MV|完整版MV|完整版|TV\\s*Size|Full\\s*Ver\\.?|Full\\s*Size|纯享版|4K修复|4K|8K|1080P|60fps|60帧|Hi-Res|(?:(?:on|off)[\\s_\\-]*[/／&＆][\\s_\\-]*(?:off|on)|off|on|no|with)[\\s_\\-./]*(?:vocal|voval|voacl|vocla|vocl|vcal)|instrumental|(?<![a-z0-9])inst(?![a-z0-9])|\\bLRC\\b|ニコカラ[\\s_\\-]*on|ニコカラ[\\s_\\-]*off|ニコカラ|ビリカラ[\\s_\\-]*on|ビリカラ[\\s_\\-]*off|ビリカラ|nikokara|birikara|カラオケ字幕|カラオケ)"
    )

    private val decorativeSymbolsPattern = Regex("[〜～★☆◆◇■□▲△▼▽♪♫♬†‡※◎●○▶►]+")

    // 前置分P/曲目序号，如 P1. / 01. / 01_ / (1) / [02] / Part 1 - ，但保留时间型曲名（如 9:02pm）
    private val pagePrefixPattern = Regex("^(?i)(?:(?:Part|Vol\\.?|Track|Disc)?\\s*P?\\d{1,3}[\\s._\\-]+|[\\[(（【]\\d{1,3}[\\])）】]\\s*|\\d{1,3}[:：](?!\\d)\\s*)")

    // CV 规范化：匹配 "角色名(cv.声优)" / "角色名（CV：声优）" / "角色名 CV.声优" / "角色名 cv 声优"
    private val cvBracketRegex = Regex("(?i)[(（]\\s*cv\\s*[:：.．\\s]\\s*([^)）]{1,24})\\s*[)）]")
    private val cvInlineRegex = Regex("(?i)([^\\s,、/&＆×(（]{1,20})\\s+cv\\s*[:：.．\\s]\\s*([^\\s,、/&＆×)）]{1,20})")
    private val cvDetectorRegex = Regex("(?i)(?:\\(CV:|（CV:|\\bcv\\s*[:：.．])")

    // 明确代表歌手的前缀指示词（不再误删 CV:）
    private val artistPrefixStripPattern = Regex("(?i)^(?:演唱|唱|歌|原唱|翻唱|vocal|vo|singer|artist|by)\\s*[:：.\\s]+")
    private val artistIndicatorPattern = Regex("(?i)(?:\\bfeat\\.?|\\bft\\.?|\\bvo\\s*[:：]|\\bvocal\\s*[:：]|\\bby\\b|演唱\\s*[:：]|原唱\\s*[:：]|唱\\s*[:：]|歌\\s*[:：])")

    // 书名号/引号（明确代表歌曲名）
    private val songQuotePattern = Regex("[《〈「『]([^》〉」』]{1,60})[》〉」』]")

    // 明确是歌曲版本/歌名修饰的词（不应误判为歌手）
    private val songVersionIndicatorRegex = Regex("(?i)(?:\\bver\\.?\\b|\\bversion\\b|\\bremix\\b|\\bacoustic\\b|\\bballad\\b|\\bedit\\b|\\bmix\\b|\\btheme\\b|tv\\s*size|full\\s*size|短版|完整版|抒情版|原声)")

    // 日系/NicoKara 语境信号
    private val japaneseKanaRegex = Regex("[\\u3040-\\u309F\\u30A0-\\u30FF]")
    private val japaneseContextRegex = Regex("(?i)(ニコカラ|ビリカラ|nikokara|birikara|カラオケ|日罗|罗马音|中日双语|中日字幕|日语|日文|japanese|j-?pop|アニソン|动漫|番剧|新番|声优|cv[:：.])")
    private val chinesePopHintRegex = Regex("(?i)(华语|国语|粤语|广东话|中文翻唱|中文填词|中文版|古风|民谣)")

    // 常见华语歌手
    private val knownChineseArtists: Set<String> = setOf(
        "周杰伦", "陈奕迅", "林俊杰", "孙燕姿", "王菲", "张学友", "刘德华", "邓紫棋",
        "五月天", "Beyond", "苏打绿", "薛之谦", "陶喆", "王力宏", "蔡依林", "梁静茹",
        "莫文蔚", "李荣浩", "张惠妹", "田馥甄", "杨千嬅", "容祖儿", "古巨基", "张国荣",
        "许嵩", "汪苏泷", "毛不易", "华晨宇", "周深", "张杰", "张靓颖", "李健", "朴树",
        "伍佰", "张震岳", "告五人", "草东没有派对", "落日飞车", "凤凰传奇", "S.H.E", "F.I.R.",
        "飞儿乐团", "信乐团", "张韶涵", "王心凌", "杨丞琳", "蔡健雅", "徐佳莹", "韦礼安",
        "方大同", "胡彦斌", "任贤齐", "李宗盛", "罗大佑", "谭咏麟", "梅艳芳", "谢霆锋",
        "郑伊健", "许冠杰", "卫兰", "侧田", "张敬轩", "林宥嘉", "卢广仲", "陈粒", "房东的猫",
        "银临", "河图", "双笙", "音频怪物", "排骨教主", "祖娅纳惜", "ilem", "阿良良木健",
        "洛天依", "言和", "乐正绫", "星尘", "赤羽", "诗岸", "苍穹", "海伊", "汪峰", "那英",
        "林忆莲", "李克勤", "陈百强", "黄家驹", "郭富城", "黎明", "李宇春", "郁可唯", "胡夏",
        "金志文", "袁娅维", "单依纯", "刘宇宁", "黄霄雲", "萨顶顶", "谭维维", "凤凰传奇"
    )

    // 常见日语歌手 / 乐队 / 企划团体 / 声优 / V家 / P主 / VTuber（团体写入歌手栏！）
    private val knownJapaneseArtists: Set<String> = setOf(
        // 热门 J-POP / 动漫歌手 / 乐队
        "米津玄師", "米津玄师", "Kenshi Yonezu", "YOASOBI", "Ayase", "幾田りら", "几田莉拉",
        "Ado", "Aimer", "LiSA", "ヨルシカ", "Yorushika", "n-buna", "suis",
        "ずっと真夜中でいいのに", "ずっと真夜中でいいのに。", "ZUTOMAYO", "ACAね",
        "Eve", "Vaundy", "藤井風", "藤井风", "Fujii Kaze", "King Gnu", "Official髭男dism",
        "RADWIMPS", "ONE OK ROCK", "Mrs. GREEN APPLE", "back number", "BUMP OF CHICKEN",
        "ASIAN KUNG-FU GENERATION", "SPYAIR", "DOES", "FLOW", "UVERworld", "MAN WITH A MISSION",
        "フレデリック", "Frederic", "Creepy Nuts", "あいみょん", "Aimyon", "優里", "Yuuri",
        "宇多田ヒカル", "宇多田光", "椎名林檎", "東京事変", "东京事变", "中島美嘉", "中岛美嘉",
        "中島みゆき", "中岛美雪", "浜崎あゆみ", "滨崎步", "倉木麻衣", "仓木麻衣", "ZARD", "坂井泉水",
        "WANDS", "大黒摩季", "大黑摩季", "小田和正", "玉置浩二", "徳永英明", "德永英明",
        "澤野弘之", "泽野弘之", "SawanoHiroyuki[nZk]", "梶浦由記", "梶浦由记",
        "Kalafina", "FictionJunction", "ClariS", "TrySail", "fhána", "fripSide", "GARNiDELiA",
        "supercell", "EGOIST", "chelly", "ReoNa", "ASCA", "藍井エイル", "蓝井艾露",
        "春奈るな", "春奈露娜", "鈴木このみ", "铃木木乃美", "水樹奈々", "水树奈奈",
        "田村ゆかり", "田村由香里", "堀江由衣", "坂本真綾", "坂本真绫", "花澤香菜", "花泽香菜",
        "早見沙織", "早见沙织", "悠木碧", "東山奈央", "东山奈央", "内田真礼", "雨宮天", "雨宫天",
        "高橋李依", "高桥李依", "佐倉綾音", "佐仓绫音", "水瀬いのり", "水濑祈", "小倉唯", "小仓唯",
        "鬼頭明里", "鬼头明里", "楠木ともり", "楠木灯", "羊宮妃那", "羊宫妃那", "岡咲美保",
        "鈴木愛理", "铃木爱理", "南條愛乃", "南条爱乃", "三森すずこ", "三森铃子", "茅原実里", "茅原实里",
        "平野綾", "平野绫", "中島愛", "中岛爱", "May'n", "菅野よう子", "菅野洋子",
        "高橋洋子", "高桥洋子", "林原めぐみ", "林原惠美", "水木一郎", "影山ヒロノブ", "影山浩宣",
        "JAM Project", "和田光司", "宮崎歩", "宫崎步", "AiM", "谷本貴義", "串田アキラ", "きただにひろし", "北谷洋",
        "いきものがかり", "生物股长", "ゆず", "柚子", "コブクロ", "ポルノグラフィティ", "色情涂鸦",
        "L'Arc-en-Ciel", "彩虹乐队", "GLAY", "X JAPAN", "B'z", "Mr.Children", "Spitz", "スピッツ",
        "平井堅", "平井坚", "嵐", "ARASHI", "MISIA", "美波", "鹿乃", "yama", "tuki.", "imase",
        "サカナクション", "sakanaction", "鱼韵", "相対性理論", "相对性理论", "森口博子", "中島みゆき", "中岛美雪",
        "竹内まりや", "小田和正", "酒井法子", "菊池桃子", "石井明美", "邓丽君", "鄧麗君", "桑島法子", "佐咲紗花",
        "THE BLUE HEARTS", "m.o.v.e", "MIQ", "奥井亜紀", "遠藤正明", "远藤正明", "いとうかなこ", "伊藤加奈子",
        "HIMEHINA", "YuNi", "水科葵", "天神子兎音", "Pinky Pop Hepburn", "ここなつ", "日向美ビタースイーツ♪",
        "なとり", "キタニタツヤ", "木谷龙也", "緑黄色社会", "绿黄色社会", "羊文学", "マカロニえんぴつ",
        "Saucy Dog", "SEKAI NO OWARI", "Perfume", "BABYMETAL", "BAND-MAID", "SCANDAL", "SHISHAMO",
        "Sound Horizon", "Linked Horizon", "ALI PROJECT", "angela", "OLDCODEX", "GRANRODEO",
        "MYTH & ROID", "OxT", "PENGUIN RESEARCH", "BLUE ENCOUNT", "BURNOUT SYNDROMES",
        "KANA-BOON", "UNISON SQUARE GARDEN", "THE ORAL CIGARETTES", "MY FIRST STORY", "SiM",
        "Cö shu Nie", "凛として時雨", "TK from 凛として時雨", "DAOKO", "須田景凪", "须田景凪",
        "まふまふ", "Mafumafu", "そらる", "Soraru", "After the Rain", "天月", "96猫", "Reol", "れをる",
        "浦島坂田船", "すとぷり", "莉犬", "伊東歌詞太郎", "鎖那", "锁那", "花譜", "花谱",
        "理芽", "春猿火", "ヰ世界情緒", "异世界情绪", "幸祜", "V.W.P", "Lia", "茶太", "霜月はるか", "KOTOKO", "川田まみ",
        // VOCALOID & P主
        "初音ミク", "初音未来", "鏡音リン", "鏡音レン", "镜音铃", "镜音连", "巡音ルカ", "巡音流歌",
        "KAITO", "MEIKO", "重音テト", "重音Teto", "可不", "星界", "GUMI", "v flower", "歌愛ユキ", "歌爱雪",
        "DECO*27", "ピノキオピー", "PinocchioP", "wowaka", "ryo", "livetune", "Mitchie M", "40mP",
        "HoneyWorks", "CHiCO", "じん", "kemu", "Neru", "Orangestar", "Kanaria", "Giga", "柊キライ",
        "煮ル果実", "いよわ", "きくお", "原口沙輔", "Chinozo", "ツミキ", "すりぃ", "稲葉曇", "稻叶昙",
        "ぬゆり", "sasakure.UK", "cosMo@暴走P", "黒うさP", "doriko", "れるりり", "梅とら", "MARETU",
        "ナユタン星人", "八王子P",
        // 音乐企划团体 / 乐队（归入歌手栏，而非 IP 子企划）
        "μ's", "Aqours", "虹ヶ咲学園スクールアイドル同好会", "Liella!", "蓮ノ空女学院スクールアイドルクラブ",
        "Saint Snow", "Sunny Passion", "Printemps", "BiBi", "lily white", "CYaRon!", "AZALEA", "Guilty Kiss",
        "A・ZU・NA", "QU4RTZ", "DiverDiva", "R3BIRTH", "CatChu!", "KALEIDOSCORE", "5yncri5e!",
        "スリーズブーケ", "Cerise Bouquet", "DOLLCHESTRA", "みらくらぱーく！", "Mira-Cra Park!", "Edel Note",
        "Poppin'Party", "Afterglow", "Pastel*Palettes", "Roselia", "ハロー、ハッピーワールド！", "Hello, Happy World!",
        "Morfonica", "RAISE A SUILEN", "MyGO!!!!!", "Ave Mujica", "夢限大みゅーたいぷ", "Glitter*Green",
        "Argonavis", "GYROAXIA",
        "Leo/need", "MORE MORE JUMP!", "Vivid BAD SQUAD", "Wonderlands×Showtime", "ワンダーランズ×ショウタイム",
        "25時、ナイトコードで。", "25时，在Night Code。", "ニーゴ",
        "結束バンド", "结束乐队", "トゲナシトゲアリ", "TOGENASHI TOGEARI", "无刺有刺",
        "放課後ティータイム", "放课后茶会", "フランシュシュ", "Franchouchou",
        "ワルキューレ", "Walküre", "スタァライト九九組", "九九组",
        "Happy Around!", "Peaky P-key", "Photon Maiden", "Merm4id", "燐舞曲", "Lyrical Lily", "UniChØrd", "Abyssmare",
        "765PRO ALLSTARS", "MILLIONSTARS", "CINDERELLA PROJECT", "315 STARS",
        "illumination STARS", "L'Antica", "放課後クライマックスガールズ", "ALSTROEMERIA", "Straylight",
        "noctchill", "SHHis", "CoMETIK", "≡君彩≡", "Chrono-Lexica", "初星学園",
        // VTuber
        "星街すいせい", "星街彗星", "Hoshimachi Suisei", "宝鐘マリン", "宝钟玛琳", "湊あくあ", "凑阿库娅",
        "白上フブキ", "白上吹雪", "兎田ぺこら", "兔田佩克拉", "Mori Calliope", "Gawr Gura", "常闇トワ", "常暗永远",
        "天音かなた", "天音彼方", "さくらみこ", "樱巫女", "戌神ころね", "猫又おかゆ", "角巻わため", "IRyS",
        "ROF-MAO", "ChroNoiR", "葛葉", "月ノ美兎", "戌亥とこ"
    )

    private val knownWesternAndKoreanArtists: Set<String> = setOf(
        "Taylor Swift", "Adele", "Bruno Mars", "Ed Sheeran", "Justin Bieber", "Billie Eilish",
        "Coldplay", "Imagine Dragons", "Linkin Park", "Maroon 5", "OneRepublic", "Queen",
        "The Beatles", "Michael Jackson", "Lady Gaga", "Rihanna", "Katy Perry", "Avril Lavigne",
        "Alan Walker", "Marshmello", "The Weeknd", "Dua Lipa", "Shawn Mendes", "Charlie Puth",
        "Post Malone", "Eminem", "BTS", "BLACKPINK", "TWICE", "NewJeans", "aespa", "IVE",
        "(G)I-DLE", "LE SSERAFIM", "SEVENTEEN", "EXO", "BIGBANG", "IU", "TAEYEON",
        "Daft Punk", "John Lennon", "Eagles", "The Police", "Police", "Eric Clapton", "Wham!",
        "Ray Charles", "John Denver", "Chuck Berry", "Little Richard", "Earth, Wind & Fire",
        "The Mamas & the Papas", "Dschinghis Khan", "Jackson 5", "Justin Timberlake"
    )

    private data class ArtistMatcher(
        val name: String,
        val requireWordBoundary: Boolean
    )

    private fun buildArtistMatcher(name: String): ArtistMatcher {
        val isShortAscii = name.length <= 5 && name.all {
            it.code < 128 && (it.isLetterOrDigit() || it == ' ' || it == '\'' || it == '.' || it == '-')
        }
        return ArtistMatcher(name = name, requireWordBoundary = isShortAscii)
    }

    private val knownChineseArtistMatchers: List<ArtistMatcher> = knownChineseArtists.map(::buildArtistMatcher)
    private val knownJapaneseArtistMatchers: List<ArtistMatcher> = knownJapaneseArtists.map(::buildArtistMatcher)
    private val allKnownArtistMatchers: List<ArtistMatcher> = (
        knownChineseArtists + knownJapaneseArtists + knownWesternAndKoreanArtists
    ).sortedByDescending { it.length }.map(::buildArtistMatcher)

    // 不可在内部做紧凑斜杠/横杠拆分的受保护词元（如 Leo/need, 22/7, Fate/stay night, K-ON!, AC/DC）
    private val protectedSlashDashTokens = listOf(
        "Leo/need", "22/7", "Fate/stay night", "Fate/Zero", "Fate/Grand Order",
        "Fate/Apocrypha", "Fate/EXTRA", "K/DA", "AC/DC", "K-ON!", "K-ON",
        "L'Arc-en-Ciel", "ONE OK ROCK", "B-PROJECT", "D-51", "X-JAPAN",
        "5yncri5e!", "Peaky P-key", "RAISE A SUILEN", "MYTH & ROID",
        "Hi-Res", "J-POP", "K-POP", "C-POP", "A-RISE", "ROF-MAO"
    )

    private val protectedTokensRegex = Regex(
        protectedSlashDashTokens.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) },
        RegexOption.IGNORE_CASE
    )
    private val whitespaceRegex = Regex("\\s+")
    private val cvJoinSepRegex = Regex("\\)\\s*[/／,，&＆×+]\\s*")
    private val cvSpaceJoinRegex = Regex("\\)\\s+([^\\s(（]+\\(CV:)")
    private val quoteAfterOpEdRegex = Regex("^(?i)(?:第[一二三四五六七八九十\\d]+[季期部]\\s*)?(?:OP\\d*|ED\\d*|IN|OST|插曲|片头曲|片尾曲|主题曲|角色歌)")
    private val leadingBracketRegex = Regex("^[【\\[]([^】\\]]{1,36})[】\\]]\\s*(.+)$")
    private val trailingBracketRegex = Regex("^(.+?)\\s*[【\\[]([^】\\]]{1,36})[】\\]]$")
    private val singleSquareBracketSongRegex = Regex("【([^】]{1,60})】")
    private val wholeSquareBracketRegex = Regex("^【([^】]{1,80})】$")
    private val spacedSepRegex = Regex("(?:\\s+[-–—/／|｜]\\s+|\\s*[–—／｜]\\s*|\\s+[-/]\\s*|\\s*[-/]\\s+)")
    private val tightSlashRegex = Regex("(?<=[^\\s])/(?=[^\\s])")
    private val tightDashRegex = Regex("(?<=[^A-Za-z\\s])-(?=[^\\s])|(?<=[^\\s])-(?=[^A-Za-z\\s])")
    private val multiArtistSepRegex = Regex("[、＆&×]")
    private val pureNoiseSegmentRegex = Regex("(?i)^(ktv|卡拉ok|伴奏|原唱|消音|完整版|纯享|纯享版|高音质|高清|无损|4k|1080p|60fps|60帧|tv\\s*size|full|op\\d*|ed\\d*|in|ost|live|mv|pv|cover|翻唱|日罗中|中日双语|中文字幕|自用|自制|搬运|ニコカラ|ビリカラ)$")

    private val spamArtistSentenceRegex = Regex("(?i)(求三连|一键三连|欢迎投稿|个人整理|合集|歌单|全曲|持续更新|自制字幕|禁止转载|侵删|点歌|直播回放)")

    fun extract(rawTitle: String): ExtractedResult = extract(
        rawTitle = rawTitle,
        videoTitle = "",
        tags = emptyList(),
        upperName = ""
    )

    fun extract(
        rawTitle: String,
        videoTitle: String = "",
        tags: List<String> = emptyList(),
        upperName: String = ""
    ): ExtractedResult {
        val raw = rawTitle.trim()
        if (raw.isEmpty()) return ExtractedResult(artist = null, songName = "")

        val jpContext = hasJapaneseContext(raw, videoTitle, tags)

        // 1. 优先识别带书名号/日文引号的歌名：《歌名》 / 「歌名」 / 『歌名』
        val quoteMatch = findSongQuote(raw)
        if (quoteMatch != null) {
            val songNameFromQuote = cleanNoise(quoteMatch.groupValues[1])
            val rest = raw.replace(quoteMatch.value, " ")
            val extractedArtist = cleanArtistCandidate(rest)
            if (songNameFromQuote.isNotBlank()) {
                val resolvedArtist = extractedArtist?.takeIf { isLikelyArtist(it) }
                    ?: inferSingleArtistFromContext(videoTitle, tags)
                return ExtractedResult(
                    artist = resolvedArtist,
                    songName = songNameFromQuote
                )
            }
        }

        // 2. 分层去噪（保留 CV / feat 括号，剥离 KTV/字幕/OP·ED 及外层纯 IP 前缀括号）
        val cleaned = stripLeadingIpBrackets(cleanNoise(raw))

        // 3. 多段安全切分（优先按带空格分隔符或全角分隔符切分，保护 Leo/need、22/7 等内部符号）
        val splitResult = splitSegmentsSafely(cleaned)
        val rawSegments = splitResult.segments
            .map { cleanNoise(it).trim() }
            .filter { it.isNotEmpty() && !isPureNoiseSegment(it) }

        if (rawSegments.size >= 2) {
            val coreSegments = reduceToCoreTwoSegments(rawSegments)
            if (coreSegments.size == 2) {
                val part1 = coreSegments[0]
                val part2 = coreSegments[1]
                val candidateTags = prefilterCandidateTags(tags)
                val score1 = scoreArtistLikelihood(part1, candidateTags)
                val score2 = scoreArtistLikelihood(part2, candidateTags)

                val (rawArtist, rawSong) = when {
                    score1 > score2 -> part1 to part2
                    score2 > score1 -> part2 to part1
                    else -> {
                        // 约定兜底规则：使用「/」或带日系/NicoKara 语境默认「歌名 / 歌手」；常规华语「-」默认「歌手 - 歌名」
                        if (splitResult.usedSlashSeparator || jpContext) {
                            part2 to part1
                        } else {
                            part1 to part2
                        }
                    }
                }

                val finalArtist = cleanArtistCandidate(rawArtist)?.takeIf { isLikelyArtist(it) }
                val finalSong = stripLeadingIpBrackets(cleanNoise(rawSong)).ifBlank { rawSong.trim() }
                return ExtractedResult(
                    artist = finalArtist ?: inferSingleArtistFromContext(videoTitle, tags),
                    songName = finalSong
                )
            } else if (coreSegments.size == 1) {
                val singleSong = stripLeadingIpBrackets(cleanNoise(coreSegments[0]))
                return ExtractedResult(
                    artist = inferSingleArtistFromContext(videoTitle, tags),
                    songName = singleSong.ifBlank { cleaned.ifBlank { raw } }
                )
            }
        }

        // 4. 单段内识别被【】框住的歌名（如「【Remember The Time】 Michael Jackson」「鱼韵Sakanaction 【プラトー】」「氷渡香名江【メタモルフォーゼ】」）
        val bracketedResult = extractBracketedSongAndArtist(
            cleaned = cleaned,
            videoTitle = videoTitle,
            tags = tags
        )
        if (bracketedResult != null) {
            return bracketedResult
        }

        // 5. 无法分割：整段作为歌名（剥离外层残留【】），并尝试从多 P 视频主标题 / tags 补全唯一歌手/团体
        val strippedWhole = wholeSquareBracketRegex.matchEntire(cleaned)?.groupValues?.get(1)?.trim()
        val finalSongName = (strippedWhole?.takeIf { it.isNotEmpty() } ?: cleaned).ifBlank { raw }
        val contextArtist = inferSingleArtistFromContext(videoTitle, tags)
        return ExtractedResult(
            artist = contextArtist,
            songName = finalSongName
        )
    }

    private fun extractBracketedSongAndArtist(
        cleaned: String,
        videoTitle: String,
        tags: List<String>
    ): ExtractedResult? {
        val matches = singleSquareBracketSongRegex.findAll(cleaned).toList()
        if (matches.size != 1) return null
        val m = matches.first()
        val inner = cleanNoise(m.groupValues[1]).trim()
        if (inner.isEmpty() || isPureNoiseSegment(inner) || IpClassifier.matchesKnownIpSegment(inner)) {
            return null
        }

        val outsideRaw = (cleaned.substring(0, m.range.first) + " " + cleaned.substring(m.range.last + 1)).trim()
        val outside = cleanNoise(outsideRaw).trim()
        if (outside.isEmpty()) {
            return ExtractedResult(
                artist = inferSingleArtistFromContext(videoTitle, tags),
                songName = inner
            )
        }

        val candidateTags = prefilterCandidateTags(tags)
        val innerArtistScore = scoreArtistLikelihood(inner, candidateTags)
        val outsideArtistScore = scoreArtistLikelihood(outside, candidateTags)

        // 若【】内部本身就是明确歌手/P主（如「快晴【OrangeStar】」「ヒトガタ【HIMEHINA】」），则括号外为歌名、括号内为歌手
        if (innerArtistScore > outsideArtistScore && innerArtistScore >= 8) {
            val resolvedArtist = cleanArtistCandidate(inner)?.takeIf { isLikelyArtist(it) }
                ?: inferSingleArtistFromContext(videoTitle, tags)
            return ExtractedResult(artist = resolvedArtist, songName = outside)
        }

        // 其余情况（如「【Remember The Time】 Michael Jackson」「鱼韵Sakanaction【プラトー】」「氷渡香名江【メタモルフォーゼ】」），
        // 【】内为被强调的歌名，外部为歌手
        val resolvedArtist = cleanArtistCandidate(outside)?.takeIf { isLikelyArtist(it) }
            ?: inferSingleArtistFromContext(videoTitle, tags)
        return ExtractedResult(artist = resolvedArtist, songName = inner)
    }

    fun cleanNoise(title: String): String {
        var t = title
        // 迭代清理噪声括号，但绝不误删 (CV:...) / (feat. ...) 等歌手信息
        repeat(2) {
            t = bracketBlockRegex.replace(t) { m ->
                val inner = m.groupValues[2].trim()
                if (cvInsideBracketRegex.containsMatchIn(inner)) {
                    m.value
                } else if (inner.isEmpty() || bracketNoiseKeywordRegex.containsMatchIn(inner)) {
                    " "
                } else {
                    m.value
                }
            }
        }

        t = t
            .replace(inlineNoisePattern, " ")
            .replace(decorativeSymbolsPattern, " ")
            .replace(pagePrefixPattern, "")
            .replace(whitespaceRegex, " ")
            .trim()

        t = t.trim('-', '–', '—', '/', '／', ':', '：', '_', ' ', '|', '｜', '〜', '～')
        return t
    }

    fun normalizeCvFormat(raw: String): String {
        var s = raw.trim()
        // 1. 统一括号内 CV 格式：角色(cv.声优) / 角色（CV：声优） -> 角色(CV:声优)
        s = cvBracketRegex.replace(s) { m ->
            val seiyuu = m.groupValues[1].trim()
            "(CV:$seiyuu)"
        }
        // 2. 统一无括号 CV 格式：角色 CV.声优 / 角色 cv:声优 -> 角色(CV:声优)
        s = cvInlineRegex.replace(s) { m ->
            val role = m.groupValues[1].trim()
            val seiyuu = m.groupValues[2].trim()
            "$role(CV:$seiyuu)"
        }
        // 3. 若出现多个 角色(CV:声优) 用斜杠/逗号/&/× 连接，统一用「、」连接
        if (s.contains("(CV:")) {
            s = s.replace(cvJoinSepRegex, ")、")
                .replace(cvSpaceJoinRegex, ")、$1")
        }
        return s.replace(whitespaceRegex, " ").trim()
    }

    fun isKnownJapaneseArtist(artist: String?): Boolean {
        if (artist.isNullOrBlank()) return false
        if (cvDetectorRegex.containsMatchIn(artist)) return true
        if (japaneseKanaRegex.containsMatchIn(artist)) return true
        return knownJapaneseArtistMatchers.any { containsTokenIgnoreCase(artist, it.name, it.requireWordBoundary) }
    }

    fun isKnownChineseArtist(artist: String?): Boolean {
        if (artist.isNullOrBlank()) return false
        return knownChineseArtistMatchers.any { containsTokenIgnoreCase(artist, it.name, it.requireWordBoundary) }
    }

    private data class SplitResult(
        val segments: List<String>,
        val usedSlashSeparator: Boolean
    )

    private fun findSongQuote(raw: String): MatchResult? {
        for (match in songQuotePattern.findAll(raw)) {
            val inside = match.groupValues[1].trim()
            if (inside.isEmpty()) continue
            if (isPureNoiseSegment(inside)) continue
            // 排除紧跟 OP/ED 的番剧名书名号（如 《孤独摇滚》OP 青春コンプレックス）
            val after = raw.substring(match.range.last + 1).trimStart()
            if (quoteAfterOpEdRegex.containsMatchIn(after)) {
                continue
            }
            return match
        }
        return null
    }

    private fun stripLeadingIpBrackets(text: String): String {
        var t = text.trim()
        // 剥离句首/句尾纯作品名或非歌手方括号块（如 【孤独摇滚】星座になれたら -> 星座になれたら）
        repeat(2) {
            val lead = leadingBracketRegex.find(t)
            if (lead != null) {
                val inner = lead.groupValues[1].trim()
                val rest = lead.groupValues[2].trim()
                if (rest.isNotBlank() &&
                    !cvInsideBracketRegex.containsMatchIn(inner) &&
                    (IpClassifier.matchesKnownIpSegment(inner) || bracketNoiseKeywordRegex.containsMatchIn(inner))
                ) {
                    t = rest
                }
            }
            val trail = trailingBracketRegex.find(t)
            if (trail != null) {
                val rest = trail.groupValues[1].trim()
                val inner = trail.groupValues[2].trim()
                if (rest.isNotBlank() &&
                    !cvInsideBracketRegex.containsMatchIn(inner) &&
                    (IpClassifier.matchesKnownIpSegment(inner) || bracketNoiseKeywordRegex.containsMatchIn(inner))
                ) {
                    t = rest
                }
            }
        }
        return t.trim('-', '–', '—', '/', '／', ':', '：', ' ')
    }

    private fun splitSegmentsSafely(cleaned: String): SplitResult {
        // 先用占位符保护不可切分词元（Leo/need, 22/7, Fate/stay night, K-ON!, AC/DC 等）
        var masked = cleaned
        var restoreMap: LinkedHashMap<String, String>? = null
        if ('/' in cleaned || '-' in cleaned) {
            var idx = 0
            masked = protectedTokensRegex.replace(cleaned) { m ->
                val map = restoreMap ?: linkedMapOf<String, String>().also { restoreMap = it }
                val placeholder = "§§PROT${idx++}§§"
                map[placeholder] = m.value
                placeholder
            }
        }

        fun restore(s: String): String {
            val map = restoreMap ?: return s
            var out = s
            for ((k, v) in map) {
                out = out.replace(k, v)
            }
            return out
        }

        // 1. 优先按带空格分隔符或明确全角分隔符切分（避免误拆英文连字符歌名）
        val spacedMatch = spacedSepRegex.find(masked)
        if (spacedMatch != null) {
            val usedSlash = spacedMatch.value.contains('/') || spacedMatch.value.contains('／')
            val parts = masked.split(spacedSepRegex).map { restore(it).trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                return SplitResult(parts, usedSlash)
            }
        }

        // 2. 退回紧凑分隔符（如 "周杰伦-晴天"、"蒼い鳥/如月千早"），避开纯英文词内连字符
        if ('/' in masked && tightSlashRegex.containsMatchIn(masked)) {
            val parts = masked.split(tightSlashRegex).map { restore(it).trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                return SplitResult(parts, usedSlashSeparator = true)
            }
        }

        if ('-' in masked && tightDashRegex.containsMatchIn(masked)) {
            val parts = masked.split(tightDashRegex).map { restore(it).trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                return SplitResult(parts, usedSlashSeparator = false)
            }
        }

        return SplitResult(listOf(cleaned), usedSlashSeparator = false)
    }

    private fun reduceToCoreTwoSegments(segments: List<String>): List<String> {
        if (segments.size <= 2) return segments

        // 1. 剔除纯 IP/作品名段（但不能误删同时属于乐队/团体的段，如 MyGO!!!!! / Roselia）
        val filtered = segments.filterNot { seg ->
            IpClassifier.matchesKnownIpSegment(seg) && !matchesKnownArtist(seg) && !cvDetectorRegex.containsMatchIn(seg)
        }.ifEmpty { segments }

        if (filtered.size <= 2) return filtered

        // 2. 若连续多段均为 CV 标注或知名歌手（例如 "歌名 / 角色A(CV:X) / 角色B(CV:Y)"），将歌手段合并
        val firstIsArtist = scoreArtistLikelihood(filtered.first(), emptyList()) >= 8
        val tailAllArtists = filtered.drop(1).all {
            cvDetectorRegex.containsMatchIn(it) || matchesKnownArtist(it)
        }
        if (!firstIsArtist && tailAllArtists) {
            return listOf(filtered.first(), filtered.drop(1).joinToString("、"))
        }

        val headAllArtists = filtered.dropLast(1).all {
            cvDetectorRegex.containsMatchIn(it) || matchesKnownArtist(it)
        }
        if (headAllArtists && scoreArtistLikelihood(filtered.last(), emptyList()) < 8) {
            return listOf(filtered.dropLast(1).joinToString("、"), filtered.last())
        }

        // 3. 默认取前两段核心内容（常见为 "歌名 - 歌手 - 附加说明"）
        return filtered.take(2)
    }

    private fun prefilterCandidateTags(tags: List<String>): List<String> {
        if (tags.isEmpty()) return emptyList()
        return tags.mapNotNull { tag ->
            val t = tag.trim()
            if (t.length >= 2 && !isPureNoiseSegment(t) && !IpClassifier.matchesKnownIpSegment(t)) t else null
        }
    }

    private fun scoreArtistLikelihood(segment: String, candidateTags: List<String>): Int {
        val s = segment.trim()
        if (s.isEmpty()) return -100
        var score = 0

        if (cvDetectorRegex.containsMatchIn(s)) score += 12
        if (matchesKnownArtist(s)) score += 9
        if (artistIndicatorPattern.containsMatchIn(s)) score += 7

        // 如果某一段精准命中该视频的 B 站标签（已预先过滤通用/IP/语种噪声标签），加分
        val matchedNonGenericTag = candidateTags.any { t ->
            t.equals(s, ignoreCase = true) || (t.length >= 3 && s.contains(t, ignoreCase = true))
        }
        if (matchedNonGenericTag) score += 4

        if (multiArtistSepRegex.containsMatchIn(s) || s.contains(" with ", ignoreCase = true)) {
            score += 3
        }
        if (songVersionIndicatorRegex.containsMatchIn(s)) {
            score -= 6
        }
        if (s.length > 42 && !cvDetectorRegex.containsMatchIn(s)) {
            score -= 4
        }
        return score
    }

    private fun cleanArtistCandidate(raw: String): String? {
        var text = stripLeadingIpBrackets(cleanNoise(raw))
        text = text.replace(artistPrefixStripPattern, "")
        text = normalizeCvFormat(text)
        text = text.trim('-', '–', '—', '/', '／', ' ', ':', '：', '|', '｜', '、', ',', '，')
        if (text.isBlank()) return null
        // 如果剩下来的只是纯 IP 名称且不是乐队/团体（例如《红莲华》残余的 "鬼灭之刃"），不当作歌手
        if (IpClassifier.matchesKnownIpSegment(text) && !matchesKnownArtist(text) && !cvDetectorRegex.containsMatchIn(text)) {
            return null
        }
        return text
    }

    private fun inferSingleArtistFromContext(videoTitle: String, tags: List<String>): String? {
        val sources = buildList(2) {
            if (videoTitle.isNotBlank()) add(videoTitle)
            if (tags.isNotEmpty()) {
                val joined = tags.joinToString(" ")
                if (joined.isNotBlank()) add(joined)
            }
        }
        for (source in sources) {
            val hits = linkedSetOf<String>()
            for (matcher in allKnownArtistMatchers) {
                val artist = matcher.name
                if (artist.length < 2) continue
                if (containsTokenIgnoreCase(source, artist, matcher.requireWordBoundary)) {
                    // 跳过已被更长命中包含的短子串（如 "初音未来" 包含的短词）
                    if (hits.none { it.contains(artist, ignoreCase = true) }) {
                        hits.add(artist)
                    }
                }
                if (hits.size > 1) break
            }
            if (hits.size == 1) {
                return hits.first()
            }
        }
        return null
    }

    private fun matchesKnownArtist(text: String): Boolean {
        return allKnownArtistMatchers.any { containsTokenIgnoreCase(text, it.name, it.requireWordBoundary) }
    }

    private fun isAsciiWordChar(c: Char): Boolean =
        c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9'

    private fun containsTokenIgnoreCase(haystack: String, needle: String, requireWordBoundary: Boolean): Boolean {
        if (needle.isEmpty()) return false
        if (!requireWordBoundary) return haystack.contains(needle, ignoreCase = true)
        var idx = haystack.indexOf(needle, startIndex = 0, ignoreCase = true)
        while (idx >= 0) {
            val leftOk = idx == 0 || !isAsciiWordChar(haystack[idx - 1])
            val end = idx + needle.length
            val rightOk = end == haystack.length || !isAsciiWordChar(haystack[end])
            if (leftOk && rightOk) return true
            idx = haystack.indexOf(needle, startIndex = idx + 1, ignoreCase = true)
        }
        return false
    }

    private fun hasJapaneseContext(rawTitle: String, videoTitle: String, tags: List<String>): Boolean {
        val combined = if (tags.isEmpty()) "$rawTitle $videoTitle" else "$rawTitle $videoTitle ${tags.joinToString(" ")}"
        if (chinesePopHintRegex.containsMatchIn(combined) && !japaneseKanaRegex.containsMatchIn(rawTitle)) {
            return false
        }
        if (japaneseKanaRegex.containsMatchIn(combined)) return true
        if (japaneseContextRegex.containsMatchIn(combined)) return true
        return false
    }

    private fun isPureNoiseSegment(segment: String): Boolean {
        val trimmed = segment.trim()
        if (trimmed.isEmpty()) return true
        val stripped = cleanNoise(trimmed)
        if (stripped.isEmpty()) return true
        return pureNoiseSegmentRegex.matches(stripped)
    }

    private fun isLikelyArtist(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 80) return false
        if (spamArtistSentenceRegex.containsMatchIn(trimmed)) return false
        val noisyOnly = isPureNoiseSegment(trimmed)
        if (noisyOnly) return false
        return true
    }
}
