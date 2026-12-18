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

object NeteaseApi {
    private const val SEARCH_API = "https://music.163.com/api/cloudsearch/pc"
    private const val SONG_DETAIL_API = "https://music.163.com/api/song/detail"
    private const val PODCAST_DETAIL_API = "https://music.163.com/api/dj/program/detail"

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

        val encodedKeyword = URLEncoder.encode(keyword, "UTF-8")
        val urlString = "$SEARCH_API?s=$encodedKeyword&type=${searchTypeFor(mode)}&offset=0&limit=$limit"
        val response = request(urlString, method = "POST") ?: return@withContext emptyList()
        return@withContext parseSearchResponse(response, keyword, mode).map(ParsedSongSearchItem::toSearchResult)
    }

    internal fun searchTypeFor(mode: SongSearchMode): Int = when (mode) {
        SongSearchMode.SONG -> 1
        SongSearchMode.LYRIC -> 1006
    }

    internal fun parseSearchResponse(
        response: String,
        keyword: String,
        mode: SongSearchMode
    ): List<ParsedSongSearchItem> {
        val jsonObject = runCatching { JSONObject(response) }.getOrNull() ?: return emptyList()
        if (jsonObject.optInt("code") != 200) return emptyList()

        val result = jsonObject.optJSONObject("result") ?: return emptyList()
        val songs = result.optJSONArray("songs") ?: result.optJSONArray("song") ?: return emptyList()
        return buildList {
            for (index in 0 until songs.length()) {
                runCatching {
                    parseSearchSong(songs.getJSONObject(index), keyword, mode)
                }.getOrNull()?.let(::add)
            }
        }
    }

    internal suspend fun getLyrics(id: String): List<String> = withContext(Dispatchers.IO) {
        val encodedId = URLEncoder.encode(id, "UTF-8")
        val url = "https://music.163.com/api/song/lyric?id=$encodedId&lv=-1&tv=-1&kv=-1"
        request(url)?.let(::parseLyrics).orEmpty()
    }

    internal fun parseLyrics(response: String): List<String> {
        val json = JSONObject(response)
        if (json.optInt("code") != 200) return emptyList()
        return listOf("lrc", "tlyric").mapNotNull { key ->
            (json.optJSONObject(key)?.opt("lyric") as? String)?.takeIf(String::isNotBlank)
        }.distinct()
    }

    suspend fun getSongDetail(id: String): LocalSong? = withContext(Dispatchers.IO) {
        val urlString = "$SONG_DETAIL_API?id=$id&ids=[$id]"
        val response = request(urlString) ?: return@withContext null
        val jsonObj = JSONObject(response)

        if (jsonObj.optInt("code") != 200) {
            return@withContext null
        }

        val songs = jsonObj.optJSONArray("songs") ?: return@withContext null
        if (songs.length() == 0) {
            return@withContext null
        }

        return@withContext runCatching {
            parseSongJsonObject(songs.getJSONObject(0))
        }.getOrNull()
    }

    suspend fun getPodcastDetail(id: String): LocalSong? = withContext(Dispatchers.IO) {
        val response = request("$PODCAST_DETAIL_API?id=$id") ?: return@withContext null
        val jsonObj = JSONObject(response)

        if (jsonObj.optInt("code") != 200) {
            return@withContext null
        }

        val program = jsonObj.optJSONObject("program") ?: return@withContext null
        val mainSong = program.optJSONObject("mainSong")
        val title = mainSong?.optString("name").orEmpty().ifBlank {
            program.optString("name", "")
        }
        if (title.isBlank()) {
            return@withContext null
        }

        val artist = buildPodcastArtist(program, mainSong)
        val coverUrl = normalizeImageUrl(
            program.optString("coverUrl").ifBlank {
                mainSong?.optJSONObject("album")?.optString("picUrl", "").orEmpty()
            }
        )

        return@withContext LocalSong(
            id = id.toLongOrNull() ?: id.hashCode().toLong(),
            title = title,
            artist = artist,
            albumId = 0L,
            uri = "https://music.163.com/#/program?id=$id".toUri(),
            albumArtUri = coverUrl.toUri(),
            lastModified = System.currentTimeMillis(),
            remoteSource = RemoteSongSource.NETEASE_PODCAST,
            remoteId = id
        )
    }

    private fun buildPodcastArtist(program: JSONObject, mainSong: JSONObject?): String {
        val artists = mainSong?.optJSONArray("artists")
        if (artists != null && artists.length() > 0) {
            val names = buildList {
                for (index in 0 until artists.length()) {
                    artists.optJSONObject(index)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
            if (names.isNotEmpty()) {
                return names.joinToString(" / ")
            }
        }

        val radioName = program.optJSONObject("radio")?.optString("name").orEmpty()
        if (radioName.isNotBlank()) {
            return radioName
        }

        val djName = program.optJSONObject("dj")?.optString("nickname").orEmpty()
        return djName.ifBlank { "Unknown" }
    }

    private fun parseSongJsonObject(item: JSONObject): LocalSong {
        val id = item.getLong("id")
        val name = item.getString("name")

        val artistName = when {
            item.has("ar") -> item.optJSONArray("ar")?.optJSONObject(0)?.optString("name").orEmpty()
            item.has("artists") -> item.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
            else -> ""
        }.ifBlank { "Unknown" }

        val picUrl = normalizeImageUrl(
            when {
                item.has("al") -> item.optJSONObject("al")?.optString("picUrl", "").orEmpty()
                item.has("album") -> item.optJSONObject("album")?.optString("picUrl", "").orEmpty()
                else -> ""
            }
        )

        return LocalSong(
            id = id,
            title = name,
            artist = artistName,
            albumId = 0,
            uri = "http://music.163.com/song/media/outer/url?id=$id.mp3".toUri(),
            albumArtUri = picUrl.toUri(),
            lastModified = System.currentTimeMillis(),
            remoteSource = RemoteSongSource.NETEASE,
            remoteId = id.toString()
        )
    }

    private fun parseSearchSong(
        item: JSONObject,
        keyword: String,
        mode: SongSearchMode
    ): ParsedSongSearchItem {
        val song = item.firstObject("song", "songInfo", "track") ?: item
        val remoteId = song.firstString("id", "songId", "song_id")
            .ifBlank { item.firstString("id", "songId", "song_id") }
        val id = remoteId.toLongOrNull() ?: remoteId.hashCode().toLong()
        val title = song.firstString("name", "title", "songname")
            .ifBlank { item.firstString("name", "title", "songname") }
        require(title.isNotBlank())

        val artist = firstArtistName(song).ifBlank { firstArtistName(item) }.ifBlank { "Unknown" }
        val albumArtUrl = firstImageUrl(song).ifBlank { firstImageUrl(item) }
        val lyricSnippet = if (mode == SongSearchMode.LYRIC) {
            findLyricText(item)?.let { LyricSnippetUtils.extractSnippet(it, keyword) }
        } else {
            null
        }

        return ParsedSongSearchItem(
            id = id,
            title = title,
            artist = artist,
            albumArtUrl = normalizeImageUrl(albumArtUrl),
            songUrl = "http://music.163.com/song/media/outer/url?id=$remoteId.mp3",
            remoteSource = RemoteSongSource.NETEASE,
            remoteId = remoteId.ifBlank { id.toString() },
            lyricSnippet = lyricSnippet
        )
    }

    private fun firstArtistName(item: JSONObject): String {
        for (key in arrayOf("ar", "artists", "artist", "singer")) {
            val value = item.opt(key)
            when (value) {
                is JSONArray -> {
                    val names = buildList {
                        for (index in 0 until value.length()) {
                            val artist = value.opt(index)
                            val name = when (artist) {
                                is JSONObject -> artist.firstString("name", "artistName")
                                is String -> artist
                                else -> ""
                            }
                            if (name.isNotBlank()) add(name)
                        }
                    }
                    if (names.isNotEmpty()) return names.joinToString(" / ")
                }
                is JSONObject -> value.firstString("name", "artistName").takeIf(String::isNotBlank)?.let { return it }
                is String -> value.takeIf(String::isNotBlank)?.let { return it }
            }
        }
        return ""
    }

    private fun firstImageUrl(item: JSONObject): String {
        val album = item.optJSONObject("al") ?: item.optJSONObject("album")
        return album?.firstString("picUrl", "blurPicUrl", "img1v1Url", "cover")
            ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: item.firstString("picUrl", "coverUrl", "imageUrl")
                .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                .orEmpty()
    }

    private fun findLyricText(value: Any?, depth: Int = 0): String? {
        if (depth > 5) return null
        when (value) {
            is String -> return value.takeIf(String::isNotBlank)
            is JSONObject -> {
                for (key in arrayOf("lyrics", "lyric", "content", "txt", "highlight", "snippet")) {
                    val candidate = findLyricText(value.opt(key), depth + 1)
                    if (!candidate.isNullOrBlank()) return candidate
                }
                for (key in arrayOf("song", "songInfo", "track", "data", "result")) {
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

    private fun JSONObject.firstObject(vararg keys: String): JSONObject? =
        keys.firstNotNullOfOrNull { key -> optJSONObject(key) }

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

    private fun normalizeImageUrl(url: String): String {
        return when {
            url.startsWith("http://") -> url.replace("http://", "https://")
            else -> url
        }
    }

    private suspend fun request(urlString: String, method: String = "GET"): String? =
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
                    openedConnection.requestMethod = method
                    openedConnection.connectTimeout = 5000
                    openedConnection.readTimeout = 5000
                    openedConnection.setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                    )
                    openedConnection.setRequestProperty("Referer", "https://music.163.com/")
                    openedConnection.setRequestProperty("Cookie", "os=pc")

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
