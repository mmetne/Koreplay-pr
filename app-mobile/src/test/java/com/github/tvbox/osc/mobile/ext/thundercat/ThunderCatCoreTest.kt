package com.github.tvbox.osc.mobile.ext.thundercat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ThunderCat 移植逻辑的单元测试。期望值对照原项目
 * drunkleee/Emby.Subtitle.ThunderCat（MIT）的 Tests 与实测上游返回。
 */
class ThunderCatCoreTest {

    @Test
    fun episodeQueryUsesSeriesAndTagThenAlternate() {
        val plan = SearchQueryBuilder.create("绝命毒师", "Breaking Bad", 2008, 1, 1)
        assertEquals(listOf("绝命毒师 S01E01", "Breaking Bad S01E01"), plan.queries)
    }

    @Test
    fun movieQueryUsesYearThenTitleThenAlternate() {
        val plan = SearchQueryBuilder.create("肖申克的救赎", "The Shawshank Redemption", 1994, null, null)
        assertEquals(
            listOf(
                "肖申克的救赎 1994",
                "肖申克的救赎",
                "The Shawshank Redemption 1994",
                "The Shawshank Redemption",
            ),
            plan.queries,
        )
    }

    @Test
    fun mediaCodeQueryComesFirst() {
        val plan = SearchQueryBuilder.create("ABC-123", null, null, null, null)
        assertEquals("ABC-123", plan.queries.first())
        assertEquals("ABC-123", plan.mediaCode)
    }

    @Test
    fun episodeIdentityParsesCommonForms() {
        assertEquals("S01E01", EpisodeIdentity.parse("Breaking.Bad.S01E01.720p")!!.first.tag)
        assertEquals("Breaking.Bad", EpisodeIdentity.parse("Breaking.Bad.S01E01.720p")!!.second)
        assertEquals("S01E02", EpisodeIdentity.parse("Show 1x02")!!.first.tag)
        assertEquals("S02E03", EpisodeIdentity.parse("Show_S2_E3_简中")!!.first.tag)
        assertNull(EpisodeIdentity.parse("绝命毒师"))
        assertEquals(12, EpisodeIdentity.episodeFromName("第12集"))
        assertEquals(3, EpisodeIdentity.seasonFromName("绝命毒师 第三季"))
    }

    @Test
    fun episodeMatchRejectsWrongEpisodeAndWrongShow() {
        val plan = SearchQueryBuilder.create("绝命毒师", "Breaking Bad", null, 1, 1)
        assertTrue(plan.evaluate("Breaking.Bad.S01E01.720p.BluRay.x264.srt").isEligible)
        assertTrue(plan.evaluate("绝命毒师 S01E01 简体.srt").isEligible)
        assertFalse(plan.evaluate("Breaking.Bad.S01E02.720p.srt").isEligible)
        assertFalse(plan.evaluate("Another Show S01E01.srt").isEligible)
        assertFalse(plan.evaluate("绝命毒师").isEligible)
    }

    @Test
    fun looseEpisodeNamesAreEligibleButRankBelowTagged() {
        val plan = SearchQueryBuilder.create("绝命毒师", "Breaking Bad", null, 1, 1)
        val tagged = plan.evaluate("Breaking.Bad.S01E01.720p.srt")
        val loose = plan.evaluate("绝命毒师1-1.ass")
        assertTrue(loose.isEligible)
        assertTrue(loose.rank < tagged.rank)
        assertFalse(plan.evaluate("绝命毒师1-2.ass").isEligible)
        assertTrue(plan.evaluate("《 绝命毒师 》第一季1080P.01.srt").isEligible)
        assertFalse(plan.evaluate("《 绝命毒师 》第一季1080P.02.srt").isEligible)
    }

    @Test
    fun similarityAndExactTitle() {
        assertEquals(1.0, Similarity.getTitleSimilarity("Movie.Title.2026", "movie title 2026"), 0.001)
        assertTrue(Similarity.areEquivalentTitles("Breaking Bad", "breaking.bad"))
        assertTrue(Similarity.getTitleSimilarity("Breaking Bad", "Breaking Bad S01E01") > 0.55)
    }

    @Test
    fun mediaCodeConflictIsRejected() {
        val match = SearchResultMatcher.evaluate("ABC-123", "XYZ-999 字幕", "ABC-123", cidMatch = false)
        assertFalse(match.isEligible)
        assertTrue(match.hasIdentifierConflict)
        val hit = SearchResultMatcher.evaluate("ABC-123", "abc_123.srt", "ABC-123", cidMatch = false)
        assertEquals(SearchMatchKind.MediaCode, hit.kind)
        assertEquals("[ID] abc_123.srt", SearchResultMatcher.formatDisplayName("abc_123.srt", hit.kind))
    }

