package com.example.data

import com.example.model.TrackItem

/**
 * Curated showcase catalog demonstrating W3C TTML2 ruby annotations (Furigana, Zhuyin, Pinyin),
 * word-by-word karaoke timing, translations, romanization, and section markers.
 * Each track pairs with a softly synthesized ambient demo audio file generated locally.
 */
object SampleCatalog {

    val tracks: List<TrackItem> by lazy { listOf(
        TrackItem(
            id = "demo_midnight_tokyo",
            title = "雨夜ネオン (Neon Rain)",
            artist = "星野ミナ",
            album = "Midnight Shibuya",
            durationMs = 36_000L,
            coverDrawableKey = "img_cover_midnight_tokyo",
            ttmlXml = TOKYO_NEON_TTML,
            isDemo = true,
            accentHex = 0xFF5CE1E6,
            secondaryAccentHex = 0xFFFF6B9D,
        ),
        TrackItem(
            id = "demo_paper_lanterns",
            title = "湖畔浮燈",
            artist = "林語晨",
            album = "暮色詩集",
            durationMs = 36_000L,
            coverDrawableKey = "img_cover_paper_lanterns",
            ttmlXml = PAPER_LANTERNS_TTML,
            isDemo = true,
            accentHex = 0xFFFFB86C,
            secondaryAccentHex = 0xFF9F7AEA,
        ),
        TrackItem(
            id = "demo_aurora_prism",
            title = "極光稜鏡 (Aurora Prism)",
            artist = "Sora & Kael",
            album = "Refraction Vol. 2",
            durationMs = 36_000L,
            coverDrawableKey = "img_cover_aurora_prism",
            ttmlXml = AURORA_PRISM_TTML,
            isDemo = true,
            accentHex = 0xFF50E3A4,
            secondaryAccentHex = 0xFF5CE1E6,
        ),
    ) }

