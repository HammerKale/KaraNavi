package com.karanavi.app.domain.classifier

data class IpRule(
    val pattern: Regex,
    val categoryPath: List<String>,
    val isJapanese: Boolean = true
) {
    val ancestorPaths: List<List<String>> = List(categoryPath.size) { index ->
        categoryPath.subList(0, index + 1)
    }
}

object IpClassifier {

    // 约 300 个主流音乐企划、动画、电影、游戏、音游、虚拟歌手、特摄与国漫 IP 规则。
    // 严格区分「子企划（进 IP 分类）」与「团体/组合/乐队（进歌手栏）」：
    // 例如 LoveLive! 的子企划为 School Idol Project / Sunshine!! / 虹咲 / Superstar!! / 莲之空，
    // 而 μ's / Aqours / BiBi / CYaRon!、BanG Dream! 的 Roselia / Poppin'Party、世界计划的 5 个组合均映射到对应企划 IP，
    // 团体名本身由 ArtistExtractor 写入歌手栏。
    private val defaultRules: List<IpRule> by lazy {
        listOf(
        // ==================== 1. 偶像大师全系列（与内置曲库 CSV 对齐） ====================
        IpRule(Regex("(?i)(アイマス|偶像大师|idolm@ster|idolmaster|im@s|1m@5|\\bimas\\b|765\\s*pro|765allstars)"), listOf("偶像大师")),
        IpRule(Regex("(?i)(ミリオンライブ|ミリオン|百万现场|million\\s*live|ミリシタ|millionstars|\\bml\\d+th\\b|≡君彩≡|Chrono-Lexica)"), listOf("偶像大师", "偶像大师 百万现场")),
        IpRule(Regex("(?i)(デレマス|灰姑娘女孩|灰姑娘|cinderella\\s*girls|デレステ|デレアニ|cgss|cinderella\\s*project|\\bu149\\b|\\bss\\d+a\\b)"), listOf("偶像大师", "偶像大师 灰姑娘女孩")),
        IpRule(Regex("(?i)(シャニマス|shiny\\s*colors|283\\s*pro|闪耀色彩|シャニソン|illumination\\s*stars|l'?antica|放課後クライマックスガールズ|alstroemeria|straylight|noctchill|shhis|cometik)"), listOf("偶像大师", "偶像大师 闪耀色彩")),
        IpRule(Regex("(?i)(\\bSideM\\b|315\\s*pro|315\\s*stars|エムステ|サイスタ)"), listOf("偶像大师", "偶像大师 SideM")),
        IpRule(Regex("(?i)(学マス|学园偶像大师|学马仕|gakumas|初星学園|初星学园)"), listOf("偶像大师", "学园偶像大师")),
        IpRule(Regex("(?i)(vα-liv|va-liv|ヴイアライヴ)"), listOf("偶像大师", "偶像大师 vα-liv")),
        IpRule(Regex("(?i)(idolmaster\\.kr|real\\s*girls\\s*project)"), listOf("偶像大师", "偶像大师.KR"), isJapanese = false),
        IpRule(Regex("(?i)(星耀季节|スターリット|スタマス|starlit\\s*season)"), listOf("偶像大师", "偶像大师 星耀季节")),
        IpRule(Regex("(?i)(xenoglossia|ゼノグラシア)"), listOf("偶像大师", "偶像大师 XENOGLOSSIA")),

        // ==================== 2. LoveLive! 系列（严格按子企划划分，组合不作 IP） ====================
        IpRule(Regex("(?i)(love\\s*live!?|ラブライブ|拉拉人)"), listOf("LoveLive!")),
        IpRule(Regex("(?i)(school\\s*idol\\s*project|μ'?s|音乃木坂|\\bprintemps\\b|lily\\s*white|a-rise|ラブライブ初代|lovelive初代|(?:love\\s*live|ラブライブ|μ'?s).*\\bbibi\\b)"), listOf("LoveLive!", "LoveLive! School Idol Project")),
        IpRule(Regex("(?i)(love\\s*live!?\\s*sunshine|ラブライブ!\\s*サンシャイン|aqours|水团|浦之星|浦の星|saint\\s*snow|cyaron|guilty\\s*kiss|(?:aqours|love\\s*live|ラブライブ).*\\bazalea\\b)"), listOf("LoveLive!", "LoveLive! Sunshine!!")),
        IpRule(Regex("(?i)(虹咲|虹ヶ咲|nijigasaki|虹团|a[・·.]zu[・·.]na|qu4rtz|diverdiva|r3birth)"), listOf("LoveLive!", "LoveLive! 虹咲学园学园偶像同好会")),
        IpRule(Regex("(?i)(love\\s*live!?\\s*superstar|ラブライブ!\\s*スーパースター|liella!?|星团|结丘|結ヶ丘|sunny\\s*passion|catchu!?|kaleidoscore|5yncri5e)"), listOf("LoveLive!", "LoveLive! Superstar!!")),
        IpRule(Regex("(?i)(莲之空|蓮ノ空|hasunosora|link\\s*like|スリーズブーケ|cerise\\s*bouquet|dollchestra|みらくらぱーく|mira-cra\\s*park|edel\\s*note)"), listOf("LoveLive!", "LoveLive! 莲之空女学院学园偶像俱乐部")),
        IpRule(Regex("(?i)(幻日夜羽|幻日のヨハネ|yohane\\s*the\\s*parhelion)"), listOf("LoveLive!", "幻日夜羽")),
        IpRule(Regex("(?i)(ikizulive|イキヅライブ|いきづらい部|love\\s*live!?.*bluebird)"), listOf("LoveLive!", "IKIZULIVE! LOVELIVE! BLUEBIRD")),

        // ==================== 3. BanG Dream! 系列（按子企划划分，乐队归歌手栏） ====================
        IpRule(Regex("(?i)(bang\\s*dream|バンドリ|邦邦|garupa|ガルパ|poppin'?party|ポピパ|afterglow|pastel\\*palettes|パスパレ|roselia|ハロー、?ハッピーワールド|hello,?\\s*happy\\s*world|ハロハピ|morfonica|raise\\s*a\\s*suilen|glitter\\*?green)"), listOf("BanG Dream!")),
        IpRule(Regex("(?i)(it'?s\\s*mygo|mygo!!!!!|\\bmygo\\b|迷子集)"), listOf("BanG Dream!", "BanG Dream! It's MyGO!!!!!")),
        IpRule(Regex("(?i)(ave\\s*mujica|母鸡卡|アヴェムジカ)"), listOf("BanG Dream!", "BanG Dream! Ave Mujica")),
        IpRule(Regex("(?i)(梦限大|夢限大みゅーたいぷ|mewtype|ゆめみた)"), listOf("BanG Dream!", "BanG Dream! 梦限大MewType")),
        IpRule(Regex("(?i)(from\\s*argonavis|\\bargonavis\\b|gyroaxia|fantôme\\s*iris|風神rizing|εpsilonφ)"), listOf("BanG Dream!", "from ARGONAVIS")),

        // ==================== 4. 其他音乐 / 偶像 / 乐队跨媒体企划 ====================
        IpRule(Regex("(?i)(世界计划|多彩舞台|彩色舞台|プロジェクトセカイ|プロセカ|project\\s*sekai|\\bpjsk\\b|leo/need|more\\s*more\\s*jump|vivid\\s*bad\\s*squad|wonderlands[×x]showtime|ワンダーランズ|25時、?ナイトコードで|25时，?在night\\s*code|ニーゴ)"), listOf("世界计划 多彩舞台")),
        IpRule(Regex("(?i)(赛马娘|ウマ娘|uma\\s*musume|pretty\\s*derby|特雷森)"), listOf("赛马娘 Pretty Derby")),
        IpRule(Regex("(?i)(少女歌剧|少女☆歌劇|レヴュースタァライト|revue\\s*starlight|スタァライト九九組|九九组)"), listOf("少女歌剧 Revue Starlight")),
        IpRule(Regex("(?i)(girls\\s*band\\s*cry|ガールズバンドクライ|哭泣少女乐队|\\bgbc\\b|トゲナシトゲアリ|togenashi\\s*togeari|无刺有刺|刺刺团|钻石星尘)"), listOf("Girls Band Cry")),
        IpRule(Regex("(?i)(孤独摇滚|ぼっち・?ざ・?ろっく|bocchi\\s*the\\s*rock|結束バンド|结束乐队)"), listOf("孤独摇滚!")),
        IpRule(Regex("(?i)(轻音少女|けいおん|k-on!?|放課後ティータイム|放课后茶会)"), listOf("轻音少女")),
        IpRule(Regex("(?i)(吹响吧！?上低音号|響け！?ユーフォニアム|hibike!?\\s*euphonium|北宇治)"), listOf("吹响吧！上低音号")),
        IpRule(Regex("(?i)(\\bd4dj\\b|happy\\s*around!?|peaky\\s*p-key|photon\\s*maiden|merm4id|燐舞曲|lyrical\\s*lily|unichørd|abyssmare)"), listOf("D4DJ")),
        IpRule(Regex("(?i)(战姬绝唱|戦姫絶唱|symphogear|シンフォギア)"), listOf("战姬绝唱 Symphogear")),
        IpRule(Regex("(?i)(佐贺偶像是传奇|ゾンビランドサガ|zombie\\s*land\\s*saga|フランシュシュ|franchouchou)"), listOf("佐贺偶像是传奇")),
        IpRule(Regex("(?i)(idoly\\s*pride|アイドリープライド|偶像荣耀|月之风暴|サニーピース|trinityaile|liznoir)"), listOf("IDOLY PRIDE")),
        IpRule(Regex("(?i)(闪耀路标|shine\\s*post|シャインポスト)"), listOf("闪耀路标")),
        IpRule(Regex("(?i)(歌之王子殿下|うたの☆プリンスさまっ|うたプリ|uta\\s*no\\s*prince|starish|quartet\\s*night|he★vens)"), listOf("歌之王子殿下")),
        IpRule(Regex("(?i)(偶像梦幻祭|あんさんぶるスターズ|あんスタ|ensemble\\s*stars)"), listOf("偶像梦幻祭")),
        IpRule(Regex("(?i)(偶像星愿|アイドリッシュセブン|アイナナ|idolish7)"), listOf("IDOLiSH7")),
        IpRule(Regex("(?i)(催眠麦克风|ヒプノシスマイク|ヒプマイ|hypnosis\\s*mic)"), listOf("催眠麦克风")),
        IpRule(Regex("(?i)(偶像活动|アイカツ|aikatsu)"), listOf("偶像活动 Aikatsu!")),
        IpRule(Regex("(?i)(美妙天堂|美妙旋律|プリパラ|プリティーリズム|pripara|pretty\\s*rhythm|美妙频道|プリチャン)"), listOf("美妙系列")),
        IpRule(Regex("(?i)(22/7|ナナブンノニジュウニ|ナナニジ)"), listOf("22/7")),
        IpRule(Regex("(?i)(wake\\s*up,?\\s*girls|ウェイクアップガールズ)"), listOf("Wake Up, Girls!")),
        IpRule(Regex("(?i)(tokyo\\s*7th\\s*sisters|ナナシス|t7s)"), listOf("Tokyo 7th Sisters")),
        IpRule(Regex("(?i)(show\\s*by\\s*rock|sb69)"), listOf("SHOW BY ROCK!!")),
        IpRule(Regex("(?i)(推武道|神推偶像登上武道馆|推しが武道館)"), listOf("神推偶像登上武道馆我就死而无憾")),
        IpRule(Regex("(?i)(夜晚的水母不会游泳|夜のクラゲは泳げない|jelee)"), listOf("夜晚的水母不会游泳")),
        IpRule(Regex("(?i)(派对浪客诸葛孔明|パリピ孔明|ya\\s*boy\\s*kongming)"), listOf("派对浪客诸葛孔明")),
        IpRule(Regex("(?i)(vivy|萤石眼之歌|fluorite\\s*eye'?s\\s*song)"), listOf("Vivy -Fluorite Eye's Song-")),
        IpRule(Regex("(?i)(carole\\s*&\\s*tuesday|卡罗尔与星期二|キャロル＆チューズデイ)"), listOf("卡罗尔与星期二")),
        IpRule(Regex("(?i)(摇滚是淑女的爱好|ロックは淑女の嗜みでして|rock\\s*is\\s*a\\s*lady'?s\\s*modesty)"), listOf("摇滚是淑女的爱好")),
        IpRule(Regex("(?i)(前桥魔女|前橋ウィッチーズ|maebashi\\s*witches)"), listOf("前桥魔女")),
        IpRule(Regex("(?i)(蜂蜜与四叶草|ハチミツとクローバー)"), listOf("蜂蜜与四叶草")),
        IpRule(Regex("(?i)(交响情人梦|のだめカンタービレ|nodame\\s*cantabile)"), listOf("交响情人梦")),
        IpRule(Regex("(?i)(白色相簿2|white\\s*album\\s*2|ホワイトアルバム2|wa2)"), listOf("白色相簿2")),
        IpRule(Regex("(?i)(白色相簿(?!2)|white\\s*album(?!\\s*2))"), listOf("白色相簿")),
        IpRule(Regex("(?i)(超时空要塞|マクロス|macross)"), listOf("超时空要塞")),
        IpRule(Regex("(?i)(超时空要塞\\s*7|マクロス\\s*7|macross\\s*7|fire\\s*bomber)"), listOf("超时空要塞", "超时空要塞7")),
        IpRule(Regex("(?i)(超时空要塞\\s*f|超时空要塞\\s*frontier|マクロス\\s*f|マクロスフロンティア|macross\\s*f|雪莉露|兰花·?李)"), listOf("超时空要塞", "超时空要塞F")),
        IpRule(Regex("(?i)(超时空要塞\\s*[Δδ]|超时空要塞\\s*delta|マクロス\\s*[Δδ]|macross\\s*delta|ワルキューレ|walküre|女武神)"), listOf("超时空要塞", "超时空要塞Δ")),

        // ==================== 5. 虚拟歌手 / 东方 / VTuber / 音乐社团 ====================
        IpRule(Regex("(?i)(初音未来|初音ミク|hatsune\\s*miku|\\bmiku\\b|歌姬计划|project\\s*diva|vocaloid|ボカロ|镜音铃|镜音连|鏡音リン|鏡音レン|巡音流歌|巡音ルカ|重音テト|重音teto|kaito|meiko|\\bgumi\\b|v\\s*flower|可不|\\bkafu\\b|歌爱雪|歌愛ユキ|ia\\s*vocaloid)"), listOf("VOCALOID/初音未来")),
        IpRule(Regex("(?i)(洛天依|vsinger|言和|乐正绫|乐正龙牙|徵羽摩柯|墨清弦|星尘|赤羽|诗岸|苍穹|海伊|永夜minus|中文v家|中v)"), listOf("中文VOCALOID/Vsinger"), isJapanese = false),
        IpRule(Regex("(?i)(东方project|東方project|touhou|东方红魔乡|东方妖妖梦|东方永夜抄|东方风神录|东方地灵殿|东方星莲船|东方辉针城|东方绀珠传|东方鬼形兽|东方虹龙洞|东方幻想乡|东方同人|幽闭星光|幽閉サテライト|森罗万象|凋叶棕|晓records|暁records|豚乙女|魂音泉|sound\\s*holic|cool&create|iosys|alstroemeria\\s*records|幻想万华镜)"), listOf("东方Project")),
        IpRule(Regex("(?i)(hololive|ホロライブ|星街すいせい|星街彗星|宝钟玛琳|宝鐘マリン|湊あくあ|凑阿库娅|白上吹雪|兔田佩克拉|森美声|mori\\s*calliope|gawr\\s*gura|常暗永远|常闇トワ|天音彼方|樱巫女|戌神沁音|猫又小粥|角卷绵芽|百鬼绫目|不知火芙蕾雅|雪花菈米|狮白牡丹|尾丸波尔卡|拉普拉斯|沙花叉克萝耶|风真伊吕波|儒乌风亭螺钿|音乃濑奏|一条莉莉华|火威青|轰一|holostars)"), listOf("Hololive")),
        IpRule(Regex("(?i)(彩虹社|にじさんじ|nijisanji|月之美兔|葛叶|叶\\s*nijisanji|壹百满天原莎乐美|rof-mao|chronoir|戌亥床|周央珊瑚|甲斐田晴|加贺美隼人|剑持刀也|不破凑|三枝明那|星川莎拉|樋口枫)"), listOf("彩虹社 Nijisanji")),
        IpRule(Regex("(?i)(神椿|kamitsubaki|v\\.w\\.p|花譜|花谱|理芽|春猿火|ヰ世界情緒|异世界情绪|幸祜|存流|明透)"), listOf("神椿工作室")),
        IpRule(Regex("(?i)(honeyworks|告白实行委员会|告白実行委員会|lip×lip|mona\\s*honeyworks)"), listOf("HoneyWorks")),
        IpRule(Regex("(?i)(阳炎计划|カゲロウプロジェクト|kagerou\\s*project|目隐都市的演绎者|メカクシティアクターズ)"), listOf("阳炎计划")),
        IpRule(Regex("(?i)(milgram|ミルグラム|米尔格拉姆)"), listOf("MILGRAM")),
        IpRule(Regex("(?i)(电音部|denonbu)"), listOf("电音部")),
        IpRule(Regex("(?i)(linked\\s*horizon|sound\\s*horizon|地平线乐团)"), listOf("Sound Horizon")),

        // ==================== 6. Fate / 型月 & 高达 & 魔禁（多层级大 IP） ====================
        IpRule(Regex("(?i)(fate/|fate\\s+(?:stay|zero|grand|apocrypha|extra|strange|kaleid|prototype|samurai)|型月|type-moon)"), listOf("Fate")),
        IpRule(Regex("(?i)(fate/?stay\\s*night|命运之夜|unlimited\\s*blade\\s*works|heaven'?s\\s*feel|命运长夜)"), listOf("Fate", "Fate/stay night")),
        IpRule(Regex("(?i)(fate/?zero)"), listOf("Fate", "Fate/Zero")),
        IpRule(Regex("(?i)(fate/?grand\\s*order|\\bfgo\\b|命运-?冠位指定)"), listOf("Fate", "Fate/Grand Order")),
        IpRule(Regex("(?i)(fate/?apocrypha)"), listOf("Fate", "Fate/Apocrypha")),
        IpRule(Regex("(?i)(fate/?extra|fate/?extella|last\\s*encore)"), listOf("Fate", "Fate/EXTRA")),
        IpRule(Regex("(?i)(魔法少女[☆]?伊莉雅|prisma\\s*illya|プリズマ☆イリヤ)"), listOf("Fate", "魔法少女☆伊莉雅")),
        IpRule(Regex("(?i)(空之境界|空の境界|kara\\s*no\\s*kyoukai)"), listOf("空之境界")),
        IpRule(Regex("(?i)(月姬|月姫|tsukihime|魔法使之夜|魔法使いの夜)"), listOf("月姬")),

        // ==================== 6B. 机动战士高达全系列（严格按 1979→2025 播出/上映时间顺序） ====================
        IpRule(Regex("(?i)(机动战士高达|機動戦士ガンダム|机动武斗传|機動武闘伝|新机动战记|新機動戦記|机动新世纪|機動新世紀|高达|ガンダム|gundam|gのレコンギスタ|g-reco|gquuuuuux|ジークアクス)"), listOf("机动战士高达")),
        IpRule(Regex("(?i)((?:高达|ガンダム|gundam)\\s*0079|初代高达|元祖高达|first\\s*gundam|一年战争|めぐりあい宇宙|机动战士高达\\s*(?:i|ii|iii|剧场版))"), listOf("机动战士高达", "机动战士高达 (0079)")),
        IpRule(Regex("(?i)(机动战士[zζ]高达|机动战士高达\\s*[zζ](?![a-z])|機動戦士[zζ]ガンダム|[zζ]高达|zeta\\s*gundam|gundam\\s*z(?![a-z]))"), listOf("机动战士高达", "机动战士Z高达")),
        IpRule(Regex("(?i)(机动战士高达\\s*zz|機動戦士ガンダム\\s*zz|zz高达|高达\\s*zz|double\\s*zeta|gundam\\s*zz)"), listOf("机动战士高达", "机动战士高达ZZ")),
        IpRule(Regex("(?i)(逆袭的夏亚|逆襲のシャア|char'?s\\s*counterattack)"), listOf("机动战士高达", "机动战士高达 逆袭的夏亚")),
        IpRule(Regex("(?i)(0080|口袋里的战争|口袋中的战争|ポケットの中の戦争|war\\s*in\\s*the\\s*pocket)"), listOf("机动战士高达", "机动战士高达0080 口袋里的战争")),
        IpRule(Regex("(?i)((?:高达|ガンダム|gundam)\\s*f91|\\bf91\\b)"), listOf("机动战士高达", "机动战士高达F91")),
        IpRule(Regex("(?i)(0083|星尘的回忆|星尘作战回忆录|スターダストメモリー|stardust\\s*memory)"), listOf("机动战士高达", "机动战士高达0083 星尘的回忆")),
        IpRule(Regex("(?i)(机动战士v高达|机动战士高达\\s*v(?![a-z])|機動戦士vガンダム|v高达|victory\\s*gundam|gundam\\s*v(?![a-z]))"), listOf("机动战士高达", "机动战士V高达")),
        IpRule(Regex("(?i)(机动武斗传|機動武闘伝|g高达|gガンダム|g\\s*gundam)"), listOf("机动战士高达", "机动武斗传G高达")),
        IpRule(Regex("(?i)(新机动战记|新機動戦記|(?:高达|ガンダム|gundam)\\s*w(?![a-z])|gundam\\s*wing|无尽的华尔兹|endless\\s*waltz)"), listOf("机动战士高达", "新机动战记高达W")),
        IpRule(Regex("(?i)(08ms|第08ms小队|第08ms小隊|08小队|08th\\s*ms\\s*team)"), listOf("机动战士高达", "机动战士高达 第08MS小队")),
        IpRule(Regex("(?i)(机动新世纪|機動新世紀|(?:高达|ガンダム|gundam)\\s*x(?![a-z]))"), listOf("机动战士高达", "机动新世纪高达X")),
        IpRule(Regex("(?i)(∀高达|机动战士高达\\s*∀|倒a高达|逆a高达|turn\\s*a\\s*gundam|∀ガンダム|ターンエー)"), listOf("机动战士高达", "∀高达")),
        IpRule(Regex("(?i)((?:高达|ガンダム|gundam)\\s*seed(?!\\s*(?:destiny|freedom|stargazer|d\\b))|seed\\s*(?:hd|remaster))"), listOf("机动战士高达", "机动战士高达SEED")),
        IpRule(Regex("(?i)(seed\\s*destiny|种命|シード\\s*デスティニー|高达\\s*seed\\s*d\\b)"), listOf("机动战士高达", "机动战士高达SEED DESTINY")),
        IpRule(Regex("(?i)(观星者|スターゲイザー|seed.*stargazer|stargazer.*(?:gundam|高达))"), listOf("机动战士高达", "机动战士高达SEED C.E.73 观星者")),
        IpRule(Regex("(?i)((?:高达|ガンダム|gundam)\\s*00(?![0-9])|蛋蛋高达|高达蛋蛋)"), listOf("机动战士高达", "机动战士高达00")),
        IpRule(Regex("(?i)((?:高达|ガンダム|gundam)\\s*uc(?![a-z])|独角兽高达|机动战士高达独角兽|gundam\\s*unicorn|re:?0096)"), listOf("机动战士高达", "机动战士高达UC")),
        IpRule(Regex("(?i)((?:高达|ガンダム|gundam)\\s*age(?![a-z]))"), listOf("机动战士高达", "机动战士高达AGE")),
        IpRule(Regex("(?i)(高达创战者|ガンダムビルドファイターズ|gundam\\s*build\\s*fighters|创战者|创形者|ガンダムビルドダイバーズ|gundam\\s*build\\s*divers|创战潜行者|build\\s*metaverse)"), listOf("机动战士高达", "高达创战者系列")),
        IpRule(Regex("(?i)(g之复国运动|g的复国运动|g复国|复国运动|gのレコンギスタ|g-reco|reconguista\\s*in\\s*g)"), listOf("机动战士高达", "高达G之复国运动")),
        IpRule(Regex("(?i)((?:高达|ガンダム|gundam).*the\\s*origin|the\\s*origin.*(?:高达|ガンダム|gundam)|高达起源)"), listOf("机动战士高达", "机动战士高达 THE ORIGIN")),
        IpRule(Regex("(?i)(铁血的奥尔芬斯|鉄血のオルフェンズ|铁血孤儿|iron-blooded\\s*orphans)"), listOf("机动战士高达", "机动战士高达 铁血的奥尔芬斯")),
        IpRule(Regex("(?i)(雷霆宙域|サンダーボルト|gundam\\s*thunderbolt)"), listOf("机动战士高达", "机动战士高达 雷霆宙域")),
        IpRule(Regex("(?i)((?:高达|ガンダム|gundam)\\s*nt(?![a-z])|gundam\\s*narrative|高达nt)"), listOf("机动战士高达", "机动战士高达NT")),
        IpRule(Regex("(?i)(闪光的哈萨维|閃光のハサウェイ|hathaway'?s\\s*flash|hathaway)"), listOf("机动战士高达", "机动战士高达 闪光的哈萨维")),
        IpRule(Regex("(?i)(水星的魔女|水星の魔女|witch\\s*from\\s*mercury)"), listOf("机动战士高达", "机动战士高达 水星的魔女")),
        IpRule(Regex("(?i)(seed\\s*freedom|シード\\s*フリーダム)"), listOf("机动战士高达", "机动战士高达SEED FREEDOM")),
        IpRule(Regex("(?i)(gquuuuuux|ジークアクス|夸克斯)"), listOf("机动战士高达", "机动战士高达 GQuuuuuuX")),

        IpRule(Regex("(?i)(魔法禁书目录|とある魔術の禁書目録|toaru\\s*majutsu)"), listOf("魔法禁书目录")),
        IpRule(Regex("(?i)(某科学的超电磁炮|とある科学の超電磁砲|railgun|超电磁炮|超炮)"), listOf("魔法禁书目录", "某科学的超电磁炮")),

        // ==================== 7. 热门动画 IP（经典 + 近年热番） ====================
        IpRule(Regex("(?i)(空色ユーティリティ|空色utility|天蓝色多用途球杆)"), listOf("空色ユーティリティ")),
        IpRule(Regex("(?i)(鬼灭之刃|鬼滅の刃|demon\\s*slayer|kimetsu\\s*no\\s*yaiba)"), listOf("鬼灭之刃")),
        IpRule(Regex("(?i)(进击的巨人|進撃の巨人|attack\\s*on\\s*titan|shingeki\\s*no\\s*kyojin)"), listOf("进击的巨人")),
        IpRule(Regex("(?i)(咒术回战|呪術廻戦|jujutsu\\s*kaisen)"), listOf("咒术回战")),
        IpRule(Regex("(?i)(火影忍者|naruto|ナルト|疾风传|博人传|boruto)"), listOf("火影忍者")),
        IpRule(Regex("(?i)(海贼王|航海王|one\\s*piece|ワンピース)"), listOf("海贼王")),
        IpRule(Regex("(?i)(死神\\s*bleach|\\bbleach\\b|境·?界|ブリーチ|千年血战)"), listOf("死神 BLEACH")),
        IpRule(Regex("(?i)(银魂|銀魂|gintama)"), listOf("银魂")),
        IpRule(Regex("(?i)(名侦探柯南|名探偵コナン|detective\\s*conan)"), listOf("名侦探柯南")),
        IpRule(Regex("(?i)(龙珠|ドラゴンボール|dragon\\s*ball)"), listOf("龙珠")),
        IpRule(Regex("(?i)(圣斗士星矢|聖闘士星矢|saint\\s*seiya)"), listOf("圣斗士星矢")),
        IpRule(Regex("(?i)(灌篮高手|スラムダンク|slam\\s*dunk)"), listOf("灌篮高手")),
        IpRule(Regex("(?i)(排球少年|ハイキュー|haikyu)"), listOf("排球少年!!")),
        IpRule(Regex("(?i)(黑子的篮球|黒子のバスケ|kuroko)"), listOf("黑子的篮球")),
        IpRule(Regex("(?i)(网球王子|テニスの王子様|prince\\s*of\\s*tennis)"), listOf("网球王子")),
        IpRule(Regex("(?i)(蓝色监狱|ブルーロック|blue\\s*lock)"), listOf("蓝色监狱")),
        IpRule(Regex("(?i)(强风吹拂|風が強く吹いている)"), listOf("强风吹拂")),
        IpRule(Regex("(?i)(头文字d|頭文字d|initial\\s*d|mf\\s*ghost)"), listOf("头文字D")),
        IpRule(Regex("(?i)(犬夜叉|inuyasha|半妖的夜叉姬)"), listOf("犬夜叉")),
        IpRule(Regex("(?i)(幽游白书|幽☆遊☆白書|yu\\s*yu\\s*hakusho)"), listOf("幽游白书")),
        IpRule(Regex("(?i)(全职猎人|hunter\\s*[×x]\\s*hunter|ハンター×ハンター)"), listOf("全职猎人")),
        IpRule(Regex("(?i)(钢之炼金术师|鋼の錬金術師|fullmetal\\s*alchemist|\\bfma\\b|钢炼)"), listOf("钢之炼金术师")),
        IpRule(Regex("(?i)(死亡笔记|デスノート|death\\s*note)"), listOf("死亡笔记")),
        IpRule(Regex("(?i)(反叛的鲁路修|叛逆的鲁鲁修|コードギアス|code\\s*geass)"), listOf("反叛的鲁路修")),
        IpRule(Regex("(?i)(新世纪福音战士|エヴァンゲリオン|evangelion|\\beva\\b)"), listOf("新世纪福音战士 EVA")),
        IpRule(Regex("(?i)(天元突破|グレンラガン|gurren\\s*lagann)"), listOf("天元突破")),
        IpRule(Regex("(?i)(魔法少女小圆|魔法少女まどか☆マギカ|madoka\\s*magica|まどマギ|魔圆)"), listOf("魔法少女小圆")),
        IpRule(Regex("(?i)(物语系列|化物语|化物語|伪物语|偽物語|伤物语|傷物語|终物语|終物語|恋物语|猫物语|倾物语|monogatari)"), listOf("物语系列")),
        IpRule(Regex("(?i)(凉宫春日|涼宮ハルヒ|haruhi\\s*suzumiya)"), listOf("凉宫春日的忧郁")),
        IpRule(Regex("(?i)(幸运星|らき☆すた|lucky\\s*star)"), listOf("幸运星")),
        IpRule(Regex("(?i)(日常\\s*nichijou|nichijou|日常动画|日常op|日常ed)"), listOf("日常")),
        IpRule(Regex("(?i)(冰菓|氷菓|hyouka)"), listOf("冰菓")),
        IpRule(Regex("(?i)(中二病也要谈恋爱|中二病でも恋がしたい|chuunibyou)"), listOf("中二病也要谈恋爱")),
        IpRule(Regex("(?i)(境界的彼方|境界の彼方|kyoukai\\s*no\\s*kanata)"), listOf("境界的彼方")),
        IpRule(Regex("(?i)(紫罗兰永恒花园|ヴァイオレット・エヴァーガーデン|violet\\s*evergarden)"), listOf("紫罗兰永恒花园")),
        IpRule(Regex("(?i)(小林家的龙女仆|小林さんちのメイドラゴン|maid\\s*dragon)"), listOf("小林家的龙女仆")),
        IpRule(Regex("(?i)(刀剑神域|ソードアート・オンライン|sword\\s*art\\s*online|\\bsao\\b)"), listOf("刀剑神域")),
        IpRule(Regex("(?i)(加速世界|アクセル・ワールド|accel\\s*world)"), listOf("加速世界")),
        IpRule(Regex("(?i)(约会大作战|デート・ア・ライブ|date\\s*a\\s*live)"), listOf("约会大作战")),
        IpRule(Regex("(?i)(re:?\\s*从零开始|re:?\\s*zero|リゼロ|从零开始的异世界生活)"), listOf("Re:从零开始的异世界生活")),
        IpRule(Regex("(?i)(为美好的世界献上祝福|この素晴らしい世界に祝福を|konosuba|このすば|美好世界)"), listOf("为美好的世界献上祝福！")),
        IpRule(Regex("(?i)(overlord|不死者之王|オーバーロード|骨王)"), listOf("Overlord")),
        IpRule(Regex("(?i)(关于我转生变成史莱姆|転生したらスライム|転スラ|萌王)"), listOf("关于我转生变成史莱姆这档事")),
        IpRule(Regex("(?i)(无职转生|無職転生|mushoku\\s*tensei)"), listOf("无职转生")),
        IpRule(Regex("(?i)(盾之勇者成名录|盾の勇者の成り上がり|shield\\s*hero)"), listOf("盾之勇者成名录")),
        IpRule(Regex("(?i)(游戏人生|ノーゲーム・ノーライフ|no\\s*game\\s*no\\s*life|\\bngnl\\b)"), listOf("游戏人生")),
        IpRule(Regex("(?i)(斩[・·.]赤红之瞳|アカメが斬る|akame\\s*ga\\s*kill)"), listOf("斩·赤红之瞳")),
        IpRule(Regex("(?i)(东京食尸鬼|东京喰种|東京喰種|tokyo\\s*ghoul)"), listOf("东京食尸鬼")),
        IpRule(Regex("(?i)(寄生兽|寄生獣|parasyte)"), listOf("寄生兽")),
        IpRule(Regex("(?i)(心理测量者|psycho-pass|サイコパス)"), listOf("心理测量者 PSYCHO-PASS")),
        IpRule(Regex("(?i)(罪恶王冠|ギルティクラウン|guilty\\s*crown)"), listOf("罪恶王冠")),
        IpRule(Regex("(?i)(甲铁城的卡巴内瑞|甲鉄城のカバネリ|kabaneri)"), listOf("甲铁城的卡巴内瑞")),
        IpRule(Regex("(?i)(darling\\s*in\\s*the\\s*franxx|国家队|ダーリン・イン・ザ・フランキス)"), listOf("Darling in the FRANXX")),
        IpRule(Regex("(?i)(86-?不存在的战区|86―エイティシックス―|eighty-six)"), listOf("86-不存在的战区-")),
        IpRule(Regex("(?i)(莉可丽丝|リコリス・リコイル|lycoris\\s*recoil|蒜番)"), listOf("莉可丽丝 Lycoris Recoil")),
        IpRule(Regex("(?i)(链锯人|电锯人|チェンソーマン|chainsaw\\s*man)"), listOf("链锯人")),
        IpRule(Regex("(?i)(间谍过家家|spy\\s*[×x]\\s*family|スパイファミリー)"), listOf("间谍过家家")),
        IpRule(Regex("(?i)(我推的孩子|【推しの子】|推しの子|oshi\\s*no\\s*ko|推子)"), listOf("我推的孩子")),
        IpRule(Regex("(?i)(葬送的芙莉莲|葬送のフリーレン|frieren)"), listOf("葬送的芙莉莲")),
        IpRule(Regex("(?i)(药屋少女的呢喃|药师少女的独语|薬屋のひとりごと|apothecary\\s*diaries)"), listOf("药屋少女的呢喃")),
        IpRule(Regex("(?i)(迷宫饭|ダンジョン飯|delicious\\s*in\\s*dungeon)"), listOf("迷宫饭")),
        IpRule(Regex("(?i)(胆大党|超自然武装当哒当|ダンダダン|dandadan)"), listOf("胆大党")),
        IpRule(Regex("(?i)(败犬女主太多了|負けヒロインが多すぎる|マケイン|makeine)"), listOf("败犬女主太多了！")),
        IpRule(Regex("(?i)(青春猪头少年|青春ブタ野郎|青猪|bunny\\s*girl\\s*senpai)"), listOf("青春猪头少年系列")),
        IpRule(Regex("(?i)(辉夜大小姐|かぐや様は告らせたい|kaguya-sama)"), listOf("辉夜大小姐想让我告白")),
        IpRule(Regex("(?i)(五等分的新娘|五等分の花嫁|quintessential\\s*quintuplets)"), listOf("五等分的新娘")),
        IpRule(Regex("(?i)(租借女友|彼女、お借りします|rent-a-girlfriend)"), listOf("租借女友")),
        IpRule(Regex("(?i)(堀与宫村|ホリミヤ|horimiya)"), listOf("堀与宫村")),
        IpRule(Regex("(?i)(更衣人偶坠入爱河|その着せ替え人形は恋をする|dress-up\\s*darling)"), listOf("更衣人偶坠入爱河")),
        IpRule(Regex("(?i)(四月是你的谎言|四月は君の嘘|your\\s*lie\\s*in\\s*april)"), listOf("四月是你的谎言")),
        IpRule(Regex("(?i)(未闻花名|あの日見た花の名前を僕達はまだ知らない|あの花|anohana)"), listOf("未闻花名")),
        IpRule(Regex("(?i)(龙与虎|とらドラ|toradora)"), listOf("龙与虎")),
        IpRule(Regex("(?i)(樱花庄的宠物女孩|さくら荘のペットな彼女|sakurasou)"), listOf("樱花庄的宠物女孩")),
        IpRule(Regex("(?i)(路人女主的养成方法|冴えない彼女の育てかた|saekano)"), listOf("路人女主的养成方法")),
        IpRule(Regex("(?i)(我的青春恋爱物语果然有问题|やはり俺の青春ラブコメ|俺ガイル|春物|oregairu)"), listOf("我的青春恋爱物语果然有问题")),
        IpRule(Regex("(?i)(伪恋|ニセコイ|nisekoi)"), listOf("伪恋")),
        IpRule(Regex("(?i)(擅长捉弄的高木同学|からかい上手の高木さん|takagi-san)"), listOf("擅长捉弄的高木同学")),
        IpRule(Regex("(?i)(请问您今天要来点兔子吗|ご注文はうさぎですか|ごちうさ|点兔|gochiusa)"), listOf("请问您今天要来点兔子吗？")),
        IpRule(Regex("(?i)(黄金拼图|きんいろモザイク|kin-iro\\s*mosaic)"), listOf("黄金拼图")),
        IpRule(Regex("(?i)(摇曳露营|ゆるキャン|yuru\\s*camp|laid-back\\s*camp)"), listOf("摇曳露营△")),
        IpRule(Regex("(?i)(摇曳百合|ゆるゆり|yuru\\s*yuri)"), listOf("摇曳百合")),
        IpRule(Regex("(?i)(街角魔族|まちカドまぞく|machikado\\s*mazoku)"), listOf("街角魔族")),
        IpRule(Regex("(?i)(天使降临到我身边|私に天使が舞い降りた|wataten)"), listOf("天使降临到我身边")),
        IpRule(Regex("(?i)(干物妹！?小埋|干物妹！?うまるちゃん|umaru)"), listOf("干物妹！小埋")),
        IpRule(Regex("(?i)(悠哉日常大王|のんのんびより|non\\s*non\\s*biyori)"), listOf("悠哉日常大王")),
        IpRule(Regex("(?i)(向山进发|ヤマノススメ|yama\\s*no\\s*susume)"), listOf("向山进发")),
        IpRule(Regex("(?i)(齐木楠雄的灾难|斉木楠雄のΨ難|saiki\\s*k)"), listOf("齐木楠雄的灾难")),
        IpRule(Regex("(?i)(碧蓝之海|ぐらんぶる|grand\\s*blue)"), listOf("碧蓝之海")),
        IpRule(Regex("(?i)(男子高中生的日常|男子高校生の日常)"), listOf("男子高中生的日常")),
        IpRule(Regex("(?i)(女高中生的虚度日常|女子高生の無駄づかい)"), listOf("女高中生的虚度日常")),
        IpRule(Regex("(?i)(一拳超人|ワンパンマン|one\\s*punch\\s*man)"), listOf("一拳超人")),
        IpRule(Regex("(?i)(灵能百分百|モブサイコ100|mob\\s*psycho)"), listOf("灵能百分百")),
        IpRule(Regex("(?i)(jojo的奇妙冒险|ジョジョの奇妙な冒険|\\bjojo\\b)"), listOf("JoJo的奇妙冒险")),
        IpRule(Regex("(?i)(文豪野犬|文豪ストレイドッグス|bungou\\s*stray\\s*dogs)"), listOf("文豪野犬")),
        IpRule(Regex("(?i)(夏目友人帐|夏目友人帳|natsume\\s*yuujinchou)"), listOf("夏目友人帐")),
        IpRule(Regex("(?i)(虫师|蟲師|mushishi)"), listOf("虫师")),
        IpRule(Regex("(?i)(萤火之森|蛍火の杜へ)"), listOf("萤火之森")),
        IpRule(Regex("(?i)(黑执事|黒執事|black\\s*butler)"), listOf("黑执事")),
        IpRule(Regex("(?i)(家庭教师|家庭教師ヒットマンreborn|hitman\\s*reborn)"), listOf("家庭教师 HITMAN REBORN!")),
        IpRule(Regex("(?i)(驱魔少年|d\\.gray-man)"), listOf("驱魔少年")),
        IpRule(Regex("(?i)(妖精的尾巴|フェアリーテイル|fairy\\s*tail)"), listOf("妖精的尾巴")),
        IpRule(Regex("(?i)(七大罪|七つの大罪|seven\\s*deadly\\s*sins)"), listOf("七大罪")),
        IpRule(Regex("(?i)(我的英雄学院|僕のヒーローアカデミア|hero\\s*academia)"), listOf("我的英雄学院")),
        IpRule(Regex("(?i)(黑色五叶草|ブラッククローバー|black\\s*clover)"), listOf("黑色五叶草")),
        IpRule(Regex("(?i)(炎炎消防队|炎炎ノ消防隊|fire\\s*force)"), listOf("炎炎消防队")),
        IpRule(Regex("(?i)(电光超人古立特|ssss\\.?gridman|ssss\\.?dynazenon|gridman\\s*universe|电光机王)"), listOf("SSSS.古立特宇宙")),
        IpRule(Regex("(?i)(赛博朋克[：:]?边缘行者|cyberpunk\\s*edgerunners|边缘行者)"), listOf("赛博朋克：边缘行者")),
        IpRule(Regex("(?i)(双城之战|arcane\\s*league)"), listOf("英雄联盟：双城之战"), isJapanese = false),
        IpRule(Regex("(?i)(数码宝贝|数码暴龙|デジモン|digimon)"), listOf("数码宝贝")),
        IpRule(Regex("(?i)(游戏王|遊☆戯☆王|yu-gi-oh)"), listOf("游戏王")),
        IpRule(Regex("(?i)(宝可梦|精灵宝可梦|神奇宝贝|ポケットモンスター|pokemon|pokémon)"), listOf("宝可梦")),
        IpRule(Regex("(?i)(哆啦a梦|ドラえもん|doraemon|机器猫)"), listOf("哆啦A梦")),
        IpRule(Regex("(?i)(蜡笔小新|クレヨンしんちゃん|crayon\\s*shin-chan)"), listOf("蜡笔小新")),
        IpRule(Regex("(?i)(樱桃小丸子|ちびまる子ちゃん)"), listOf("樱桃小丸子")),
        IpRule(Regex("(?i)(美少女战士|美少女戦士セーラームーン|sailor\\s*moon)"), listOf("美少女战士")),
        IpRule(Regex("(?i)(魔卡少女樱|百变小樱|カードキャプターさくら|cardcaptor\\s*sakura)"), listOf("魔卡少女樱")),
        IpRule(Regex("(?i)(光之美少女|プリキュア|precure|pretty\\s*cure)"), listOf("光之美少女")),
        IpRule(Regex("(?i)(守护甜心|しゅごキャラ|shugo\\s*chara)"), listOf("守护甜心")),
        IpRule(Regex("(?i)(棋魂|ヒカルの碁|hikaru\\s*no\\s*go)"), listOf("棋魂")),
        IpRule(Regex("(?i)(中华小当家|中華一番)"), listOf("中华小当家")),
        IpRule(Regex("(?i)(四驱兄弟|爆走兄弟レッツ&ゴー)"), listOf("四驱兄弟")),
        IpRule(Regex("(?i)(星际牛仔|カウボーイビバップ|cowboy\\s*bebop)"), listOf("星际牛仔")),
        IpRule(Regex("(?i)(混沌武士|サムライチャンプルー|samurai\\s*champloo)"), listOf("混沌武士")),
        IpRule(Regex("(?i)(攻壳机动队|攻殻機動隊|ghost\\s*in\\s*the\\s*shell)"), listOf("攻壳机动队")),
        IpRule(Regex("(?i)(交响诗篇|交響詩篇エウレカセブン|eureka\\s*seven)"), listOf("交响诗篇")),
        IpRule(Regex("(?i)(全金属狂潮|フルメタル・パニック|full\\s*metal\\s*panic)"), listOf("全金属狂潮")),
        IpRule(Regex("(?i)(旋风管家|ハヤテのごとく|hayate\\s*no\\s*gotoku)"), listOf("旋风管家")),
        IpRule(Regex("(?i)(零之使魔|ゼロの使い魔|zero\\s*no\\s*tsukaima)"), listOf("零之使魔")),
        IpRule(Regex("(?i)(灼眼的夏娜|灼眼のシャナ|shakugan\\s*no\\s*shana)"), listOf("灼眼的夏娜")),
        IpRule(Regex("(?i)(狼与香辛料|狼と香辛料|spice\\s*and\\s*wolf)"), listOf("狼与香辛料")),
        IpRule(Regex("(?i)(无头骑士异闻录|デュラララ|durarara)"), listOf("无头骑士异闻录")),
        IpRule(Regex("(?i)(黑之契约者|darker\\s*than\\s*black)"), listOf("黑之契约者")),
        IpRule(Regex("(?i)(天降之物|そらのおとしもの)"), listOf("天降之物")),
        IpRule(Regex("(?i)(出包王女|to\\s*loveる|tolove)"), listOf("出包王女")),
        IpRule(Regex("(?i)(噬魂师|ソウルイーター|soul\\s*eater)"), listOf("噬魂师")),
        IpRule(Regex("(?i)(野良神|ノラガミ|noragami)"), listOf("野良神")),
        IpRule(Regex("(?i)(终结的炽天使|終わりのセラフ|seraph\\s*of\\s*the\\s*end)"), listOf("终结的炽天使")),
        IpRule(Regex("(?i)(黑岩射手|ブラック★ロックシューター|black\\s*rock\\s*shooter)"), listOf("黑岩射手")),
        IpRule(Regex("(?i)(约定的梦幻岛|約束のネバーランド|promised\\s*neverland)"), listOf("约定的梦幻岛")),
        IpRule(Regex("(?i)(来自深渊|メイドインアビス|made\\s*in\\s*abyss)"), listOf("来自深渊")),
        IpRule(Regex("(?i)(宝石之国|宝石の国|land\\s*of\\s*the\\s*lustrous)"), listOf("宝石之国")),
        IpRule(Regex("(?i)(少女终末旅行|少女終末旅行|girls'?\\s*last\\s*tour)"), listOf("少女终末旅行")),
        IpRule(Regex("(?i)(奇蛋物语|ワンダーエッグ・プライオリティ|wonder\\s*egg\\s*priority)"), listOf("奇蛋物语")),
        IpRule(Regex("(?i)(跃动青春|スキップとローファー|skip\\s*and\\s*loafer)"), listOf("跃动青春")),
        IpRule(Regex("(?i)(我心里危险的东西|僕の心のヤバイやつ|僕ヤバ|dangers\\s*in\\s*my\\s*heart)"), listOf("我心里危险的东西")),
        IpRule(Regex("(?i)(地狱乐|地獄楽|hell'?s\\s*paradise)"), listOf("地狱乐")),
        IpRule(Regex("(?i)(天国大魔境|heavenly\\s*delusion)"), listOf("天国大魔境")),
        IpRule(Regex("(?i)(不死不幸|アンデッドアンラック|undead\\s*unluck)"), listOf("不死不幸")),
        IpRule(Regex("(?i)(香格里拉边境|シャングリラ・フロンティア|shangri-la\\s*frontier)"), listOf("香格里拉边境")),
        IpRule(Regex("(?i)(怪兽8号|怪獣8号|kaiju\\s*no\\.?\\s*8)"), listOf("怪兽8号")),
        IpRule(Regex("(?i)(防风少年|wind\\s*breaker|ウィンドブレイカー)"), listOf("防风少年")),
        IpRule(Regex("(?i)(鹿乃子乃子乃子虎视眈眈|しかのこのこのここしたんたん|鹿乃子)"), listOf("鹿乃子乃子乃子虎视眈眈")),
        IpRule(Regex("(?i)(不时轻声地以俄语遮羞的邻座艾莉同学|時々ボソッとロシア語でデレる|邻座艾莉同学|ロシデレ)"), listOf("不时轻声地以俄语遮羞的邻座艾莉同学")),
        IpRule(Regex("(?i)(2\\.5次元的诱惑|2\\.5次元の誘惑)"), listOf("2.5次元的诱惑")),
        IpRule(Regex("(?i)(青之箱|蓝箱|アオのハコ|blue\\s*box)"), listOf("青之箱")),
        IpRule(Regex("(?i)(坂本日常|sakamoto\\s*days|サカモトデイズ)"), listOf("坂本日常")),
        IpRule(Regex("(?i)(金牌得主|メダリスト|medalist)"), listOf("金牌得主")),
        IpRule(Regex("(?i)(我独自升级|俺だけレベルアップな件|solo\\s*leveling)"), listOf("我独自升级")),
        IpRule(Regex("(?i)(物理魔法使马修|マッシュル|mashle)"), listOf("物理魔法使马修")),
        IpRule(Regex("(?i)(石纪元|dr\\.?\\s*stone|新石纪)"), listOf("石纪元 Dr.STONE")),
        IpRule(Regex("(?i)(鬼灯的冷彻|鬼灯の冷徹)"), listOf("鬼灯的冷彻")),
        IpRule(Regex("(?i)(滑头鬼之孙|ぬらりひょんの孫)"), listOf("滑头鬼之孙")),
        IpRule(Regex("(?i)(元气少女缘结神|神様はじめました)"), listOf("元气少女缘结神")),
        IpRule(Regex("(?i)(水果篮子|フルーツバスケット|fruits\\s*basket)"), listOf("水果篮子")),
        IpRule(Regex("(?i)(好想告诉你|君に届け|kimi\\s*ni\\s*todoke)"), listOf("好想告诉你")),
        IpRule(Regex("(?i)(会长是女仆大人|会長はメイド様)"), listOf("会长是女仆大人")),
        IpRule(Regex("(?i)(樱兰高校男公关部|桜蘭高校ホスト部)"), listOf("樱兰高校男公关部")),
        IpRule(Regex("(?i)(玉子市场|たまこまーけっと|玉子爱情故事)"), listOf("玉子市场")),
        IpRule(Regex("(?i)(轻拍翻转小魔女|フリップフラッパーズ|flip\\s*flappers)"), listOf("轻拍翻转小魔女")),
        IpRule(Regex("(?i)(斩服少女|キルラキル|kill\\s*la\\s*kill)"), listOf("斩服少女 KILL la KILL")),
        IpRule(Regex("(?i)(小魔女学园|リトルウィッチアカデミア|little\\s*witch\\s*academia)"), listOf("小魔女学园")),
        IpRule(Regex("(?i)(吊带袜天使|panty\\s*&\\s*stocking)"), listOf("吊带袜天使")),
        IpRule(Regex("(?i)(回转企鹅罐|輪るピングドラム)"), listOf("回转企鹅罐")),
        IpRule(Regex("(?i)(少女革命|少女革命ウテナ)"), listOf("少女革命")),
        IpRule(Regex("(?i)(鲁邦三世|ルパン三世|lupin\\s*iii)"), listOf("鲁邦三世")),
        IpRule(Regex("(?i)(城市猎人|シティーハンター|city\\s*hunter)"), listOf("城市猎人")),
        IpRule(Regex("(?i)(北斗神拳|北斗の拳)"), listOf("北斗神拳")),
        IpRule(Regex("(?i)(浪客剑心|るろうに剣心|kenshin)"), listOf("浪客剑心")),
        IpRule(Regex("(?i)(地缚少年花子君|地縛少年花子くん)"), listOf("地缚少年花子君")),
        IpRule(Regex("(?i)(入间同学入魔了|魔入りました！入間くん)"), listOf("入间同学入魔了")),
        IpRule(Regex("(?i)(国王排名|王様ランキング)"), listOf("国王排名")),
        IpRule(Regex("(?i)(电波女与青春男|電波女と青春男)"), listOf("电波女与青春男")),
        IpRule(Regex("(?i)(妄想学生会|生徒会役員共)"), listOf("妄想学生会")),
        IpRule(Regex("(?i)(日常系的异能战斗|異能バトルは日常系のなかで)"), listOf("日常系的异能战斗")),
        IpRule(Regex("(?i)(可塑性记忆|プラスティック・メモリーズ|plastic\\s*memories)"), listOf("可塑性记忆")),
        IpRule(Regex("(?i)(末日时在做什么|終末なにしてますか|末日三问|すかすか)"), listOf("末日时在做什么？")),
        IpRule(Regex("(?i)(来自风平浪静的明天|凪のあすから|nagi\\s*no\\s*asukara)"), listOf("来自风平浪静的明天")),
        IpRule(Regex("(?i)(白箱|shirobako|シロバコ)"), listOf("白箱 SHIROBAKO")),
        IpRule(Regex("(?i)(花开伊吕波|花咲くいろは)"), listOf("花开伊吕波")),
        IpRule(Regex("(?i)(真实之泪|true\\s*tears)"), listOf("真实之泪")),
        IpRule(Regex("(?i)(月色真美|月がきれい)"), listOf("月色真美")),
        IpRule(Regex("(?i)(比宇宙更远的地方|宇宙よりも遠い場所|小南极)"), listOf("比宇宙更远的地方")),
        IpRule(Regex("(?i)(三月的狮子|3月のライオン)"), listOf("三月的狮子")),
        IpRule(Regex("(?i)(昭和元禄落语心中|昭和元禄落語心中)"), listOf("昭和元禄落语心中")),
        IpRule(Regex("(?i)(乒乓\\s*ping\\s*pong|ピンポン\\s*the\\s*animation)"), listOf("乒乓")),
        IpRule(Regex("(?i)(四叠半神话大系|四畳半神話大系)"), listOf("四叠半神话大系")),
        IpRule(Regex("(?i)(暗杀教室|暗殺教室|assassination\\s*classroom)"), listOf("暗杀教室")),
        IpRule(Regex("(?i)(食戟之灵|食戟のソーマ|food\\s*wars)"), listOf("食戟之灵")),
        IpRule(Regex("(?i)(血界战线|血界戦線|kekkai\\s*sensen)"), listOf("血界战线")),
        IpRule(Regex("(?i)(境界触发者|ワールドトリガー|world\\s*trigger)"), listOf("境界触发者")),
        IpRule(Regex("(?i)(极黑的布伦希尔特|極黒のブリュンヒルデ)"), listOf("极黑的布伦希尔特")),
        IpRule(Regex("(?i)(妖精的旋律|エルフェンリート|elfen\\s*lied)"), listOf("妖精的旋律")),
        IpRule(Regex("(?i)(未来日记|未来日記|mirai\\s*nikki)"), listOf("未来日记")),
        IpRule(Regex("(?i)(寒蝉鸣泣之时|ひぐらしのなく頃に|higurashi)"), listOf("寒蝉鸣泣之时")),
        IpRule(Regex("(?i)(海猫鸣泣之时|うみねこのなく頃に|umineko)"), listOf("海猫鸣泣之时")),
        IpRule(Regex("(?i)(命运石之门|シュタインズ・ゲート|steins;?gate)"), listOf("命运石之门")),
        IpRule(Regex("(?i)(clannad|クラナド|团子大家族)"), listOf("CLANNAD")),
        IpRule(Regex("(?i)(angel\\s*beats|天使的心跳|エンジェルビーツ)"), listOf("Angel Beats!")),
        IpRule(Regex("(?i)(charlotte.*(?:op|ed|动画|麻枝准)|夏洛特动画|シャーロット)"), listOf("Charlotte")),
        IpRule(Regex("(?i)(little\\s*busters|リトルバスターズ)"), listOf("Little Busters!")),
        IpRule(Regex("(?i)(summer\\s*pockets|サマーポケッツ)"), listOf("Summer Pockets")),
        IpRule(Regex("(?i)(key社|雪之少女|kanon\\s*key|鸟之诗|鳥の詩|air\\s*key)"), listOf("Key社作品")),
        IpRule(Regex("(?i)(重写人生|rewrite\\s*key|リライト\\s*key)"), listOf("Rewrite")),
        IpRule(Regex("(?i)(永恒之蓝|蓝海少女|あまんちゅ)"), listOf("蓝海少女")),
        IpRule(Regex("(?i)(水星领航员|aria\\s*the\\s*(?:animation|natural|origination))"), listOf("水星领航员 ARIA")),
        IpRule(Regex("(?i)(奇诺之旅|キノの旅)"), listOf("奇诺之旅")),
        IpRule(Regex("(?i)(魔女之旅|魔女の旅々|wandering\\s*witch)"), listOf("魔女之旅")),
        IpRule(Regex("(?i)(转生王女与天才千金|転生王女と天才令嬢)"), listOf("转生王女与天才千金的魔法革命")),
        IpRule(Regex("(?i)(转生恶役只好拔除破灭旗标|乙女ゲームの破滅フラグ|猴王|はめふら)"), listOf("转生恶役大小姐")),
        IpRule(Regex("(?i)(想要成为影之实力者|陰の実力者になりたくて|暗影大人)"), listOf("想要成为影之实力者！")),
        IpRule(Regex("(?i)(平职|平凡职业造就世界最强|ありふれた職業で世界最強)"), listOf("平凡职业造就世界最强")),
        IpRule(Regex("(?i)(哥布林杀手|ゴブリンスレイヤー|goblin\\s*slayer)"), listOf("哥布林杀手")),
        IpRule(Regex("(?i)(幼女战记|幼女戦記|youjo\\s*senki)"), listOf("幼女战记")),
        IpRule(Regex("(?i)(记录的地平线|ログ・ホライズン|log\\s*horizon)"), listOf("记录的地平线")),
        IpRule(Regex("(?i)(灰与幻想的格林姆迦尔|灰と幻想のグリムガル)"), listOf("灰与幻想的格林姆迦尔")),
        IpRule(Regex("(?i)(慎勇|这个勇者明明超强却过分慎重|慎重勇者)"), listOf("慎重勇者")),
        IpRule(Regex("(?i)(异世界舅舅|異世界おじさん)"), listOf("异世界舅舅")),
        IpRule(Regex("(?i)(异世界四重奏|異世界かるてっと)"), listOf("异世界四重奏")),
        IpRule(Regex("(?i)(在地下城寻求邂逅是否搞错了什么|ダンジョンに出会いを求めるのは間違っているだろうか|地错|ダンまち)"), listOf("在地下城寻求邂逅是否搞错了什么")),
        IpRule(Regex("(?i)(关于邻家的天使大人|お隣の天使様にいつの間にか駄目人間にされていた件|邻家天使)"), listOf("关于邻家的天使大人不知不觉把我惯成了废人这档子事")),
        IpRule(Regex("(?i)(山田君与Lv999的恋爱|山田くんとLv999の恋をする)"), listOf("和山田谈场Lv999的恋爱")),
        IpRule(Regex("(?i)(古见同学有交流障碍症|古見さんは、コミュ症です|komi\\s*can'?t\\s*communicate)"), listOf("古见同学有交流障碍症")),
        IpRule(Regex("(?i)(式守同学不只可爱而已|可愛いだけじゃない式守さん)"), listOf("式守同学不只可爱而已")),
        IpRule(Regex("(?i)(总之就是非常可爱|トニカクカワイイ|tonikaku\\s*kawaii)"), listOf("总之就是非常可爱")),
        IpRule(Regex("(?i)(擅长逃跑的殿下|逃げ上手の若君)"), listOf("擅长逃跑的殿下")),
        IpRule(Regex("(?i)(义妹生活|義妹生活)"), listOf("义妹生活")),
        IpRule(Regex("(?i)(小市民系列|小市民シリーズ)"), listOf("小市民系列")),
        IpRule(Regex("(?i)(双星之阴阳师|双星の陰陽師)"), listOf("双星之阴阳师")),
        IpRule(Regex("(?i)(滑板无限|sk8\\s*the\\s*infinity|エスケーエイト)"), listOf("无限滑板 SK8")),
        IpRule(Regex("(?i)(冰上的尤里|ユーリ!!!\\s*on\\s*ice|yuri\\s*on\\s*ice)"), listOf("冰上的尤里")),
        IpRule(Regex("(?i)(free!\\s*男子游泳部|男子游泳部|free!\\s*iwatobi)"), listOf("Free! 男子游泳部")),
        IpRule(Regex("(?i)(飙速宅男|弱虫ペダル|yowamushi\\s*pedal)"), listOf("飙速宅男")),
        IpRule(Regex("(?i)(钻石王牌|ダイヤのa|ace\\s*of\\s*diamond)"), listOf("钻石王牌")),
        IpRule(Regex("(?i)(花牌情缘|ちはやふる|chihayafuru)"), listOf("花牌情缘")),
        IpRule(Regex("(?i)(强袭魔女|ストライクウィッチーズ|strike\\s*witches)"), listOf("强袭魔女")),
        IpRule(Regex("(?i)(少女与战车|ガールズ&パンツァー|ガルパン|girls\\s*und\\s*panzer)"), listOf("少女与战车")),
        IpRule(Regex("(?i)(舰队collection|艦隊これくしょん|艦これ|舰c|kancolle)"), listOf("舰队Collection")),
        IpRule(Regex("(?i)(刀剑乱舞|刀剣乱舞|touken\\s*ranbu)"), listOf("刀剑乱舞")),
        IpRule(Regex("(?i)(魔法少女奈叶|魔法少女リリカルなのは|lyrical\\s*nanoha)"), listOf("魔法少女奈叶")),
        IpRule(Regex("(?i)(某科学的一方通行|とある科学の一方通行)"), listOf("魔法禁书目录", "某科学的一方通行")),
        IpRule(Regex("(?i)(问题儿童都来自异世界|問題児たちが異世界から来るそうですよ)"), listOf("问题儿童都来自异世界？")),
        IpRule(Regex("(?i)(打工吧！?魔王大人|はたらく魔王さま)"), listOf("打工吧！魔王大人")),
        IpRule(Regex("(?i)(我的妹妹哪有这么可爱|俺の妹がこんなに可愛いわけがない|俺妹)"), listOf("我的妹妹哪有这么可爱！")),
        IpRule(Regex("(?i)(埃罗芒阿老师|エロマンガ先生|eromanga\\s*sensei)"), listOf("埃罗芒阿老师")),
        IpRule(Regex("(?i)(缘之空|ヨスガノソラ|yosuga\\s*no\\s*sora)"), listOf("缘之空")),
        IpRule(Regex("(?i)(日在校园|school\\s*days)"), listOf("日在校园")),
        IpRule(Regex("(?i)(笨蛋测验召唤兽|バカとテストと召喚獣)"), listOf("笨蛋、测验、召唤兽")),
        IpRule(Regex("(?i)(我的朋友很少|僕は友達が少ない|友少)"), listOf("我的朋友很少")),
        IpRule(Regex("(?i)(学生会的一己之见|生徒会の一存)"), listOf("学生会的一己之见")),
        IpRule(Regex("(?i)(潜行吧！?奈亚子|這いよれ!\\s*ニャル子さん)"), listOf("潜行吧！奈亚子")),
        IpRule(Regex("(?i)(龙王的工作|りゅうおうのおしごと)"), listOf("龙王的工作！")),
        IpRule(Regex("(?i)(回复术士的重启人生|回復術士のやり直し)"), listOf("回复术士的重启人生")),
        IpRule(Regex("(?i)(魔法科高中的劣等生|魔法科高校の劣等生|魔劣)"), listOf("魔法科高中的劣等生")),
        IpRule(Regex("(?i)(噬血狂袭|ストライク・ザ・ブラッド|strike\\s*the\\s*blood)"), listOf("噬血狂袭")),
        IpRule(Regex("(?i)(恶魔高校|ハイスクールd×d|high\\s*school\\s*dxd)"), listOf("恶魔高校D×D")),
        IpRule(Regex("(?i)(机巧少女不会受伤|機巧少女は傷つかない)"), listOf("机巧少女不会受伤")),
        IpRule(Regex("(?i)(绝对双刃|アブソリュート・デュオ)"), listOf("绝对双刃")),
        IpRule(Regex("(?i)(落第骑士英雄谭|落第騎士の英雄譚)"), listOf("落第骑士英雄谭")),
        IpRule(Regex("(?i)(境界线上的地平线|境界線上のホライゾン)"), listOf("境界线上的地平线")),
        IpRule(Regex("(?i)(重装武器|ヘヴィーオブジェクト)"), listOf("重装武器")),
        IpRule(Regex("(?i)(革命机valvrave|革命機ヴァルヴレイヴ|valvrave)"), listOf("革命机Valvrave")),
        IpRule(Regex("(?i)(aldnoah\\.?zero|アルドノア・ゼロ|a/z)"), listOf("ALDNOAH.ZERO")),
        IpRule(Regex("(?i)(翠星之加尔刚蒂亚|翠星のガルガンティア)"), listOf("翠星之加尔刚蒂亚")),
        IpRule(Regex("(?i)(创圣的大天使|創聖のアクエリオン|aquarion)"), listOf("创圣的大天使")),
        IpRule(Regex("(?i)(苍穹之法芙娜|蒼穹のファフナー|fafner)"), listOf("苍穹之法芙娜")),
        IpRule(Regex("(?i)(翼年代记|ツバサ・クロニクル|tsubasa)"), listOf("翼·年代记")),
        IpRule(Regex("(?i)(xxxholic|四月一日君寻)"), listOf("xxxHOLiC")),
        IpRule(Regex("(?i)(潘多拉之心|パンドラハーツ|pandora\\s*hearts)"), listOf("潘多拉之心")),
        IpRule(Regex("(?i)(吸血鬼骑士|ヴァンパイア騎士)"), listOf("吸血鬼骑士")),
        IpRule(Regex("(?i)(薄樱鬼|薄桜鬼)"), listOf("薄樱鬼")),
        IpRule(Regex("(?i)(歌剧少女|かげきしょうじょ)"), listOf("歌剧少女!!")),
        IpRule(Regex("(?i)(蓝反射|blue\\s*reflection)"), listOf("BLUE REFLECTION")),
        IpRule(Regex("(?i)(杀戮天使|殺戮の天使|angels\\s*of\\s*death)"), listOf("杀戮天使")),
        IpRule(Regex("(?i)(地狱少女|地獄少女|hell\\s*girl)"), listOf("地狱少女")),
        IpRule(Regex("(?i)(尸鬼|屍鬼|another\\s*动画)"), listOf("悬疑惊悚番")),
        IpRule(Regex("(?i)(只有我不存在的城市|僕だけがいない街|erased)"), listOf("只有我不存在的城市")),
        IpRule(Regex("(?i)(夏日重现|サマータイムレンダ|summertime\\s*render)"), listOf("夏日重现")),
        IpRule(Regex("(?i)(奇巧计程车|オッドタクシー|odd\\s*taxi)"), listOf("奇巧计程车")),
        IpRule(Regex("(?i)(异度侵入|id:?invaded)"), listOf("异度侵入 ID:INVADED")),
        IpRule(Regex("(?i)(大欺诈师|great\\s*pretender)"), listOf("大欺诈师")),
        IpRule(Regex("(?i)(香蕉鱼|banana\\s*fish)"), listOf("BANANA FISH")),
        IpRule(Regex("(?i)(冰海战记|ヴィンランド・サガ|vinland\\s*saga)"), listOf("冰海战记")),
        IpRule(Regex("(?i)(剑风传奇|ベルセルク|berserk)"), listOf("剑风传奇")),
        IpRule(Regex("(?i)(黄金神威|ゴールデンカムイ|golden\\s*kamuy)"), listOf("黄金神威")),
        IpRule(Regex("(?i)(王者天下|キングダム|kingdom\\s*anime)"), listOf("王者天下")),
        IpRule(Regex("(?i)(蓝色时期|ブルーピリオド|blue\\s*period)"), listOf("蓝色时期")),
        IpRule(Regex("(?i)(失忆投捕|忘却バッテリー)"), listOf("失忆投捕")),
        IpRule(Regex("(?i)(天穗之咲稻姬|天穂のサクナヒメ)"), listOf("天穗之咲稻姬")),
        IpRule(Regex("(?i)(工作细胞|はたらく細胞|cells\\s*at\\s*work)"), listOf("工作细胞")),
        IpRule(Regex("(?i)(动物朋友|けものフレンズ|kemono\\s*friends)"), listOf("兽娘动物园")),
        IpRule(Regex("(?i)(pop子和pipi美|ポプテピピック|pop\\s*team\\s*epic)"), listOf("POP子和PIPI美的日常")),
        IpRule(Regex("(?i)(银之匙|銀の匙|silver\\s*spoon)"), listOf("银之匙")),
        IpRule(Regex("(?i)(元气囝仔|ばらかもん|barakamon)"), listOf("元气囝仔")),
        IpRule(Regex("(?i)(白兔糖|うさぎドロップ)"), listOf("白兔糖")),
        IpRule(Regex("(?i)(狼的孩子雨和雪|おおかみこどもの雨と雪)"), listOf("狼的孩子雨和雪")),
        IpRule(Regex("(?i)(红辣椒|パプリカ|paprika|千年女优|蓝色恐惧|未麻的部屋|今敏)"), listOf("今敏作品")),
        IpRule(Regex("(?i)(阿基拉|アキラ|akira\\s*movie)"), listOf("阿基拉")),
        IpRule(Regex("(?i)(机动警察|機動警察パトレイバー|patlabor)"), listOf("机动警察")),
        IpRule(Regex("(?i)(宇宙战舰大和号|宇宙戦艦ヤマト)"), listOf("宇宙战舰大和号")),
        IpRule(Regex("(?i)(银河英雄传说|銀河英雄伝説)"), listOf("银河英雄传说")),
        IpRule(Regex("(?i)(猫眼三姐妹|キャッツ・アイ|cat'?s\\s*eye)"), listOf("猫眼三姐妹")),
        IpRule(Regex("(?i)(乱马1/2|らんま1/2|福星小子|うる星やつら|相聚一刻)"), listOf("高桥留美子作品")),
        IpRule(Regex("(?i)(四叶游戏|棒球英豪|タッチ|touch\\s*安达充)"), listOf("安达充作品")),
        IpRule(Regex("(?i)(秀逗魔导士|スレイヤーズ|slayers)"), listOf("秀逗魔导士")),
        IpRule(Regex("(?i)(通灵王|シャーマンキング|shaman\\s*king)"), listOf("通灵王")),
        IpRule(Regex("(?i)(魔神英雄传|魔神英雄伝ワタル|光能使者|魔动王)"), listOf("魔神英雄传 / 魔动王")),
        IpRule(Regex("(?i)(铁臂阿童木|鉄腕アトム|astro\\s*boy)"), listOf("铁臂阿童木")),
        IpRule(Regex("(?i)(弹珠警察|铁胆火车侠|星际恐龙)"), listOf("经典童年日漫")),

        // ==================== 8. 动画电影（新海诚 / 吉卜力 / 细田守 / 京都等） ====================
        IpRule(Regex("(?i)(你的名字|君の名は|your\\s*name)"), listOf("你的名字。")),
        IpRule(Regex("(?i)(天气之子|天気の子|weathering\\s*with\\s*you)"), listOf("天气之子")),
        IpRule(Regex("(?i)(铃芽之旅|すずめの戸締まり|suzume)"), listOf("铃芽之旅")),
        IpRule(Regex("(?i)(秒速5厘米|秒速5センチメートル)"), listOf("秒速5厘米")),
        IpRule(Regex("(?i)(言叶之庭|言の葉の庭)"), listOf("言叶之庭")),
        IpRule(Regex("(?i)(声之形|聲の形|a\\s*silent\\s*voice)"), listOf("声之形")),
        IpRule(Regex("(?i)(我想吃掉你的胰脏|君の膵臓をたべたい)"), listOf("我想吃掉你的胰脏")),
        IpRule(Regex("(?i)(穿越时空的少女|時をかける少女)"), listOf("穿越时空的少女")),
        IpRule(Regex("(?i)(夏日大作战|サマーウォーズ|summer\\s*wars)"), listOf("夏日大作战")),
        IpRule(Regex("(?i)(烟花电影|打上花火电影|打ち上げ花火、下から見るか)"), listOf("烟花")),
        IpRule(Regex("(?i)(吉卜力|ジブリ|ghibli|宫崎骏|久石让|千与千寻|千と千尋|龙猫|となりのトトロ|天空之城|ラピュタ|哈尔的移动城堡|ハウルの動く城|幽灵公主|もののけ姫|魔女宅急便|崖上的波妞|起风了|風立ちぬ|红猪|风之谷)"), listOf("吉卜力工作室")),

        // ==================== 9. 热门游戏与音游 IP ====================
        IpRule(Regex("(?i)(原神|genshin\\s*impact|げんしん)"), listOf("原神"), isJapanese = false),
        IpRule(Regex("(?i)(崩坏[：:]?星穹铁道|星穹铁道|崩铁|honkai[：:]?\\s*star\\s*rail|スターレイル)"), listOf("崩坏：星穹铁道"), isJapanese = false),
        IpRule(Regex("(?i)(崩坏3|崩坏三|崩坏3rd|honkai\\s*impact\\s*3|崩壊3rd)"), listOf("崩坏3"), isJapanese = false),
        IpRule(Regex("(?i)(崩坏学园|崩壊学園|崩坏2)"), listOf("崩坏学园2"), isJapanese = false),
        IpRule(Regex("(?i)(绝区零|zenless\\s*zone\\s*zero|ゼンレスゾーンゼロ|\\bzzz\\b)"), listOf("绝区零"), isJapanese = false),
        IpRule(Regex("(?i)(明日方舟|アークナイツ|arknights|塞壬唱片|monster\\s*siren)"), listOf("明日方舟"), isJapanese = false),
        IpRule(Regex("(?i)(蔚蓝档案|碧蓝档案|blue\\s*archive|ブルーアーカイブ|ブルアカ)"), listOf("蔚蓝档案")),
        IpRule(Regex("(?i)(碧蓝航线|アズールレーン|azur\\s*lane)"), listOf("碧蓝航线")),
        IpRule(Regex("(?i)(少女前线|ドールズフロントライン|girls'?\\s*frontline|少前)"), listOf("少女前线"), isJapanese = false),
        IpRule(Regex("(?i)(鸣潮|wuthering\\s*waves|鳴潮)"), listOf("鸣潮"), isJapanese = false),
        IpRule(Regex("(?i)(重返未来[：:]?1999|reverse:?\\s*1999)"), listOf("重返未来：1999"), isJapanese = false),
        IpRule(Regex("(?i)(阴阳师|陰陽師|onmyoji)"), listOf("阴阳师"), isJapanese = false),
        IpRule(Regex("(?i)(战双帕弥什|punishing:?\\s*gray\\s*raven|パニグレ)"), listOf("战双帕弥什"), isJapanese = false),
        IpRule(Regex("(?i)(尘白禁区|snowbreak)"), listOf("尘白禁区"), isJapanese = false),
        IpRule(Regex("(?i)(胜利女神[：:]?妮姬|nikke|ニケ)"), listOf("胜利女神：妮姬")),
        IpRule(Regex("(?i)(公主连结|プリンセスコネクト|プリコネ|princess\\s*connect)"), listOf("公主连结Re:Dive")),
        IpRule(Regex("(?i)(碧蓝幻想|グランブルーファンタジー|granblue\\s*fantasy|\\bgbf\\b)"), listOf("碧蓝幻想")),
        IpRule(Regex("(?i)(影之诗|シャドウバース|shadowverse)"), listOf("影之诗")),
        IpRule(Regex("(?i)(火焰纹章|火焰之纹章|ファイアーエムブレム|fire\\s*emblem)"), listOf("火焰纹章")),
        IpRule(Regex("(?i)(异度神剑|异度之刃|ゼノブレイド|xenoblade)"), listOf("异度神剑")),
        IpRule(Regex("(?i)(女神异闻录|ペルソナ|persona\\s*[345]|\\bp5r?\\b|\\bp3r?\\b|\\bp4g?\\b)"), listOf("女神异闻录 Persona")),
        IpRule(Regex("(?i)(尼尔[：:]?机械纪元|尼尔伪装者|ニーア|nier[：:]?\\s*automata|nier\\s*replicant)"), listOf("尼尔 NieR")),
        IpRule(Regex("(?i)(最终幻想|ファイナルファンタジー|final\\s*fantasy|\\bff14\\b|\\bff7\\b|\\bff10\\b|\\bff16\\b)"), listOf("最终幻想")),
        IpRule(Regex("(?i)(王国之心|キングダムハーツ|kingdom\\s*hearts)"), listOf("王国之心")),
        IpRule(Regex("(?i)(鬼泣|devil\\s*may\\s*cry|デビルメイクライ)"), listOf("鬼泣")),
        IpRule(Regex("(?i)(怪物猎人|モンスターハンター|monster\\s*hunter)"), listOf("怪物猎人")),
        IpRule(Regex("(?i)(塞尔达传说|ゼルダの伝説|zelda)"), listOf("塞尔达传说")),
        IpRule(Regex("(?i)(超级马力欧|超级马里奥|マリオ|super\\s*mario)"), listOf("马力欧")),
        IpRule(Regex("(?i)(星之卡比|星のカービィ|kirby)"), listOf("星之卡比")),
        IpRule(Regex("(?i)(斯普拉遁|喷射战士|スプラトゥーン|splatoon)"), listOf("斯普拉遁 Splatoon")),
        IpRule(Regex("(?i)(索尼克|ソニック|sonic\\s*the\\s*hedgehog)"), listOf("索尼克")),
        IpRule(Regex("(?i)(传说系列|テイルズ\\s*オブ|tales\\s*of\\s*)"), listOf("传说系列")),
        IpRule(Regex("(?i)(轨迹系列|空之轨迹|零之轨迹|碧之轨迹|闪之轨迹|黎之轨迹|falcom)"), listOf("英雄传说 轨迹系列")),
        IpRule(Regex("(?i)(伊苏|イース|ys\\s*viii|ys\\s*ix)"), listOf("伊苏")),
        IpRule(Regex("(?i)(炼金工房|アトリエ|atelier\\s*ryza|莱莎的炼金工房)"), listOf("炼金工房系列")),
        IpRule(Regex("(?i)(逆转裁判|逆転裁判|ace\\s*attorney)"), listOf("逆转裁判")),
        IpRule(Regex("(?i)(弹丸论破|ダンガンロンパ|danganronpa)"), listOf("弹丸论破")),
        IpRule(Regex("(?i)(秋之回忆|memories\\s*off)"), listOf("秋之回忆")),
        IpRule(Regex("(?i)(柚子社|yuzusoft|魔女的夜宴|riddle\\s*joker|星光咖啡馆与死神之蝶|天使☆嚣嚣)"), listOf("柚子社")),
        IpRule(Regex("(?i)(千恋万花|千恋\\*万花|千恋＊万花)"), listOf("柚子社", "千恋*万花")),
        IpRule(Regex("(?i)(罪恶装备|guilty\\s*gear|ギルティギア)"), listOf("罪恶装备")),
        IpRule(Regex("(?i)(苍翼默示录|blazblue|ブレイブルー)"), listOf("苍翼默示录")),
        IpRule(Regex("(?i)(如龙|人中之龙|龍が如く|yakuza)"), listOf("如龙")),
        IpRule(Regex("(?i)(合金装备|潜龙谍影|metal\\s*gear)"), listOf("合金装备")),
        IpRule(Regex("(?i)(寂静岭|silent\\s*hill|生化危机|resident\\s*evil)"), listOf("生存恐怖经典")),
        IpRule(Regex("(?i)(传说之下|undertale|deltarune)"), listOf("Undertale / Deltarune"), isJapanese = false),
        IpRule(Regex("(?i)(空洞骑士|hollow\\s*knight)"), listOf("空洞骑士"), isJapanese = false),
        IpRule(Regex("(?i)(艾尔登法环|elden\\s*ring|黑暗之魂|dark\\s*souls|只狼|sekiro|血源诅咒|bloodborne)"), listOf("魂系游戏")),
        IpRule(Regex("(?i)(黑神话[：:]?悟空|black\\s*myth)"), listOf("黑神话：悟空"), isJapanese = false),
        IpRule(Regex("(?i)(英雄联盟|league\\s*of\\s*legends|k/da)"), listOf("英雄联盟"), isJapanese = false),
        IpRule(Regex("(?i)(王者荣耀|honor\\s*of\\s*kings)"), listOf("王者荣耀"), isJapanese = false),
        IpRule(Regex("(?i)(第五人格|identity\\s*v)"), listOf("第五人格"), isJapanese = false),
        IpRule(Regex("(?i)(仙剑奇侠传|古剑奇谭|轩辕剑|剑网3|剑侠情缘)"), listOf("国产仙侠游戏"), isJapanese = false),
        IpRule(Regex("(?i)(恋与制作人|恋与深空|光与夜之恋|未定事件簿|时空中的绘旅人)"), listOf("国乙游戏"), isJapanese = false),
        IpRule(Regex("(?i)(cytus|音乐世界)"), listOf("Cytus")),
        IpRule(Regex("(?i)(deemo|古树旋律)"), listOf("Deemo")),
        IpRule(Regex("(?i)(arcaea|韵律源点)"), listOf("Arcaea")),
        IpRule(Regex("(?i)(phigros|屁股肉)"), listOf("Phigros")),
        IpRule(Regex("(?i)(muse\\s*dash|喵斯快跑)"), listOf("Muse Dash")),
        IpRule(Regex("(?i)(maimai|舞萌|chunithm|中二节奏|ongeki|音击|音撃)"), listOf("SEGA音游")),
        IpRule(Regex("(?i)(太鼓达人|太鼓の達人|taiko\\s*no\\s*tatsujin)"), listOf("太鼓达人")),
        IpRule(Regex("(?i)(bemani|beatmania\\s*iidx|sound\\s*voltex|\\bsdvx\\b|pop'?n\\s*music|jubeat|reflec\\s*beat|ddr\\s*bemani)"), listOf("BEMANI音游")),
        IpRule(Regex("(?i)(rotaeno|lanota|voez|兰空|dynamix|milthm|paradigm:?\\s*reboot|orzmic|rizline)"), listOf("移动端音游")),

        // ==================== 10. 特摄 ====================
        IpRule(Regex("(?i)(假面骑士|仮面ライダー|kamen\\s*rider)"), listOf("假面骑士")),
        IpRule(Regex("(?i)(奥特曼|ウルトラマン|ultraman)"), listOf("奥特曼")),
        IpRule(Regex("(?i)(超级战队|スーパー戦隊|super\\s*sentai)"), listOf("超级战队")),
        IpRule(Regex("(?i)(牙狼|garo\\s*牙狼)"), listOf("牙狼")),

        // ==================== 11. 热门国漫 & 国产影视动画 ====================
        IpRule(Regex("(?i)(狐妖小红娘)"), listOf("狐妖小红娘"), isJapanese = false),
        IpRule(Regex("(?i)(一人之下)"), listOf("一人之下"), isJapanese = false),
        IpRule(Regex("(?i)(罗小黑战记|罗小黑)"), listOf("罗小黑战记"), isJapanese = false),
        IpRule(Regex("(?i)(雾山五行)"), listOf("雾山五行"), isJapanese = false),
        IpRule(Regex("(?i)(时光代理人|link\\s*click)"), listOf("时光代理人"), isJapanese = false),
        IpRule(Regex("(?i)(天官赐福)"), listOf("天官赐福"), isJapanese = false),
        IpRule(Regex("(?i)(魔道祖师|陈情令)"), listOf("魔道祖师"), isJapanese = false),
        IpRule(Regex("(?i)(镇魂街)"), listOf("镇魂街"), isJapanese = false),
        IpRule(Regex("(?i)(刺客伍六七|伍六七)"), listOf("刺客伍六七"), isJapanese = false),
        IpRule(Regex("(?i)(斗罗大陆)"), listOf("斗罗大陆"), isJapanese = false),
        IpRule(Regex("(?i)(斗破苍穹)"), listOf("斗破苍穹"), isJapanese = false),
        IpRule(Regex("(?i)(凡人修仙传)"), listOf("凡人修仙传"), isJapanese = false),
        IpRule(Regex("(?i)(吞噬星空)"), listOf("吞噬星空"), isJapanese = false),
        IpRule(Regex("(?i)(完美世界)"), listOf("完美世界"), isJapanese = false),
        IpRule(Regex("(?i)(秦时明月|天行九歌)"), listOf("秦时明月"), isJapanese = false),
        IpRule(Regex("(?i)(画江湖之不良人|不良人)"), listOf("画江湖之不良人"), isJapanese = false),
        IpRule(Regex("(?i)(哪吒之魔童|哪吒2)"), listOf("哪吒"), isJapanese = false),
        IpRule(Regex("(?i)(白蛇[：:]?缘起|青蛇劫起)"), listOf("白蛇系列"), isJapanese = false),
        IpRule(Regex("(?i)(大鱼海棠)"), listOf("大鱼海棠"), isJapanese = false),
        IpRule(Regex("(?i)(虹猫蓝兔)"), listOf("虹猫蓝兔七侠传"), isJapanese = false),
        IpRule(Regex("(?i)(果宝特攻|超兽武装|洛洛历险记)"), listOf("蓝弧国漫"), isJapanese = false),
        IpRule(Regex("(?i)(喜羊羊与灰太狼|熊出没|猪猪侠|神兵小将|铠甲勇士|巴啦啦小魔仙)"), listOf("国产童年动画"), isJapanese = false)
        )
    }