    @Test
    fun languageNormalization() {
        assertEquals("chi", LanguageNormalizer.normalize("zh-CN"))
        assertEquals("chi", LanguageNormalizer.normalize("简体"))
        assertEquals("eng", LanguageNormalizer.normalize("en"))
        assertEquals("jpn", LanguageNormalizer.normalize("日语"))
        assertEquals("kor", LanguageNormalizer.normalize("ko"))
        assertEquals("zh-TW", LanguageNormalizer.toBcp47("chi", "繁体"))
        assertEquals("zh-CN", LanguageNormalizer.toBcp47("chi", "简体"))
        assertTrue(LanguageNormalizer.reportsRequestedLanguage("zh-CN", listOf("简体&英语")))
        assertEquals("eng", LanguageNormalizer.resolveReportedLanguage("chi", listOf("", "en")))
        assertEquals("chi", LanguageNormalizer.resolveReportedLanguage("chi", listOf("")))
    }

    @Test
    fun subtitleCatCandidatesPreferSimplifiedOrTraditional() {
        assertEquals("zh-CN", LanguageNormalizer.subtitleCatCandidates("zh-CN")[0])
        assertEquals("zh-TW", LanguageNormalizer.subtitleCatCandidates("zh-TW")[0])
    }

    @Test
    fun subtitleCatSearchParsing() {
        val html = """
            <table><tr><td>
            <a class='result' href='subs/1431/Breaking.bad.S01E01.html'><strong>Breaking.bad.S01E01</strong> DVDRip</a>
            <a href="#">Ignore</a>
            <a href="/other/page.html">Not a subtitle</a>
            </td></tr></table>
        """.trimIndent()
        val items = SubtitleCatHtmlParser.parseSearchResults(html, "https://subtitlecat.com/", 40)
        assertEquals(1, items.size)
        assertEquals("Breaking.bad.S01E01 DVDRip", items[0].title)
        assertEquals("https://subtitlecat.com/subs/1431/Breaking.bad.S01E01.html", items[0].detailUrl)
    }

    @Test
    fun subtitleCatDownloadSelectionFollowsLanguagePreference() {
        // 页面里繁体排在简体前面：请求简体仍应选简体（与原实现按页面顺序不同）
        val html = """
            <a id="download_zh-TW" href="/subs/1/movie-zh-TW.srt">繁</a>
            <a id="download_zh-CN" href="/subs/2/movie zh-CN.srt">简</a>
            <a id="download_en" href="/subs/3/movie-en.srt">EN</a>
        """.trimIndent()
        val simplified = SubtitleCatHtmlParser.selectDownloadLink(
            html, "https://subtitlecat.com/subs/9/movie.html", "zh-CN",
        )
        assertEquals("zh-CN", simplified!!.languageSuffix)
        assertEquals("https://subtitlecat.com/subs/2/movie%20zh-CN.srt", simplified.url)
        val traditional = SubtitleCatHtmlParser.selectDownloadLink(
            html, "https://subtitlecat.com/subs/9/movie.html", "zh-TW",
        )
        assertEquals("zh-TW", traditional!!.languageSuffix)
        assertNull(
            SubtitleCatHtmlParser.selectDownloadLink(html, "https://subtitlecat.com/", "ja"),
        )
    }

    @Test
    fun contentValidatorRejectsArchivesAndErrorPages() {
        assertFalse(SubtitleContentValidator.isSupportedText(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2)))
        assertFalse(SubtitleContentValidator.isSupportedText("<html>error</html>".toByteArray()))
        assertFalse(SubtitleContentValidator.isSupportedText("{\"code\":1}".toByteArray()))
        assertTrue(
            SubtitleContentValidator.isSupportedText(
                "1\r\n00:00:01,000 --> 00:00:02,000\r\n你好\r\n".toByteArray(Charsets.UTF_8),
            ),
        )
        assertTrue(
            SubtitleContentValidator.isSupportedText(
                "[Script Info]\r\nTitle: test\r\n".toByteArray(Charsets.UTF_8),
            ),
        )
    }

    @Test
    fun formatNormalization() {
        assertEquals("srt", SubtitleFormat.normalize(".SRT"))
        assertEquals("ass", SubtitleFormat.normalize(null, "/subs/1/movie.ass"))
        assertNull(SubtitleFormat.normalize("zip", "/subs/1/movie.srt"))
        assertNull(SubtitleFormat.normalize(null, "/subs/1/movie"))
    }

    @Test
    fun decoderHandlesGbkBig5AndUtf16() {
        val simplified = "我的名字叫Walter"
        val gbk = simplified.toByteArray(charset("GBK"))
        assertEquals(simplified, SubtitleTextDecoder.decode(gbk, "zh-CN"))
        val traditional = "我的名字叫Walter，這是繁體字幕"
        val big5 = traditional.toByteArray(charset("Big5"))
        assertEquals(traditional, SubtitleTextDecoder.decode(big5, "zh-TW"))
        assertEquals(
            simplified,
            SubtitleTextDecoder.decode(
                byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + simplified.toByteArray(Charsets.UTF_16LE),
            ),
        )
        assertEquals(simplified, SubtitleTextDecoder.decode(simplified.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun percentEncoding() {
        assertEquals(
            "Breaking%20Bad%20S01E01",
            SubtitleCatHtmlParser.percentEncode("Breaking Bad S01E01"),
        )
        assertEquals("%E7%BB%9D", SubtitleCatHtmlParser.percentEncode("绝"))
    }
}
