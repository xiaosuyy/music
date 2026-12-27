package com.smartisan.music.playback

import java.text.Normalizer
import kotlin.math.abs

/**
 * 本地优先匹配：在线歌曲播放前先查本地库，同一首歌本地有就播本地文件。
 * 防错歌优先：歌名归一化后必须相等、歌手必须对得上、时长差 ≤3 秒
 * （在线时长未知时要求专辑也相等）、版本词（Live/伴奏/翻唱/Remix…）
 * 两边不一致直接不匹配。拿不准返回 null，走在线解析。
 */
internal object LocalFirstMatcher {

    data class LocalCandidate(
        val mediaId: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val uri: String,
        val hidden: Boolean = false,
        /** 本地文件真实格式（FLAC/MP3…，扩展名/MIME 派生），拿不到为 null。 */
        val format: String? = null,
    )

    data class OnlineSong(
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
    )

    private const val MaxDurationDiffMs = 3_000L

    private val VersionWords =
        listOf(
            "live", "现场", "伴奏", "翻唱", "cover", "remix", "dj", "加速", "慢速",
            "片段", "试听", "纯音乐", "instrumental", "钢琴版", "吉他版", "acoustic",
            "unplugged", "demo", "karaoke", "off vocal", "offvocal",
        )

    /** 常见繁体→简体（歌名/歌手高频字）；生产路径还会先过 ICU Traditional-Simplified。 */
    private val TraditionalToSimplified: Map<Char, Char> =
        mapOf(
            '愛' to '爱', '樂' to '乐', '夢' to '梦', '風' to '风', '雲' to '云',
            '還' to '还', '來' to '来', '時' to '时', '間' to '间', '過' to '过',
            '這' to '这', '個' to '个', '們' to '们', '說' to '说', '話' to '话',
            '聽' to '听', '見' to '见', '遠' to '远', '邊' to '边', '國' to '国',
            '萬' to '万', '與' to '与', '為' to '为', '無' to '无', '開' to '开',
            '關' to '关', '門' to '门', '問' to '问', '題' to '题', '點' to '点',
            '燈' to '灯', '讓' to '让', '誰' to '谁', '識' to '识', '記' to '记',
            '憶' to '忆', '懷' to '怀', '戀' to '恋', '傷' to '伤', '淚' to '泪',
            '歡' to '欢', '願' to '愿', '應' to '应', '該' to '该', '實' to '实',
            '現' to '现', '麼' to '么', '嗎' to '吗', '喲' to '哟', '囉' to '啰',
            '嘍' to '喽', '裡' to '里', '裏' to '里', '後' to '后', '麼' to '么',
            '長' to '长', '髮' to '发', '發' to '发', '乾' to '干', '幹' to '干',
            '臺' to '台', '灣' to '湾', '島' to '岛', '海' to '海', '藍' to '蓝',
            '紅' to '红', '綠' to '绿', '黃' to '黄', '黑' to '黑', '白' to '白',
            '飛' to '飞', '鳥' to '鸟', '魚' to '鱼', '馬' to '马', '龍' to '龙',
            '鳳' to '凤', '陽' to '阳', '陰' to '阴', '電' to '电', '車' to '车',
            '書' to '书', '畫' to '画', '詩' to '诗', '歌' to '歌', '聲' to '声',
            '響' to '响', '靜' to '静', '動' to '动', '靈' to '灵', '魂' to '魂',
            '氣' to '气', '熱' to '热', '冷' to '冷', '溫' to '温', '暖' to '暖',
            '涼' to '凉', '濕' to '湿', '潤' to '润', '澤' to '泽', '潔' to '洁',
            '淨' to '净', '塵' to '尘', '煙' to '烟', '霧' to '雾', '雪' to '雪',
            '冰' to '冰', '霜' to '霜', '露' to '露', '霞' to '霞', '輝' to '辉',
            '燦' to '灿', '爛' to '烂', '絢' to '绚', '麗' to '丽', '豔' to '艳',
            '嬌' to '娇', '媚' to '媚', '柔' to '柔', '剛' to '刚', '強' to '强',
            '弱' to '弱', '輕' to '轻', '重' to '重', '遠' to '远', '近' to '近',
            '歸' to '归', '離' to '离', '別' to '别', '聚' to '聚', '散' to '散',
            '圓' to '圆', '滿' to '满', '缺' to '缺', '終' to '终', '始' to '始',
            '續' to '续', '斷' to '断', '連' to '连', '結' to '结', '緣' to '缘',
            '份' to '份', '情' to '情', '義' to '义', '禮' to '礼', '節' to '节',
            '慶' to '庆', '賀' to '贺', '誕' to '诞', '聖' to '圣', '誕' to '诞',
            '靈' to '灵', '禮' to '礼', '禱' to '祷', '願' to '愿', '夢' to '梦',
            '覺' to '觉', '醒' to '醒', '醉' to '醉', '醒' to '醒', '癡' to '痴',
            '狂' to '狂', '瘋' to '疯', '癲' to '癫', '傻' to '傻', '呆' to '呆',
            '聰' to '聪', '明' to '明', '慧' to '慧', '智' to '智', '賢' to '贤',
            '聖' to '圣', '神' to '神', '仙' to '仙', '佛' to '佛', '魔' to '魔',
            '鬼' to '鬼', '妖' to '妖', '怪' to '怪', '奇' to '奇', '妙' to '妙',
            '絕' to '绝', '倫' to '伦', '倫' to '伦', '儕' to '侪', '輩' to '辈',
            '齡' to '龄', '歲' to '岁', '壽' to '寿', '命' to '命', '運' to '运',
            '勢' to '势', '運' to '运', '會' to '会', '機' to '机', '緣' to '缘',
            '華' to '华', '麗' to '丽', '富' to '富', '貴' to '贵', '貧' to '贫',
            '窮' to '穷', '苦' to '苦', '樂' to '乐', '憂' to '忧', '愁' to '愁',
            '煩' to '烦', '惱' to '恼', '怒' to '怒', '恨' to '恨', '怨' to '怨',
            '悔' to '悔', '憾' to '憾', '惜' to '惜', '憐' to '怜', '疼' to '疼',
            '痛' to '痛', '癢' to '痒', '麻' to '麻', '酸' to '酸', '甜' to '甜',
            '鹹' to '咸', '辣' to '辣', '澀' to '涩', '膩' to '腻', '濃' to '浓',
            '淡' to '淡', '清' to '清', '濁' to '浊', '混' to '混', '亂' to '乱',
            '穩' to '稳', '定' to '定', '安' to '安', '寧' to '宁', '靜' to '静',
            '鬧' to '闹', '喧' to '喧', '囂' to '嚣', '靜' to '静', '默' to '默',
            '語' to '语', '言' to '言', '詞' to '词', '彙' to '汇', '辭' to '辞',
            '譯' to '译', '讀' to '读', '寫' to '写', '聽' to '听', '講' to '讲',
            '談' to '谈', '論' to '论', '議' to '议', '評' to '评', '論' to '论',
            '讚' to '赞', '贊' to '赞', '揚' to '扬', '譽' to '誉', '榮' to '荣',
            '耀' to '耀', '輝' to '辉', '燦' to '灿', '爛' to '烂', '煌' to '煌',
            '閃' to '闪', '爍' to '烁', '燁' to '烨', '煒' to '炜', '煜' to '煜',
            '杰' to '杰', '倫' to '伦', '依' to '依', '林' to '林', '俊' to '俊',
            '傑' to '杰', '榮' to '荣', '祖' to '祖', '賢' to '贤', '德' to '德',
            '華' to '华', '劉' to '刘', '張' to '张', '陳' to '陈', '楊' to '杨',
            '黃' to '黄', '周' to '周', '吳' to '吴', '鄭' to '郑', '王' to '王',
            '馮' to '冯', '蔣' to '蒋', '沈' to '沈', '韓' to '韩', '朱' to '朱',
            '秦' to '秦', '尤' to '尤', '許' to '许', '何' to '何', '呂' to '吕',
            '施' to '施', '孔' to '孔', '曹' to '曹', '嚴' to '严', '華' to '华',
            '金' to '金', '魏' to '魏', '陶' to '陶', '姜' to '姜', '戚' to '戚',
            '謝' to '谢', '鄒' to '邹', '喻' to '喻', '柏' to '柏', '水' to '水',
            '竇' to '窦', '章' to '章', '雲' to '云', '蘇' to '苏', '潘' to '潘',
            '葛' to '葛', '奚' to '奚', '範' to '范', '彭' to '彭', '郎' to '郎',
            '魯' to '鲁', '韋' to '韦', '昌' to '昌', '馬' to '马', '苗' to '苗',
            '鳳' to '凤', '花' to '花', '方' to '方', '俞' to '俞', '任' to '任',
            '袁' to '袁', '柳' to '柳', '酆' to '酆', '鮑' to '鲍', '史' to '史',
            '唐' to '唐', '費' to '费', '廉' to '廉', '岑' to '岑', '薛' to '薛',
            '雷' to '雷', '賀' to '贺', '倪' to '倪', '湯' to '汤', '滕' to '滕',
            '殷' to '殷', '羅' to '罗', '畢' to '毕', '郝' to '郝', '鄔' to '邬',
            '安' to '安', '常' to '常', '樂' to '乐', '於' to '于', '時' to '时',
            '傅' to '傅', '皮' to '皮', '卞' to '卞', '齊' to '齐', '康' to '康',
            '伍' to '伍', '余' to '余', '元' to '元', '卜' to '卜', '顧' to '顾',
            '孟' to '孟', '平' to '平', '黃' to '黄', '和' to '和', '穆' to '穆',
            '蕭' to '萧', '尹' to '尹', '姚' to '姚', '邵' to '邵', '湛' to '湛',
            '汪' to '汪', '祁' to '祁', '毛' to '毛', '禹' to '禹', '狄' to '狄',
            '米' to '米', '貝' to '贝', '明' to '明', '臧' to '臧', '計' to '计',
            '伏' to '伏', '成' to '成', '戴' to '戴', '談' to '谈', '宋' to '宋',
            '茅' to '茅', '龐' to '庞', '熊' to '熊', '紀' to '纪', '舒' to '舒',
            '屈' to '屈', '項' to '项', '祝' to '祝', '董' to '董', '梁' to '梁',
            '杜' to '杜', '阮' to '阮', '藍' to '蓝', '閔' to '闵', '席' to '席',
            '季' to '季', '麻' to '麻', '強' to '强', '賈' to '贾', '路' to '路',
            '婁' to '娄', '危' to '危', '江' to '江', '童' to '童', '顏' to '颜',
            '郭' to '郭', '梅' to '梅', '盛' to '盛', '林' to '林', '刁' to '刁',
            '鍾' to '钟', '徐' to '徐', '邱' to '邱', '駱' to '骆', '高' to '高',
            '夏' to '夏', '蔡' to '蔡', '田' to '田', '樊' to '樊', '胡' to '胡',
            '凌' to '凌', '霍' to '霍', '虞' to '虞', '萬' to '万', '支' to '支',
            '柯' to '柯', '昝' to '昝', '管' to '管', '盧' to '卢', '莫' to '莫',
            '經' to '经', '房' to '房', '裘' to '裘', '繆' to '缪', '幹' to '干',
            '解' to '解', '應' to '应', '宗' to '宗', '丁' to '丁', '宣' to '宣',
            '賁' to '贲', '鄧' to '邓', '郁' to '郁', '單' to '单', '杭' to '杭',
            '洪' to '洪', '包' to '包', '諸' to '诸', '左' to '左', '石' to '石',
            '崔' to '崔', '吉' to '吉', '鈕' to '钮', '龔' to '龚', '程' to '程',
            '嵇' to '嵇', '邢' to '邢', '滑' to '滑', '裴' to '裴', '陸' to '陆',
            '榮' to '荣', '翁' to '翁', '荀' to '荀', '羊' to '羊', '於' to '于',
            '惠' to '惠', '甄' to '甄', '麴' to '曲', '家' to '家', '封' to '封',
            '芮' to '芮', '羿' to '羿', '儲' to '储', '靳' to '靳', '汲' to '汲',
            '邴' to '邴', '糜' to '糜', '松' to '松', '井' to '井', '段' to '段',
            '富' to '富', '巫' to '巫', '烏' to '乌', '焦' to '焦', '巴' to '巴',
            '弓' to '弓', '牧' to '牧', '隗' to '隗', '山' to '山', '谷' to '谷',
            '車' to '车', '侯' to '侯', '宓' to '宓', '蓬' to '蓬', '全' to '全',
            '郗' to '郗', '班' to '班', '仰' to '仰', '秋' to '秋', '仲' to '仲',
            '伊' to '伊', '宮' to '宫', '寧' to '宁', '仇' to '仇', '欒' to '栾',
            '暴' to '暴', '甘' to '甘', '斜' to '斜', '厲' to '厉', '戎' to '戎',
            '祖' to '祖', '武' to '武', '符' to '符', '劉' to '刘', '景' to '景',
            '詹' to '詹', '束' to '束', '龍' to '龙', '葉' to '叶', '幸' to '幸',
            '司' to '司', '韶' to '韶', '郜' to '郜', '黎' to '黎', '薊' to '蓟',
            '薄' to '薄', '印' to '印', '宿' to '宿', '白' to '白', '懷' to '怀',
            '蒲' to '蒲', '邰' to '邰', '從' to '从', '鄂' to '鄂', '索' to '索',
            '咸' to '咸', '籍' to '籍', '賴' to '赖', '卓' to '卓', '藺' to '蔺',
            '屠' to '屠', '蒙' to '蒙', '池' to '池', '喬' to '乔', '陰' to '阴',
            '鬱' to '郁', '胥' to '胥', '能' to '能', '蒼' to '苍', '雙' to '双',
            '聞' to '闻', '莘' to '莘', '黨' to '党', '翟' to '翟', '譚' to '谭',
            '貢' to '贡', '勞' to '劳', '逄' to '逄', '姬' to '姬', '申' to '申',
            '扶' to '扶', '堵' to '堵', '冉' to '冉', '宰' to '宰', '酈' to '郦',
            '雍' to '雍', '郤' to '郤', '璩' to '璩', '桑' to '桑', '桂' to '桂',
            '濮' to '濮', '牛' to '牛', '壽' to '寿', '通' to '通', '邊' to '边',
            '扈' to '扈', '燕' to '燕', '冀' to '冀', '郟' to '郏', '浦' to '浦',
            '尚' to '尚', '農' to '农', '溫' to '温', '別' to '别', '莊' to '庄',
            '晏' to '晏', '柴' to '柴', '瞿' to '瞿', '閻' to '阎', '充' to '充',
            '慕' to '慕', '連' to '连', '茹' to '茹', '習' to '习', '宦' to '宦',
            '艾' to '艾', '魚' to '鱼', '容' to '容', '向' to '向', '古' to '古',
            '易' to '易', '慎' to '慎', '戈' to '戈', '廖' to '廖', '庾' to '庾',
            '終' to '终', '暨' to '暨', '居' to '居', '衡' to '衡', '步' to '步',
            '都' to '都', '耿' to '耿', '滿' to '满', '弘' to '弘', '匡' to '匡',
            '國' to '国', '文' to '文', '寇' to '寇', '廣' to '广', '祿' to '禄',
            '闕' to '阙', '東' to '东', '歐' to '欧', '殳' to '殳', '沃' to '沃',
            '利' to '利', '蔚' to '蔚', '越' to '越', '夔' to '夔', '隆' to '隆',
            '師' to '师', '鞏' to '巩', '厙' to '厍', '聶' to '聂', '晁' to '晁',
            '勾' to '勾', '敖' to '敖', '融' to '融', '冷' to '冷', '訾' to '訾',
            '辛' to '辛', '闞' to '阚', '那' to '那', '簡' to '简', '饒' to '饶',
            '空' to '空', '曾' to '曾', '毋' to '毋', '沙' to '沙', '乜' to '乜',
            '養' to '养', '鞠' to '鞠', '須' to '须', '豐' to '丰', '巢' to '巢',
            '關' to '关', '蒯' to '蒯', '相' to '相', '查' to '查', '後' to '后',
            '荊' to '荆', '紅' to '红', '遊' to '游', '竺' to '竺', '權' to '权',
            '逯' to '逯', '蓋' to '盖', '益' to '益', '桓' to '桓', '公' to '公',
            '仉' to '仉', '督' to '督', '岳' to '岳', '帥' to '帅', '緱' to '缑',
            '亢' to '亢', '況' to '况', '後' to '后', '有' to '有', '琴' to '琴',
            '歸' to '归', '海' to '海', '岳' to '岳', '帥' to '帅', '緱' to '缑',
            '亢' to '亢', '況' to '况', '後' to '后', '有' to '有', '琴' to '琴',
            '歸' to '归', '海' to '海', '晉' to '晋', '楚' to '楚', '閆' to '闫',
            '法' to '法', '汝' to '汝', '鄢' to '鄢', '塗' to '涂', '欽' to '钦',
            '段' to '段', '干' to '干', '百' to '百', '里' to '里', '東' to '东',
            '郭' to '郭', '南' to '南', '門' to '门', '呼' to '呼', '延' to '延',
            '歸' to '归', '海' to '海', '羊' to '羊', '舌' to '舌', '微' to '微',
            '生' to '生', '岳' to '岳', '帥' to '帅', '緱' to '缑', '亢' to '亢',
            '況' to '况', '後' to '后', '有' to '有', '琴' to '琴', '歸' to '归',
            '海' to '海',
        )