    // 机动战士高达子条目播出/上映时间顺序表（1979 → 2025），数值越小排在越前面
    private val gundamChronologicalOrder: Map<String, Int> = listOf(
        "机动战士高达 (0079)",
        "机动战士Z高达",
        "机动战士高达ZZ",
        "机动战士高达 逆袭的夏亚",
        "机动战士高达0080 口袋里的战争",
        "机动战士高达F91",
        "机动战士高达0083 星尘的回忆",
        "机动战士V高达",
        "机动武斗传G高达",
        "新机动战记高达W",
        "机动战士高达 第08MS小队",
        "机动新世纪高达X",
        "∀高达",
        "机动战士高达SEED",
        "机动战士高达SEED DESTINY",
        "机动战士高达SEED C.E.73 观星者",
        "机动战士高达00",
        "机动战士高达UC",
        "机动战士高达AGE",
        "高达创战者系列",
        "高达G之复国运动",
        "机动战士高达 THE ORIGIN",
        "机动战士高达 铁血的奥尔芬斯",
        "机动战士高达 雷霆宙域",
        "机动战士高达NT",
        "机动战士高达 闪光的哈萨维",
        "机动战士高达 水星的魔女",
        "机动战士高达SEED FREEDOM",
        "机动战士高达 GQuuuuuuX"
    ).mapIndexed { index, name -> name to (index + 1) }.toMap()

