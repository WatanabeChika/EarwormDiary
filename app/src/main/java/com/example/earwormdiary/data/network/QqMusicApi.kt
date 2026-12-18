package com.example.earwormdiary.data.network

import androidx.core.net.toUri
import com.example.earwormdiary.data.model.LocalSong
import com.example.earwormdiary.data.model.RemoteSongSource
import com.example.earwormdiary.data.model.SongSearchMode
import com.example.earwormdiary.data.model.SongSearchResult
import com.example.earwormdiary.utils.LyricSnippetUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

object QqMusicApi {
    private const val SEARCH_API = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp"
    private const val DETAIL_API = "https://u.y.qq.com/cgi-bin/musicu.fcg"

    suspend fun searchSongs(
        keyword: String,
        limit: Int,
        mode: SongSearchMode = SongSearchMode.SONG
    ): List<LocalSong> = searchSongResults(keyword, limit, mode).map { it.song }

    suspend fun searchSongResults(
        keyword: String,
        limit: Int,
        mode: SongSearchMode = SongSearchMode.SONG
    ): List<SongSearchResult> = withContext(Dispatchers.IO) {
        if (keyword.isBlank()) return@withContext emptyList()

        requestSearch(keyword, limit, mode).map(ParsedSongSearchItem::toSearchResult)
    }

    internal fun searchTypeFor(mode: SongSearchMode): Int = when (mode) {
        SongSearchMode.SONG -> 0
        SongSearchMode.LYRIC -> 7
    }

    private suspend fun requestSearch(keyword: String, limit: Int, mode: SongSearchMode): List<ParsedSongSearchItem> {
        val encodedKeyword = URLEncoder.encode(keyword, "UTF-8")
        val payload = createMusicuSearchRequest(keyword, limit, mode)

        val encodedPayload = URLEncoder.encode(payload, "UTF-8")
        val musicuUrl = "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json"
        val endpoints = buildList<Pair<String, String?>> {
            if (mode == SongSearchMode.SONG) {
                add("$SEARCH_API?format=json&p=1&n=$limit&w=$encodedKeyword" to null)
            } else {
                add("$SEARCH_API?format=json&p=1&n=$limit&t=${searchTypeFor(mode)}&w=$encodedKeyword" to null)
            }
            add(musicuUrl to payload)
            add("$musicuUrl&data=$encodedPayload" to null)
        }.distinct()
        for ((endpoint, body) in endpoints) {
            val response = request(endpoint, body) ?: continue
            val items = parseSearchResponse(response, keyword, mode)
            if (items.isNotEmpty()) return items
        }
        return emptyList()
    }

    internal fun createMusicuSearchRequest(keyword: String, limit: Int, mode: SongSearchMode): String {
        return JSONObject().apply {
            put("comm", JSONObject().put("ct", 24).put("cv", 0).put("uin", 0))
            put(
                "req_1",
                JSONObject().apply {
                    put("module", "music.search.SearchCgiService")
                    put("method", "DoSearchForQQMusicDesktop")
                    put(
                        "param",
                        JSONObject()
                            .put("query", keyword)
                            .put("search_type", searchTypeFor(mode))
                            .put("num_per_page", limit)
                            .put("page_num", 1)
                    )
                }
            )
        }.toString()
    }

    internal fun parseSearchResponse(
        response: String,
        keyword: String,
        mode: SongSearchMode
    ): List<ParsedSongSearchItem> {
        val jsonObject = runCatching { JSONObject(stripJsonp(response)) }.getOrNull() ?: return emptyList()
        val songs = if (mode == SongSearchMode.LYRIC) {
            findLyricArray(jsonObject) ?: findSongArray(jsonObject)
        } else {
            findSongArray(jsonObject)
        } ?: return emptyList()

        return buildList {
            for (index in 0 until songs.length()) {
                runCatching {
                    parseSearchSong(songs.getJSONObject(index), keyword, mode)
                }.getOrNull()?.let(::add)
            }
        }
    }

    private fun findLyricArray(value: Any?, depth: Int = 0): JSONArray? {
        if (depth > 8) return null
        when (value) {
            is JSONObject -> {
                val lyric = value.opt("lyric")
                if (lyric is JSONObject) {
                    lyric.optJSONArray("list")?.let { return it }
                }
                for (key in arrayOf("data", "body", "result", "req_1")) {
                    findLyricArray(value.opt(key), depth + 1)?.let { return it }
                }
            }
            is JSONArray -> {
                for (index in 0 until value.length()) {
                    findLyricArray(value.opt(index), depth + 1)?.let { return it }
                }
            }
        }
        return null
    }