    // Japanese City Pop TTML2 with Furigana Ruby + Word-by-word timing + Traditional Chinese translation + Romaji
    private val TOKYO_NEON_TTML = """
<?xml version="1.0" encoding="UTF-8"?>
<tt xmlns="http://www.w3.org/ns/ttml"
    xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
    xmlns:tts="http://www.w3.org/ns/ttml#styling"
    xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
    xml:lang="ja">
  <head>
    <metadata>
      <ttm:title>雨夜ネオン (Neon Rain)</ttm:title>
      <ttm:agent type="person" xml:id="v1"><ttm:name>星野ミナ</ttm:name></ttm:agent>
      <ttm:agent type="person" xml:id="v2"><ttm:name>Chorus</ttm:name></ttm:agent>
    </metadata>
  </head>
  <body dur="00:36.000">
    <div itunes:songPart="Verse 1">
      <p begin="00:00.500" end="00:05.800" ttm:agent="v1">
        <span tts:ruby="container" begin="00:00.500" end="00:01.700"><span tts:ruby="base">雨</span><span tts:ruby="text">あめ</span></span><span begin="00:01.700" end="00:02.300">の</span><span tts:ruby="container" begin="00:02.300" end="00:03.600"><span tts:ruby="base">東京</span><span tts:ruby="text">とうきょう</span></span><span begin="00:03.600" end="00:04.200">に</span><span tts:ruby="container" begin="00:04.200" end="00:05.800"><span tts:ruby="base">光</span><span tts:ruby="text">ひかり</span></span>
        <span ttm:role="x-translation">在雨中的東京綻放著微光</span>
        <span ttm:role="x-roman">Ame no Toukyou ni hikari</span>
      </p>
      <p begin="00:06.000" end="00:11.600" ttm:agent="v1">
        <span tts:ruby="container" begin="00:06.000" end="00:07.400"><span tts:ruby="base">濡</span><span tts:ruby="text">ぬ</span></span><span begin="00:07.400" end="00:08.100">れた</span><span tts:ruby="container" begin="00:08.100" end="00:09.600"><span tts:ruby="base">夜道</span><span tts:ruby="text">よみち</span></span><span begin="00:09.600" end="00:10.300">に</span><span tts:ruby="container" begin="00:10.300" end="00:11.600"><span tts:ruby="base">映</span><span tts:ruby="text">うつ</span></span>
        <span ttm:role="x-translation">倒映在被雨水沾濕的夜路</span>
        <span ttm:role="x-roman">Nureta yomichi ni utsu</span>
      </p>
    </div>
    <div itunes:songPart="Pre-Chorus">
      <p begin="00:12.000" end="00:17.600" ttm:agent="v1">
        <span tts:ruby="container" begin="00:12.000" end="00:13.400"><span tts:ruby="base">蒼</span><span tts:ruby="text">あお</span></span><span begin="00:13.400" end="00:14.100">い</span><span tts:ruby="container" begin="00:14.100" end="00:15.500"><span tts:ruby="base">月</span><span tts:ruby="text">つき</span></span><span begin="00:15.500" end="00:16.100">が</span><span tts:ruby="container" begin="00:16.100" end="00:17.600"><span tts:ruby="base">揺</span><span tts:ruby="text">ゆ</span></span><span begin="00:17.000" end="00:17.600">れる</span>
        <span ttm:role="x-translation">湛藍的月影在霧氣裡輕輕搖曳</span>
        <span ttm:role="x-roman">Aoi tsuki ga yureru</span>
      </p>
    </div>
    <div itunes:songPart="Chorus">
      <p begin="00:18.000" end="00:23.600" ttm:agent="v1">
        <span tts:ruby="container" begin="00:18.000" end="00:19.200"><span tts:ruby="base">君</span><span tts:ruby="text">きみ</span></span><span begin="00:19.200" end="00:19.800">の</span><span tts:ruby="container" begin="00:19.800" end="00:21.200"><span tts:ruby="base">声</span><span tts:ruby="text">こえ</span></span><span begin="00:21.200" end="00:21.800">を</span><span tts:ruby="container" begin="00:21.800" end="00:23.600"><span tts:ruby="base">探</span><span tts:ruby="text">さが</span></span><span begin="00:22.900" end="00:23.600">して</span>
        <span ttm:role="x-translation">循著你溫柔的聲音不停尋找</span>
        <span ttm:role="x-roman">Kimi no koe o sagashite</span>
        <span ttm:role="x-bg" begin="00:21.000" end="00:23.600">Midnight melody</span>
      </p>
      <p begin="00:24.000" end="00:29.600" ttm:agent="v2">
        <span tts:ruby="container" begin="00:24.000" end="00:25.400"><span tts:ruby="base">星</span><span tts:ruby="text">ほし</span></span><span begin="00:25.400" end="00:26.100">の</span><span tts:ruby="container" begin="00:26.100" end="00:27.500"><span tts:ruby="base">降</span><span tts:ruby="text">ふ</span></span><span begin="00:27.500" end="00:28.100">る</span><span tts:ruby="container" begin="00:28.100" end="00:29.600"><span tts:ruby="base">街</span><span tts:ruby="text">まち</span></span><span begin="00:29.000" end="00:29.600">へ</span>
        <span ttm:role="x-translation">走向星光緩緩飄落的街道</span>
        <span ttm:role="x-roman">Hoshi no furu machi e</span>
      </p>
      <p begin="00:30.000" end="00:35.500" ttm:agent="v1">
        <span tts:ruby="container" begin="00:30.000" end="00:31.500"><span tts:ruby="base">永遠</span><span tts:ruby="text">えいえん</span></span><span begin="00:31.500" end="00:32.300">に</span><span tts:ruby="container" begin="00:32.300" end="00:33.900"><span tts:ruby="base">歌</span><span tts:ruby="text">うた</span></span><span begin="00:33.900" end="00:35.500">おう</span>
        <span ttm:role="x-translation">在這一刻永遠地歌唱下去</span>
        <span ttm:role="x-roman">Eien ni utaou</span>
      </p>
    </div>
  </body>
</tt>
    """.trimIndent()