    private val gundamSubRules: List<IpRule> by lazy {
        defaultRules.filter {
            it.categoryPath.size == 2 && it.categoryPath[0] == "机动战士高达"
        }
    }

    /**
     * 获取指定父分类下子条目的固定排序权重（如机动战士高达按播出时间顺序 1..29）。
     * 返回 null 表示该分类不强制按固定顺序，继续沿用曲目数降序 / 名称升序。
     */
    fun getSubCategoryChronologicalOrder(parentName: String, childName: String): Int? {
        if (parentName.trim() != "机动战士高达") return null
        val trimmed = childName.trim()
        gundamChronologicalOrder[trimmed]?.let { return it }
        // 兼容旧命名或别名（如 "机动战士高达W"、"机动战士高达G之复国运动"、"闪光的哈萨维"、"机动战士高达GQuuuuuuX"）
        val matched = gundamSubRules.firstOrNull { it.pattern.containsMatchIn(trimmed) }
        return matched?.categoryPath?.getOrNull(1)?.let { gundamChronologicalOrder[it] }
    }

    /**
     * 若一个独立分类名属于机动战士高达的子系列（如误落到根目录的「机动战士Z高达」「机动战士高达G之复国运动」），
     * 返回其规范子条目名与播出顺序权重；否则返回 null。
     */
    fun resolveGundamSubSeries(categoryName: String): Pair<String, Int>? {
        val trimmed = categoryName.trim()
        if (trimmed.isEmpty() || trimmed == "机动战士高达") return null
        gundamChronologicalOrder[trimmed]?.let { return trimmed to it }
        val matched = gundamSubRules.firstOrNull { it.pattern.containsMatchIn(trimmed) } ?: return null
        val canonical = matched.categoryPath[1]
        val order = gundamChronologicalOrder[canonical] ?: 999
        return canonical to order
    }