    private fun findSongArray(value: Any?, depth: Int = 0): JSONArray? {
        if (depth > 8) return null
        when (value) {
            is JSONObject -> {
                for (key in arrayOf("song", "songlist", "songs")) {
                    val songValue = value.opt(key)
                    if (songValue is JSONArray) return songValue
                    if (songValue is JSONObject) {
                        for (listKey in arrayOf("list", "songlist", "itemlist", "items")) {
                            songValue.optJSONArray(listKey)?.let { return it }
                        }
                    }
                }
                for (key in arrayOf("req_1", "req", "data", "body", "search_result", "result", "music")) {
                    findSongArray(value.opt(key), depth + 1)?.let { return it }
                }
                for (key in value.keys()) {
                    if (key.startsWith("music.search.") || key.endsWith("DoSearchForQQMusicDesktop")) {
                        findSongArray(value.opt(key), depth + 1)?.let { return it }
                    }
                }
            }
            is JSONArray -> {
                for (index in 0 until value.length()) {
                    findSongArray(value.opt(index), depth + 1)?.let { return it }
                }
            }
        }
        return null
    }

    internal suspend fun getLyrics(songMid: String): List<String> = withContext(Dispatchers.IO) {
        val mid = URLEncoder.encode(songMid, "UTF-8")
        val url = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg" +
            "?songmid=$mid&format=json&nobase64=1&g_tk=5381&platform=yqq.json"
        request(url)?.let(::parseLyrics).orEmpty()
    }

    internal fun parseLyrics(response: String): List<String> {
        val json = JSONObject(stripJsonp(response))
        if (json.optInt("code") != 0 || json.optInt("retcode") != 0) return emptyList()
        return listOf("lyric", "trans").mapNotNull { key ->
            (json.opt(key) as? String)?.takeIf(String::isNotBlank)
        }.distinct()
    }

    suspend fun getSongDetail(songMid: String): LocalSong? = withContext(Dispatchers.IO) {
        val requestJson = """
            {
              "songinfo": {
                "module": "music.pf_song_detail_svr",
                "method": "get_song_detail_yqq",
                "param": {
                  "song_mid": "$songMid",
                  "song_type": 0
                }
              }
            }
        """.trimIndent()

        val response = request("$DETAIL_API?format=json&data=${URLEncoder.encode(requestJson, "UTF-8")}")
            ?: return@withContext null
        val trackInfo = JSONObject(stripJsonp(response))
            .optJSONObject("songinfo")
            ?.optJSONObject("data")
            ?.optJSONObject("track_info")

        trackInfo?.let {
            return@withContext runCatching {
                parseSongJsonObject(it)
            }.getOrNull()
        }

        return@withContext searchSongs(songMid, limit = 5).firstOrNull { song ->
            song.displayRemoteId.equals(songMid, ignoreCase = true)
        }
    }