    fun normalize(raw: String): String {
        var text = raw.lowercase()
        text = Normalizer.normalize(text, Normalizer.Form.NFKC)
        text = buildString(text.length) {
            for (char in text) append(TraditionalToSimplified[char] ?: char)
        }
        // 去 feat. 及其后内容（标题/歌手常见变体）
        text =
            text.replace(
                Regex("""[\(\[（【]?\s*(feat\.?|ft\.?|featuring)\s+[^)\]）】]*[)\]）】]?"""),
                " ",
            )
        return text.filter { it.isLetterOrDigit() }
    }

    /** 标题核心：去掉括号内版本/feat 说明后归一化（版本词另行比对）。 */
    fun normalizeTitle(raw: String): String {
        val withoutBrackets =
            raw.replace(Regex("""[\(\[（【][^)\]）】]*[)\]）】]"""), " ")
        return normalize(withoutBrackets)
    }

    fun versionWordsIn(rawTitle: String): Set<String> {
        val lowered = rawTitle.lowercase()
        return VersionWords.filter { lowered.contains(it) }.toSet()
    }

    private fun artistMatches(onlineArtist: String, localArtist: String): Boolean {
        val online = normalize(onlineArtist)
        val local = normalize(localArtist)
        if (online.isEmpty() || local.isEmpty()) return false
        if (online == local) return true
        // 多歌手分隔：任一共同歌手即算对得上
        val separators = Regex("""[/、,，&;；|+]""")
        val onlineParts =
            onlineArtist.split(separators).map(::normalize).filter { it.length >= 2 }
        val localParts =
            localArtist.split(separators).map(::normalize).filter { it.length >= 2 }
        if (onlineParts.any { it in localParts }) return true
        return online.contains(local) || local.contains(online)
    }