    // 供 AI 归一化或父子补全使用：子企划名 -> 完整层级路径
    private val canonicalPathByLeafName: Map<String, List<String>> by lazy {
        buildMap {
            for (rule in defaultRules) {
                val leaf = rule.categoryPath.lastOrNull() ?: continue
                val existing = this[leaf.lowercase()]
                if (existing == null || rule.categoryPath.size > existing.size) {
                    this[leaf.lowercase()] = rule.categoryPath
                }
            }
        }
    }

    private val canonicalPathByCompactLeafName: Map<String, List<String>> by lazy {
        buildMap {
            for ((k, path) in canonicalPathByLeafName) {
                val compact = k.replace(Regex("\\s+"), "")
                val existing = this[compact]
                if (existing == null || path.size > existing.size) {
                    this[compact] = path
                }
            }
        }
    }

    private val multiTierRoots: Set<String> by lazy {
        defaultRules
            .filter { it.categoryPath.size >= 2 }
            .map { it.categoryPath[0] }
            .toSet()
    }

    private val outerIpBracketRegex = Regex("^[《「『【\\[]\\s*(.+?)\\s*[》」』】\\]]$")
    private val ipWhitespaceRegex = Regex("\\s+")

    private val japaneseIpRoots: Set<String> by lazy {
        defaultRules
            .filter { it.isJapanese }
            .mapNotNull { it.categoryPath.firstOrNull() }
            .toSet()
    }