    private fun parseSongJsonObject(item: JSONObject): LocalSong {
        val songMid = item.optString("songmid").ifBlank {
            item.optString("mid")
        }
        val songName = item.optString("songname").ifBlank {
            item.optString("name")
        }
        val singers = item.optJSONArray("singer")
        val artist = buildList {
            if (singers != null) {
                for (index in 0 until singers.length()) {
                    singers.optJSONObject(index)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.joinToString(" / ").ifBlank { "Unknown" }

        val albumMid = item.optString("albummid").ifBlank {
            item.optJSONObject("album")?.optString("mid").orEmpty()
        }
        val artUrl = when {
            albumMid.isBlank() -> ""
            else -> "https://y.qq.com/music/photo_new/T002R300x300M000$albumMid.jpg"
        }

        return LocalSong(
            id = songMid.hashCode().toLong(),
            title = songName,
            artist = artist,
            albumId = 0L,
            uri = "https://y.qq.com/n/ryqq/songDetail/$songMid".toUri(),
            albumArtUri = artUrl.toUri(),
            lastModified = System.currentTimeMillis(),
            remoteSource = RemoteSongSource.QQ_MUSIC,
            remoteId = songMid
        )
    }

    private fun parseSearchSong(
        item: JSONObject,
        keyword: String,
        mode: SongSearchMode
    ): ParsedSongSearchItem {
        val songMid = item.firstString("songmid", "mid", "song_mid", "songmid", "id")
        val songName = item.firstString("songname", "name", "title")
        require(songName.isNotBlank())

        val artist = buildList {
            for (key in arrayOf("singer", "singers", "artist")) {
                val singers = item.optJSONArray(key)
                if (singers != null) {
                    for (index in 0 until singers.length()) {
                        val singer = singers.opt(index)
                        val name = when (singer) {
                            is JSONObject -> singer.firstString("name", "title")
                            is String -> singer
                            else -> ""
                        }
                        if (name.isNotBlank()) add(name)
                    }
                } else {
                    val singer = item.optJSONObject(key)?.firstString("name")
                        ?: item.firstString(key)
                    if (singer.isNotBlank()) add(singer)
                }
                if (isNotEmpty()) break
            }
        }.joinToString(" / ").ifBlank { "Unknown" }

        val album = item.optJSONObject("album") ?: item.optJSONObject("al")
        val albumMid = item.firstString("albummid", "album_mid")
            .ifBlank { album?.firstString("mid", "albummid").orEmpty() }
        val albumArtUrl = item.firstString("albumPic", "album_pic", "picUrl", "coverUrl")
            .ifBlank {
                album?.firstString("picUrl", "coverUrl", "imageUrl").orEmpty().ifBlank {
                    if (albumMid.isBlank()) "" else "https://y.qq.com/music/photo_new/T002R300x300M000$albumMid.jpg"
                }
            }
        val lyricSnippet = if (mode == SongSearchMode.LYRIC) {
            findLyricText(item)?.let { LyricSnippetUtils.extractSnippet(it, keyword) }
        } else {
            null
        }
        val stableId = songMid.ifBlank { songName }

        return ParsedSongSearchItem(
            id = item.firstString("songid", "id").toLongOrNull() ?: stableId.hashCode().toLong(),
            title = songName,
            artist = artist,
            albumArtUrl = albumArtUrl,
            songUrl = "https://y.qq.com/n/ryqq/songDetail/$stableId",
            remoteSource = RemoteSongSource.QQ_MUSIC,
            remoteId = stableId,
            lyricSnippet = lyricSnippet
        )
    }

    private fun findLyricText(value: Any?, depth: Int = 0): String? {
        if (depth > 5) return null
        when (value) {
            is String -> return value.takeIf(String::isNotBlank)
            is JSONObject -> {
                for (key in arrayOf("content", "lyric", "lyrics", "txt", "highlight", "snippet")) {
                    val candidate = findLyricText(value.opt(key), depth + 1)
                    if (!candidate.isNullOrBlank()) return candidate
                }
                for (key in arrayOf("song", "data", "body", "search_result", "result", "track_info")) {
                    val candidate = findLyricText(value.opt(key), depth + 1)
                    if (!candidate.isNullOrBlank()) return candidate
                }
            }
            is JSONArray -> {
                for (index in 0 until value.length()) {
                    val candidate = findLyricText(value.opt(index), depth + 1)
                    if (!candidate.isNullOrBlank()) return candidate
                }
            }
        }
        return null
    }

    private fun JSONObject.firstString(vararg keys: String): String {
        return keys.firstNotNullOfOrNull { key ->
            val value = opt(key)
            when (value) {
                is String -> value.takeIf(String::isNotBlank)
                is Number -> value.toString()
                else -> null
            }
        }.orEmpty()
    }

    private fun stripJsonp(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return trimmed
        }
        val openBracketIndex = trimmed.indexOf('(')
        val closeBracketIndex = trimmed.lastIndexOf(')')
        return if (openBracketIndex in 1..<closeBracketIndex) {
            trimmed.substring(openBracketIndex + 1, closeBracketIndex)
        } else {
            trimmed
        }
    }

    private suspend fun request(urlString: String, body: String? = null): String? =
        suspendCancellableCoroutine { continuation ->
            val activeConnection = AtomicReference<HttpURLConnection?>(null)
            continuation.invokeOnCancellation { activeConnection.getAndSet(null)?.disconnect() }
            Dispatchers.IO.dispatch(continuation.context, Runnable {
                if (!continuation.isActive) return@Runnable
                var openedConnection: HttpURLConnection? = null
                try {
                    openedConnection = URL(urlString).openConnection() as HttpURLConnection
                    activeConnection.set(openedConnection)
                    if (!continuation.isActive) {
                        openedConnection.disconnect()
                        return@Runnable
                    }
                    openedConnection.requestMethod = if (body == null) "GET" else "POST"
                    openedConnection.connectTimeout = 5000
                    openedConnection.readTimeout = 5000
                    openedConnection.setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                    )
                    openedConnection.setRequestProperty("Referer", "https://y.qq.com/")
                    openedConnection.setRequestProperty("Origin", "https://y.qq.com")
                    if (body != null) {
                        openedConnection.doOutput = true
                        openedConnection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        openedConnection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
                    }

                    val response = if (openedConnection.responseCode == 200) {
                        openedConnection.inputStream.bufferedReader().use { it.readText() }
                    } else {
                        null
                    }
                    if (continuation.isActive) continuation.resume(response)
                } catch (exception: Exception) {
                    if (continuation.isActive) {
                        exception.printStackTrace()
                        continuation.resume(null)
                    }
                } finally {
                    if (openedConnection != null) {
                        activeConnection.compareAndSet(openedConnection, null)
                        openedConnection.disconnect()
                    }
                }
            })
        }
}