    // Traditional Chinese Indie Ballad TTML2 with Bopomofo / Zhuyin Ruby annotations!
    private val PAPER_LANTERNS_TTML = """
<?xml version="1.0" encoding="UTF-8"?>
<tt xmlns="http://www.w3.org/ns/ttml"
    xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
    xmlns:tts="http://www.w3.org/ns/ttml#styling"
    xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
    xml:lang="zh-Hant">
  <head>
    <metadata>
      <ttm:title>湖畔浮燈</ttm:title>
      <ttm:agent type="person" xml:id="v1"><ttm:name>林語晨</ttm:name></ttm:agent>
    </metadata>
  </head>
  <body dur="00:36.000">
    <div itunes:songPart="Verse">
      <p begin="00:00.500" end="00:05.800" ttm:agent="v1">
        <span tts:ruby="container" begin="00:00.500" end="00:01.350"><span tts:ruby="base">暮</span><span tts:ruby="text">ㄇㄨˋ</span></span><span tts:ruby="container" begin="00:01.350" end="00:02.200"><span tts:ruby="base">色</span><span tts:ruby="text">ㄙㄜˋ</span></span><span tts:ruby="container" begin="00:02.200" end="00:03.100"><span tts:ruby="base">輕</span><span tts:ruby="text">ㄑㄧㄥ</span></span><span tts:ruby="container" begin="00:03.100" end="00:04.000"><span tts:ruby="base">落</span><span tts:ruby="text">ㄌㄨㄛˋ</span></span><span tts:ruby="container" begin="00:04.000" end="00:04.900"><span tts:ruby="base">湖</span><span tts:ruby="text">ㄏㄨˊ</span></span><span tts:ruby="container" begin="00:04.900" end="00:05.800"><span tts:ruby="base">面</span><span tts:ruby="text">ㄇㄧㄢˋ</span></span>
        <span ttm:role="x-translation">Twilight softly settles on the lake</span>
        <span ttm:role="x-roman">Mùsè qīng luò húmiàn</span>
      </p>
      <p begin="00:06.100" end="00:11.600" ttm:agent="v1">
        <span tts:ruby="container" begin="00:06.100" end="00:07.000"><span tts:ruby="base">霧</span><span tts:ruby="text">ㄨˋ</span></span><span tts:ruby="container" begin="00:07.000" end="00:07.900"><span tts:ruby="base">嵐</span><span tts:ruby="text">ㄌㄢˊ</span></span><span tts:ruby="container" begin="00:07.900" end="00:08.800"><span tts:ruby="base">繞</span><span tts:ruby="text">ㄖㄠˋ</span></span><span tts:ruby="container" begin="00:08.800" end="00:09.700"><span tts:ruby="base">過</span><span tts:ruby="text">ㄍㄨㄛˋ</span></span><span tts:ruby="container" begin="00:09.700" end="00:10.650"><span tts:ruby="base">青</span><span tts:ruby="text">ㄑㄧㄥ</span></span><span tts:ruby="container" begin="00:10.650" end="00:11.600"><span tts:ruby="base">山</span><span tts:ruby="text">ㄕㄢ</span></span>
        <span ttm:role="x-translation">Mist drifts gently past the emerald hills</span>
        <span ttm:role="x-roman">Wùlán rào guò qīngshān</span>
      </p>
    </div>
    <div itunes:songPart="Chorus">
      <p begin="00:12.000" end="00:17.600" ttm:agent="v1">
        <span tts:ruby="container" begin="00:12.000" end="00:12.900"><span tts:ruby="base">萬</span><span tts:ruby="text">ㄨㄢˋ</span></span><span tts:ruby="container" begin="00:12.900" end="00:13.850"><span tts:ruby="base">盞</span><span tts:ruby="text">ㄓㄢˇ</span></span><span tts:ruby="container" begin="00:13.850" end="00:14.750"><span tts:ruby="base">浮</span><span tts:ruby="text">ㄈㄨˊ</span></span><span tts:ruby="container" begin="00:14.750" end="00:15.700"><span tts:ruby="base">燈</span><span tts:ruby="text">ㄉㄥ</span></span><span tts:ruby="container" begin="00:15.700" end="00:16.650"><span tts:ruby="base">閃</span><span tts:ruby="text">ㄕㄢˇ</span></span><span tts:ruby="container" begin="00:16.650" end="00:17.600"><span tts:ruby="base">爍</span><span tts:ruby="text">ㄕㄨㄛˋ</span></span>
        <span ttm:role="x-translation">Ten thousand paper lanterns softly glow</span>
        <span ttm:role="x-roman">Wàn zhǎn fúdēng shǎnshuò</span>
      </p>
      <p begin="00:18.000" end="00:23.600" ttm:agent="v1">
        <span tts:ruby="container" begin="00:18.000" end="00:18.900"><span tts:ruby="base">載</span><span tts:ruby="text">ㄗㄞˋ</span></span><span tts:ruby="container" begin="00:18.900" end="00:19.800"><span tts:ruby="base">著</span><span tts:ruby="text">ㄓㄜ˙</span></span><span tts:ruby="container" begin="00:19.800" end="00:20.750"><span tts:ruby="base">你</span><span tts:ruby="text">ㄋㄧˇ</span></span><span tts:ruby="container" begin="00:20.750" end="00:21.700"><span tts:ruby="base">我</span><span tts:ruby="text">ㄨㄛˇ</span></span><span tts:ruby="container" begin="00:21.700" end="00:22.650"><span tts:ruby="base">心</span><span tts:ruby="text">ㄒㄧㄣ</span></span><span tts:ruby="container" begin="00:22.650" end="00:23.600"><span tts:ruby="base">願</span><span tts:ruby="text">ㄩㄢˋ</span></span>
        <span ttm:role="x-translation">Carrying every wish from our hearts</span>
        <span ttm:role="x-roman">Zàizhe nǐ wǒ xīnyuàn</span>
      </p>
      <p begin="00:24.000" end="00:29.600" ttm:agent="v1">
        <span tts:ruby="container" begin="00:24.000" end="00:24.950"><span tts:ruby="base">願</span><span tts:ruby="text">ㄩㄢˋ</span></span><span tts:ruby="container" begin="00:24.950" end="00:25.850"><span tts:ruby="base">歲</span><span tts:ruby="text">ㄙㄨㄟˋ</span></span><span tts:ruby="container" begin="00:25.850" end="00:26.800"><span tts:ruby="base">月</span><span tts:ruby="text">ㄩㄝˋ</span></span><span tts:ruby="container" begin="00:26.800" end="00:27.700"><span tts:ruby="base">如</span><span tts:ruby="text">ㄖㄨˊ</span></span><span tts:ruby="container" begin="00:27.700" end="00:28.650"><span tts:ruby="base">詩</span><span tts:ruby="text">ㄕ</span></span><span tts:ruby="container" begin="00:28.650" end="00:29.600"><span tts:ruby="base">篇</span><span tts:ruby="text">ㄆㄧㄢ</span></span>
        <span ttm:role="x-translation">May the passing years unfold like poetry</span>
        <span ttm:role="x-roman">Yuàn suìyuè rú shīpiān</span>
      </p>
      <p begin="00:30.000" end="00:35.500" ttm:agent="v1">
        <span tts:ruby="container" begin="00:30.000" end="00:31.100"><span tts:ruby="base">微</span><span tts:ruby="text">ㄨㄟˊ</span></span><span tts:ruby="container" begin="00:31.100" end="00:32.200"><span tts:ruby="base">光</span><span tts:ruby="text">ㄍㄨㄤ</span></span><span tts:ruby="container" begin="00:32.200" end="00:33.300"><span tts:ruby="base">永</span><span tts:ruby="text">ㄩㄥˇ</span></span><span tts:ruby="container" begin="00:33.300" end="00:34.400"><span tts:ruby="base">不</span><span tts:ruby="text">ㄅㄨˋ</span></span><span tts:ruby="container" begin="00:34.400" end="00:35.500"><span tts:ruby="base">熄</span><span tts:ruby="text">ㄒㄧˊ</span></span>
        <span ttm:role="x-translation">Where the gentle glow never fades away</span>
        <span ttm:role="x-roman">Wēiguāng yǒng bù xí</span>
      </p>
    </div>
  </body>
</tt>
    """.trimIndent()