    private val nonJapaneseIpRoots: Set<String> by lazy {
        defaultRules
            .filter { !it.isJapanese }
            .mapNotNull { it.categoryPath.firstOrNull() }
            .toSet()
    }

    // 未命中内置词典时的冷门番剧兜底提取正则：【作品名 OP/ED/插曲...】 / 《作品名》OP/ED
    private val bracketAnimeFallbackRegex = Regex(
        "[【\\[]\\s*([^】\\]]{2,28}?)\\s*(?:(?:第[一二三四五六七八九十\\d]+[季期部]|S\\d+)\\s*)?(?:OP\\d*|ED\\d*|IN|OST|插曲|片头曲|片尾曲|主题曲|角色歌|印象曲|剧场版主题曲|剧场版OP|剧场版ED)(?:[^】\\]]*)[】\\]]",
        RegexOption.IGNORE_CASE
    )

    private val quoteAnimeFallbackRegex = Regex(
        "《([^》]{2,24}?)》\\s*(?:(?:第[一二三四五六七八九十\\d]+[季期部]|S\\d+)\\s*)?(?:OP\\d*|ED\\d*|IN|OST|插曲|片头曲|片尾曲|主题曲|角色歌|印象曲)",
        RegexOption.IGNORE_CASE
    )

    private val fallbackNoiseWords = setOf(
        "完整版", "高音质", "高清", "超清", "无损", "纯享", "纯享版", "伴奏", "原唱", "卡拉ok", "ktv",
        "字幕", "日罗", "日罗中", "日罗中字幕", "中日双语", "中日字幕", "中文字幕", "罗马音", "双语字幕",
        "tv", "tv size", "full", "full ver", "full size", "动画", "番剧", "新番", "老番", "日漫", "国漫",
        "动漫", "电影", "剧场版", "游戏", "官方", "自用", "自制", "搬运", "翻唱", "cover", "live",
        "4k", "1080p", "60fps", "60帧", "hi-res", "flac", "ニコカラ", "ビリカラ", "カラオケ", "音乐"
    )