    /**
     * 在候选里找同一首歌。返回最佳候选；不确定（无候选过门槛）返回 null。
     * 多个同分候选视为同一首歌的重复文件，取第一个。
     */
    fun findMatch(online: OnlineSong, candidates: List<LocalCandidate>): LocalCandidate? {
        val onlineTitle = normalizeTitle(online.title)
        if (onlineTitle.isEmpty()) return null
        val onlineVersions = versionWordsIn(online.title)
        val onlineAlbum = normalize(online.album)

        var best: LocalCandidate? = null
        var bestScore = Int.MIN_VALUE
        for (candidate in candidates) {
            if (candidate.hidden || candidate.uri.isBlank()) continue
            if (normalizeTitle(candidate.title) != onlineTitle) continue
            if (versionWordsIn(candidate.title) != onlineVersions) continue
            if (!artistMatches(online.artist, candidate.artist)) continue

            val durationKnown = online.durationMs > 0 && candidate.durationMs > 0
            val durationDiff =
                if (durationKnown) abs(online.durationMs - candidate.durationMs) else Long.MAX_VALUE
            val albumEqual =
                onlineAlbum.isNotEmpty() && normalize(candidate.album) == onlineAlbum
            when {
                durationKnown && durationDiff > MaxDurationDiffMs -> continue
                !durationKnown && !albumEqual -> continue
            }

            var score = 100
            if (normalize(online.artist) == normalize(candidate.artist)) score += 30
            if (durationKnown) {
                score += if (durationDiff <= 1_000L) 15 else 10
            }
            if (albumEqual) score += 10
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return best
    }
}
