package com.example.earwormdiary.data.network

import com.example.earwormdiary.data.model.SongSearchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test

class LyricSearchResponseParsingTest {
    @Test
    fun neteaseLyricSearchParsesTrackMetadataCoverAndLyrics() {
        val response = """
            {
              "code": 200,
              "result": {
                "songs": [{
                  "id": 123456,
                  "name": "月光",
                  "ar": [{"name": "歌手甲"}],
                  "al": {"name": "夜色", "picUrl": "http://example.com/cover.jpg"},
                  "lyrics": [{"txt": "[00:12.34]月光洒在<b>窗边</b>"}]
                }]
              }
            }
        """.trimIndent()

        assertEquals(1006, NeteaseApi.searchTypeFor(SongSearchMode.LYRIC))
        val item = NeteaseApi.parseSearchResponse(response, "窗边", SongSearchMode.LYRIC).single()

        assertEquals("月光", item.title)
        assertEquals("歌手甲", item.artist)
        assertEquals("https://example.com/cover.jpg", item.albumArtUrl)
        assertEquals(123456L, item.id)
        assertEquals("月光洒在窗边", item.lyricSnippet?.text)
        assertEquals(listOf(4..5), item.lyricSnippet?.matchedRanges)
    }

    @Test
    fun neteaseLyricResultWithoutCoverIsSafeAndUsesNestedText() {
        val response = """
            {"code":200,"result":{"songs":[{
              "id":99,"name":"无封面歌","artists":[{"name":"独立歌手"}],
              "lyrics":{"content":"<em>灯火</em>阑珊"}
            }]}}
        """.trimIndent()

        val item = NeteaseApi.parseSearchResponse(response, "灯火", SongSearchMode.LYRIC).single()
        assertEquals("", item.albumArtUrl)
        assertEquals("灯火阑珊", item.lyricSnippet?.text)
        assertTrue(item.albumArtUrl.isEmpty())
    }

    @Test
    fun qqLegacyTypeSevenResponseDecodesEntitiesAndHighlightTags() {
        val response = """
            {
              "code": 0,
              "data": {"song": {"list": [{
                "songmid": "mid123",
                "songid": 771122,
                "songname": "想象",
                "singer": [{"name": "QQ 歌手"}],
                "albummid": "album1",
                "content": "&#10;It&apos;s <em>ALIVE</em> &quot;again&quot; &amp; again"
              }]}}
            }
        """.trimIndent()

        assertEquals(7, QqMusicApi.searchTypeFor(SongSearchMode.LYRIC))
        val item = QqMusicApi.parseSearchResponse(response, "alive", SongSearchMode.LYRIC).single()

        assertEquals("想象", item.title)
        assertEquals("QQ 歌手", item.artist)
        assertTrue(item.albumArtUrl.contains("album1"))
        assertEquals("It's ALIVE \"again\" & again", item.lyricSnippet?.text)
        assertEquals(listOf(5..9), item.lyricSnippet?.matchedRanges)
    }

    @Test
    fun qqLegacyLyricSearchParsesDataLyricListAndEscapedLineBreaks() {
        val response = """
            {
              "code": 0,
              "data": {"lyric": {"list": [{
                "songmid": "0039MnYb0qxYhV",
                "songid": 97773,
                "songname": "晴天",
                "singer": [{"name": "周杰伦"}],
                "albummid": "000MkMni19ClKG",
                "content": "故事的小黄花\\\\n从出生那年就飘着\\\\n刮风这天我试过握着你手"
              }]}}
            }
        """.trimIndent()

        val item = QqMusicApi.parseSearchResponse(response, "刮风这天", SongSearchMode.LYRIC).single()

        assertEquals("晴天", item.title)
        assertEquals("周杰伦", item.artist)
        assertTrue(item.albumArtUrl.contains("000MkMni19ClKG"))
        assertEquals("从出生那年就飘着\n刮风这天我试过握着你手", item.lyricSnippet?.text)
        assertEquals(listOf(9..12), item.lyricSnippet?.matchedRanges)
    }

    @Test
    fun qqMusicuStyleNestedResponseParsesContentAndMissingCover() {
        val response = """
            {
              "req_1": {"data": {"body": {"song": {"list": [{
                "mid": "mid456", "name": "追光", "singer": [{"name": "林"}],
                "content": "追着<em>光</em>前行"
              }]}}}}
            }
        """.trimIndent()

        val item = QqMusicApi.parseSearchResponse(response, "sun", SongSearchMode.LYRIC).single()
        assertEquals("追光", item.title)
        assertEquals("", item.albumArtUrl)
        assertEquals("追着光前行", item.lyricSnippet?.text)
        assertNotNull(item.lyricSnippet)
        assertFalse(item.lyricSnippet!!.matchedRanges.isEmpty())
    }

    @Test
    fun qqMusicuSearchRequestIncludesDesktopModuleAndLyricSearchType() {
        val request = JSONObject(
            QqMusicApi.createMusicuSearchRequest("记忆中的歌词", 20, SongSearchMode.LYRIC)
        )
        val search = request.getJSONObject("req_1")

        assertEquals("music.search.SearchCgiService", search.getString("module"))
        assertEquals("DoSearchForQQMusicDesktop", search.getString("method"))
        assertEquals("记忆中的歌词", search.getJSONObject("param").getString("query"))
        assertEquals(7, search.getJSONObject("param").getInt("search_type"))
        assertEquals(20, search.getJSONObject("param").getInt("num_per_page"))
    }
}