    private val fallbackStripPrefixRegex = Regex(
        "^(?:动画|番剧|新番|日漫|国漫|动漫|游戏|剧场版|TV动画|电视动画|OVA|OAD)[\\s:：·•/／-]+",
        RegexOption.IGNORE_CASE
    )

    private val fallbackTrimTailRegex = Regex(
        "[\\s/／·•|:：\\-]+(?:卡拉OK|KTV|字幕|日罗中|中日双语|高音质|无损|伴奏|完整版|TV\\s*Size|4K|60fps|第[一二三四五六七八九十\\d]+[季期部])$",
        RegexOption.IGNORE_CASE
    )

    private val fallbackNoiseRegex = Regex(
        "(?i)^(ktv|卡拉ok|伴奏|原唱|字幕|日罗|中日|双语|高音质|高清|无损|4k|1080p|60fps|60帧|完整版|tv\\s*size|full|op\\d*|ed\\d*|in|ost|live|mv|pv|cover|翻唱|自用|自制|搬运|纯享)$"
    )

    private val coverMarkerRegex = Regex("(?i)(翻唱|\\bcover\\b|歌ってみた|唱见|人力vocaloid|人力ボカロ|调教|调音|ai翻唱|ghost\\s*cover)")
    private val performerPlatformIpRoots = setOf(
        "VOCALOID/初音未来",
        "中文VOCALOID/Vsinger",
        "Hololive",
        "彩虹社 Nijisanji",
        "神椿工作室"
    )