    // Bilingual Ambient Electronic TTML2 with Pinyin Ruby + Duet agent alignment
    private val AURORA_PRISM_TTML = """
<?xml version="1.0" encoding="UTF-8"?>
<tt xmlns="http://www.w3.org/ns/ttml"
    xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
    xmlns:tts="http://www.w3.org/ns/ttml#styling"
    xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
    xml:lang="zh-Hant">
  <head>
    <metadata>
      <ttm:title>極光稜鏡 (Aurora Prism)</ttm:title>
      <ttm:agent type="person" xml:id="v1"><ttm:name>Sora</ttm:name></ttm:agent>
      <ttm:agent type="person" xml:id="v2"><ttm:name>Kael</ttm:name></ttm:agent>
    </metadata>
  </head>
  <body dur="00:36.000">
    <div itunes:songPart="Intro">
      <p begin="00:00.500" end="00:06.200" ttm:agent="v1">
        <span tts:ruby="container" begin="00:00.500" end="00:01.900"><span tts:ruby="base">極光</span><span tts:ruby="text">jíguāng</span></span><span begin="00:01.900" end="00:03.200"> </span><span tts:ruby="container" begin="00:02.200" end="00:04.100"><span tts:ruby="base">折射</span><span tts:ruby="text">zhéshè</span></span><span begin="00:04.100" end="00:04.800"> </span><span tts:ruby="container" begin="00:04.800" end="00:06.200"><span tts:ruby="base">星河</span><span tts:ruby="text">xīnghé</span></span>
        <span ttm:role="x-translation">Aurora refracts across the river of stars</span>
      </p>
      <p begin="00:06.600" end="00:12.000" ttm:agent="v2">
        <span begin="00:06.600" end="00:08.000">Through </span><span begin="00:08.000" end="00:09.600">crystal </span><span begin="00:09.600" end="00:12.000">silence</span>
        <span ttm:role="x-translation">穿越如水晶般澄澈的靜謐</span>
      </p>
    </div>
    <div itunes:songPart="Drop">
      <p begin="00:12.500" end="00:18.200" ttm:agent="v1">
        <span tts:ruby="container" begin="00:12.500" end="00:14.200"><span tts:ruby="base">翠綠</span><span tts:ruby="text">cuìlǜ</span></span><span tts:ruby="container" begin="00:14.200" end="00:16.100"><span tts:ruby="base">微風</span><span tts:ruby="text">wēifēng</span></span><span tts:ruby="container" begin="00:16.100" end="00:18.200"><span tts:ruby="base">甦醒</span><span tts:ruby="text">sūxǐng</span></span>
        <span ttm:role="x-translation">Emerald winds awaken in the dark</span>
      </p>
      <p begin="00:18.600" end="00:24.200" ttm:agent="v2">
        <span begin="00:18.600" end="00:20.400">Colors </span><span begin="00:20.400" end="00:22.200">breathe </span><span begin="00:22.200" end="00:24.200">in time</span>
        <span ttm:role="x-translation">光影隨著節拍自由呼吸</span>
      </p>
      <p begin="00:24.800" end="00:30.200" ttm:agent="v1">
        <span tts:ruby="container" begin="00:24.800" end="00:26.500"><span tts:ruby="base">餘音</span><span tts:ruby="text">yúyīn</span></span><span tts:ruby="container" begin="00:26.500" end="00:28.400"><span tts:ruby="base">化作</span><span tts:ruby="text">huàzuò</span></span><span tts:ruby="container" begin="00:28.400" end="00:30.200"><span tts:ruby="base">漣漪</span><span tts:ruby="text">liányī</span></span>
        <span ttm:role="x-translation">Lingering echoes turn into ripples</span>
      </p>
      <p begin="00:30.600" end="00:35.500" ttm:agent="v2">
        <span begin="00:30.600" end="00:32.200">Float </span><span begin="00:32.200" end="00:33.800">beyond </span><span begin="00:33.800" end="00:35.500">the night</span>
        <span ttm:role="x-translation">漂浮於夜色彼端的無垠光海</span>
      </p>
    </div>
  </body>
</tt>
    """.trimIndent()
}