    private val ruleIndex: IpRuleIndex by lazy {
        IpRuleIndex.build(defaultRules)
    }

    /**
     * 匹配曲目所属 IP 路径列表。
     * 规则：
     * 1. 优先命中约 300 个内置主流 IP 规则；
     * 2. 命中子企划时，必定自动附上对应的父级 IP 路径（父子标签同时存在）；
     * 3. 翻唱曲若已命中具体原作 IP，不再把翻唱歌手的平台（如 VOCALOID / VTuber）混入原作 IP；
     * 4. 若内置规则均未命中，对含「【作品名 OP/ED/插曲】」或「《作品名》OP/ED」的标题做冷门番兜底提取。
     */
    fun matchIpPaths(
        partTitle: String,
        videoTitle: String,
        tags: List<String>,
        description: String = ""
    ): List<List<String>> {
        val titleAndTags = if (tags.isEmpty()) "$partTitle $videoTitle" else "$partTitle $videoTitle ${tags.joinToString(" ")}"
        val fullContent = if (description.isBlank()) titleAndTags else "$titleAndTags $description"
        val matchedPaths = linkedSetOf<List<String>>()

        ruleIndex.forEachMatchedRule(fullContent) { rule ->
            // 带子标签的条目必定同时附上父标签
            matchedPaths.addAll(rule.ancestorPaths)
        }

        val isCover = coverMarkerRegex.containsMatchIn(titleAndTags)
        if (isCover && matchedPaths.isNotEmpty()) {
            val nonPlatformPaths = matchedPaths.filter { it.firstOrNull() !in performerPlatformIpRoots }
            if (nonPlatformPaths.isNotEmpty()) {
                matchedPaths.clear()
                matchedPaths.addAll(nonPlatformPaths)
            }
        }

        if (matchedPaths.isEmpty()) {
            extractFallbackAnimeIp(partTitle, videoTitle)?.let { workName ->
                matchedPaths.add(listOf(workName))
            }
        }

        return matchedPaths.toList()
    }

    /**
     * 判断某段独立文本是否命中了内置 IP 词典（用于多段标题里剥离纯作品名前缀，如「孤独摇滚 - 星座になれたら - 结束乐队」）
     */
    fun matchesKnownIpSegment(segment: String): Boolean {
        val trimmed = segment.trim()
        if (trimmed.length < 2) return false
        return ruleIndex.matchesAny(trimmed)
    }

    /**
     * 将 AI 返回或单个子企划名规范为完整层级路径：
     * - 剥离 AI 偶尔附带的外层书名号/方括号并折叠空白；
     * - 精确命中或去空白命中内置规范叶节点名时，直接返回完整层级路径；
     * - 命中内置规则（含单层别名如 "BEMANI" -> ["BEMANI音游"]、"世界计划 彩色舞台" -> ["世界计划 多彩舞台"]、
     *   "新世纪福音战士" -> ["新世纪福音战士 EVA"]、"SSSS.GRIDMAN" -> ["SSSS.古立特宇宙"]）时统一归一到规范名，
     *   彻底避免 AI 与本地规则产生同名/别名两项分类；
     * - 若仅命中多层级母企划（如 "偶像大师 Pop Links"）且字符串更具体，则挂到母企划下作为子分类。
     */
    fun resolveCanonicalPath(rawIp: String): List<String> {
        val cleaned = sanitizeIpName(rawIp)
        if (cleaned.isEmpty()) return emptyList()
        if (cleaned.contains(" > ")) {
            val parts = cleaned.split(" > ").map { sanitizeIpName(it) }.filter { it.isNotEmpty() }
            if (parts.isEmpty()) return emptyList()
            if (parts.size == 1) {
                return resolveCanonicalPath(parts.first())
            }
            val canonicalLeaf = resolveCanonicalPath(parts.last())
            if (canonicalLeaf.size >= 2 && canonicalLeaf.first().equals(parts.first(), ignoreCase = true)) {
                return canonicalLeaf
            }
            return parts.distinctBy { it.lowercase() }
        }

        val lower = cleaned.lowercase()
        canonicalPathByLeafName[lower]?.let { return it }
        canonicalPathByCompactLeafName[lower.replace(" ", "")]?.let { return it }

        // 尝试用内置规则识别已知单层别名或子企划
        var deepest: IpRule? = null
        ruleIndex.forEachMatchedRule(cleaned) { rule ->
            val current = deepest
            if (current == null || rule.categoryPath.size > current.categoryPath.size) {
                deepest = rule
            }
        }
        val best = deepest
        if (best != null) {
            if (best.categoryPath.size >= 2) {
                return best.categoryPath
            }
            val rootName = best.categoryPath[0]
            if (rootName in multiTierRoots &&
                !cleaned.equals(rootName, ignoreCase = true) &&
                cleaned.length > rootName.length
            ) {
                return listOf(rootName, cleaned)
            }
            return best.categoryPath
        }
        return listOf(cleaned)
    }

    private fun sanitizeIpName(raw: String): String {
        var s = raw.trim().replace('\u3000', ' ').replace(ipWhitespaceRegex, " ")
        repeat(2) {
            val m = outerIpBracketRegex.matchEntire(s)
            if (m != null) {
                s = m.groupValues[1].trim()
            }
        }
        return s
    }

    fun isJapaneseIpPaths(ipPaths: List<List<String>>): Boolean {
        if (ipPaths.isEmpty()) return false
        val roots = ipPaths.mapNotNull { it.firstOrNull() }
        if (roots.any { it in nonJapaneseIpRoots } && roots.none { it in japaneseIpRoots }) {
            return false
        }
        return roots.any { it in japaneseIpRoots }
    }

    fun isNonJapaneseIpPaths(ipPaths: List<List<String>>): Boolean {
        if (ipPaths.isEmpty()) return false
        val roots = ipPaths.mapNotNull { it.firstOrNull() }
        return roots.any { it in nonJapaneseIpRoots } && roots.none { it in japaneseIpRoots }
    }

    fun ruleCount(): Int = defaultRules.size

    private fun extractFallbackAnimeIp(partTitle: String, videoTitle: String): String? {
        val candidates = listOf(partTitle, videoTitle).filter { it.isNotBlank() }.distinct()
        for (source in candidates) {
            val m1 = bracketAnimeFallbackRegex.find(source)
            if (m1 != null) {
                sanitizeFallbackWorkName(m1.groupValues[1])?.let { return it }
            }
            val m2 = quoteAnimeFallbackRegex.find(source)
            if (m2 != null) {
                sanitizeFallbackWorkName(m2.groupValues[1])?.let { return it }
            }
        }
        return null
    }

    private fun sanitizeFallbackWorkName(raw: String): String? {
        var name = raw.trim()
            .replace(fallbackStripPrefixRegex, "")
            .trim(' ', '-', '–', '—', '/', '／', '|', '｜', ':', '：', '·', '•', '《', '》', '「', '」', '『', '』')
        repeat(2) {
            name = name.replace(fallbackTrimTailRegex, "").trim()
        }
        // 如果括号里用斜杠拼了噪声（例如 "KTV/某冷门番"），取非噪声的最后一段
        if (name.contains('/') || name.contains('／') || name.contains('|') || name.contains('｜')) {
            val parts = name.split('/', '／', '|', '｜')
                .map { it.trim() }
                .filter { it.isNotEmpty() && !isFallbackNoise(it) }
            name = parts.lastOrNull().orEmpty()
        }
        if (name.length !in 2..24) return null
        if (name.all { it.isDigit() || !it.isLetterOrDigit() }) return null
        if (isFallbackNoise(name)) return null
        return name
    }

    private fun isFallbackNoise(text: String): Boolean {
        val lower = text.trim().lowercase()
        if (lower in fallbackNoiseWords) return true
        return fallbackNoiseRegex.matches(lower)
    }

    /**
     * 将 defaultRules 索引为单遍 Aho-Corasick 自动机 + 少量候选/无锚点正则校验：
     * - 纯字面量分支（直接命中 >= 0）：O(L) 扫描即确认命中，零正则开销；
     * - 含 \s* / \b / (?!...) 等正则分支若能提取必现字面量锚点（编码为 -(ruleIdx + 1)）：仅在锚点出现时才对该规则执行正则校验；
     * - 极少数无法提取安全锚点的规则放入 unanchoredRuleIndices 保底校验，与全量顺序匹配 100% 等价。
     */
    private class IpRuleIndex(
        private val rules: List<IpRule>,
        private val matcher: MultiAhoCorasickMatcher,
        private val unanchoredRuleIndices: IntArray
    ) {
        inline fun forEachMatchedRule(text: String, onRule: (IpRule) -> Unit) {
            if (text.isEmpty()) return
            val ruleCount = rules.size
            val matched = BooleanArray(ruleCount)
            val seenCandidate = BooleanArray(ruleCount)
            var candidateCount = 0
            var candidates = IntArray(16)

            matcher.forEachMatch(text, foldAsciiLower = true) { encoded ->
                if (encoded >= 0) {
                    matched[encoded] = true
                } else {
                    val rIdx = -encoded - 1
                    if (!matched[rIdx] && !seenCandidate[rIdx]) {
                        seenCandidate[rIdx] = true
                        if (candidateCount == candidates.size) {
                            candidates = candidates.copyOf(candidateCount * 2)
                        }
                        candidates[candidateCount++] = rIdx
                    }
                }
            }

            for (i in 0 until candidateCount) {
                val rIdx = candidates[i]
                if (!matched[rIdx] && rules[rIdx].pattern.containsMatchIn(text)) {
                    matched[rIdx] = true
                }
            }

            for (rIdx in unanchoredRuleIndices) {
                if (!matched[rIdx] && rules[rIdx].pattern.containsMatchIn(text)) {
                    matched[rIdx] = true
                }
            }

            for (i in 0 until ruleCount) {
                if (matched[i]) {
                    onRule(rules[i])
                }
            }
        }

        fun matchesAny(text: String): Boolean {
            if (text.isEmpty()) return false
            val seenCandidate = BooleanArray(rules.size)
            var candidateCount = 0
            var candidates = IntArray(16)
            var directHit = false

            matcher.forEachMatch(text, foldAsciiLower = true) { encoded ->
                if (directHit) return@forEachMatch
                if (encoded >= 0) {
                    directHit = true
                } else {
                    val rIdx = -encoded - 1
                    if (!seenCandidate[rIdx]) {
                        seenCandidate[rIdx] = true
                        if (candidateCount == candidates.size) {
                            candidates = candidates.copyOf(candidateCount * 2)
                        }
                        candidates[candidateCount++] = rIdx
                    }
                }
            }
            if (directHit) return true

            for (i in 0 until candidateCount) {
                if (rules[candidates[i]].pattern.containsMatchIn(text)) return true
            }
            for (rIdx in unanchoredRuleIndices) {
                if (rules[rIdx].pattern.containsMatchIn(text)) return true
            }
            return false
        }

        companion object {
            fun build(rules: List<IpRule>): IpRuleIndex {
                val entries = ArrayList<Pair<String, Int>>(rules.size * 5)
                val unanchored = ArrayList<Int>(16)

                for (ruleIdx in rules.indices) {
                    val raw = rules[ruleIdx].pattern.pattern
                    val alts = splitCaseInsensitiveTopAlternations(raw)
                    if (alts == null) {
                        unanchored.add(ruleIdx)
                        continue
                    }

                    var hasUnanchoredAlt = false
                    for (alt in alts) {
                        val pureLiteral = extractPureLiteral(alt)
                        if (pureLiteral != null && pureLiteral.isNotEmpty()) {
                            entries.add(foldAsciiLower(pureLiteral) to ruleIdx)
                        } else {
                            val anchor = extractMandatoryLiteralAnchor(alt)
                            if (anchor != null && anchor.length >= 2) {
                                entries.add(foldAsciiLower(anchor) to -(ruleIdx + 1))
                            } else {
                                hasUnanchoredAlt = true
                            }
                        }
                    }
                    if (hasUnanchoredAlt) {
                        unanchored.add(ruleIdx)
                    }
                }

                return IpRuleIndex(
                    rules = rules,
                    matcher = MultiAhoCorasickMatcher.build(entries),
                    unanchoredRuleIndices = unanchored.toIntArray()
                )
            }

            private fun foldAsciiLower(s: String): String {
                var needsFold = false
                for (i in 0 until s.length) {
                    if (s[i] in 'A'..'Z') {
                        needsFold = true
                        break
                    }
                }
                if (!needsFold) return s
                val chars = CharArray(s.length) { idx ->
                    val ch = s[idx]
                    if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch
                }
                return String(chars)
            }

            private fun splitCaseInsensitiveTopAlternations(raw: String): List<String>? {
                if (!raw.startsWith("(?i)(") || !raw.endsWith(")")) return null
                val innerStart = 5
                val innerEnd = raw.length - 1
                var parenDepth = 0
                var inCharClass = false
                val alts = ArrayList<String>(8)
                var partStart = innerStart
                var i = innerStart

                while (i < innerEnd) {
                    val ch = raw[i]
                    if (ch == '\\') {
                        if (i + 1 >= innerEnd) return null
                        i += 2
                        continue
                    }
                    if (inCharClass) {
                        if (ch == ']') inCharClass = false
                        i++
                        continue
                    }
                    when (ch) {
                        '[' -> inCharClass = true
                        '(' -> parenDepth++
                        ')' -> {
                            parenDepth--
                            if (parenDepth < 0) return null
                        }
                        '|' -> {
                            if (parenDepth == 0) {
                                alts.add(raw.substring(partStart, i))
                                partStart = i + 1
                            }
                        }
                    }
                    i++
                }
                if (parenDepth != 0 || inCharClass) return null
                alts.add(raw.substring(partStart, innerEnd))
                return alts
            }

            private fun isAsciiAlphaNum(ch: Char): Boolean =
                ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9'

            private fun extractPureLiteral(alt: String): String? {
                val sb = StringBuilder(alt.length)
                var i = 0
                while (i < alt.length) {
                    val ch = alt[i]
                    when (ch) {
                        '\\' -> {
                            if (i + 1 >= alt.length) return null
                            val next = alt[i + 1]
                            if (isAsciiAlphaNum(next)) return null
                            sb.append(next)
                            i += 2
                        }
                        '.', '*', '+', '?', '(', ')', '[', ']', '{', '}', '^', '$', '|' -> return null
                        else -> {
                            sb.append(ch)
                            i++
                        }
                    }
                }
                return sb.toString()
            }

            /**
             * 从单条不含顶层 `|` 的正则分支中提取必现的最长字面量锚点（零漏报）。
             */
            private fun extractMandatoryLiteralAnchor(alt: String): String? {
                var best = ""
                val current = StringBuilder()

                fun flushRun() {
                    if (current.length > best.length) {
                        best = current.toString()
                    }
                    current.setLength(0)
                }

                var i = 0
                val n = alt.length
                while (i < n) {
                    val ch = alt[i]
                    when (ch) {
                        '(' -> {
                            flushRun()
                            val end = skipBalancedGroup(alt, i)
                            if (end < 0) return null
                            i = skipQuantifier(alt, end)
                        }
                        '[' -> {
                            flushRun()
                            val end = skipCharClass(alt, i)
                            if (end < 0) return null
                            i = skipQuantifier(alt, end)
                        }
                        '\\' -> {
                            if (i + 1 >= n) return null
                            val next = alt[i + 1]
                            if (isAsciiAlphaNum(next)) {
                                flushRun()
                                i = skipQuantifier(alt, i + 2)
                            } else {
                                val afterAtom = i + 2
                                if (isOptionalQuantifierAt(alt, afterAtom)) {
                                    flushRun()
                                    i = skipQuantifier(alt, afterAtom)
                                } else if (hasQuantifierAt(alt, afterAtom)) {
                                    current.append(next)
                                    flushRun()
                                    i = skipQuantifier(alt, afterAtom)
                                } else {
                                    current.append(next)
                                    i = afterAtom
                                }
                            }
                        }
                        '.', '^', '$' -> {
                            flushRun()
                            i = skipQuantifier(alt, i + 1)
                        }
                        '*', '+', '?', '{', ')', ']', '|' -> {
                            flushRun()
                            i++
                        }
                        else -> {
                            val afterAtom = i + 1
                            if (isOptionalQuantifierAt(alt, afterAtom)) {
                                flushRun()
                                i = skipQuantifier(alt, afterAtom)
                            } else if (hasQuantifierAt(alt, afterAtom)) {
                                current.append(ch)
                                flushRun()
                                i = skipQuantifier(alt, afterAtom)
                            } else {
                                current.append(ch)
                                i = afterAtom
                            }
                        }
                    }
                }
                flushRun()
                return best.ifEmpty { null }
            }

            private fun skipBalancedGroup(s: String, start: Int): Int {
                var depth = 0
                var inCharClass = false
                var i = start
                while (i < s.length) {
                    val ch = s[i]
                    if (ch == '\\') {
                        i += 2
                        continue
                    }
                    if (inCharClass) {
                        if (ch == ']') inCharClass = false
                        i++
                        continue
                    }
                    when (ch) {
                        '[' -> inCharClass = true
                        '(' -> depth++
                        ')' -> {
                            depth--
                            if (depth == 0) return i + 1
                        }
                    }
                    i++
                }
                return -1
            }

            private fun skipCharClass(s: String, start: Int): Int {
                var i = start + 1
                if (i < s.length && s[i] == '^') i++
                if (i < s.length && s[i] == ']') i++
                while (i < s.length) {
                    val ch = s[i]
                    if (ch == '\\') {
                        i += 2
                        continue
                    }
                    if (ch == ']') return i + 1
                    i++
                }
                return -1
            }

            private fun hasQuantifierAt(s: String, pos: Int): Boolean {
                if (pos >= s.length) return false
                val ch = s[pos]
                return ch == '?' || ch == '*' || ch == '+' || ch == '{'
            }

            private fun isOptionalQuantifierAt(s: String, pos: Int): Boolean {
                if (pos >= s.length) return false
                val ch = s[pos]
                if (ch == '?' || ch == '*') return true
                if (ch == '{') {
                    return pos + 1 < s.length && s[pos + 1] == '0'
                }
                return false
            }

            private fun skipQuantifier(s: String, pos: Int): Int {
                if (pos >= s.length) return pos
                val ch = s[pos]
                var next = when (ch) {
                    '?', '*', '+' -> pos + 1
                    '{' -> {
                        val close = s.indexOf('}', pos + 1)
                        if (close >= 0) close + 1 else pos + 1
                    }
                    else -> return pos
                }
                if (next < s.length && (s[next] == '?' || s[next] == '+')) {
                    next++
                }
                return next
            }
        }
    }
}
