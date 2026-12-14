package dev.glass.launcher

import android.content.Context
import android.text.Html
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.net.HttpURLConnection
import java.net.URL

/** Where the daily digest comes from: the page itself, there is no API. */
const val NEWS_URL = "https://summarize.rootxploit.io.vn/"

/**
 * The digest is written once a day at 07:00 Vietnam time; the launcher fetches it once a day after
 * 07:30. If the new edition is late (the page still shows yesterday's), it tries again every
 * [RETRY_MS] until it arrives.
 */
private val PUBLISH_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
private val PUBLISH_TIME: LocalTime = LocalTime.of(7, 30)
private const val RETRY_MS = 30 * 60 * 1000L
private val DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** The latest 07:30 in Vietnam at or before now. */
private fun lastPublish(): ZonedDateTime {
    val now = ZonedDateTime.now(PUBLISH_ZONE)
    val today = now.with(PUBLISH_TIME).withSecond(0).withNano(0)
    return if (now.isBefore(today)) today.minusDays(1) else today
}
private const val MAX_PAGE_BYTES = 4 * 1024 * 1024

class NewsItem(
    val url: String,
    val title: String,
    val source: String,
    val time: String,
    val snippet: String,
    val image: String?,
)

class NewsSection(val id: String, val name: String, val summary: String, val items: List<NewsItem>)

class NewsEdition(
    /** "Thứ Hai, 14/12/2026" */
    val date: String,
    /** "07:01" */
    val time: String,
    val total: Int,
    /** Only sections with articles. */
    val sections: List<NewsSection>,
)

/**
 * Loads the digest page, reads its sections and articles out of the markup, and keeps the last
 * good copy on disk so the screen opens at once and still works offline. Saved articles live in
 * preferences, independent of any edition.
 */
class NewsRepository(private val context: Context) {
    val edition = mutableStateOf<NewsEdition?>(null)
    val loading = mutableStateOf(false)
    val failed = mutableStateOf(false)
    val saved = mutableStateOf<List<NewsItem>>(emptyList())

    private val cache = File(context.filesDir, "news.html")
    private val prefs = context.getSharedPreferences("news", Context.MODE_PRIVATE)
    private var fetchedAt = 0L
    private var loadedCache = false

    init {
        saved.value = prefs.getString("saved", null).orEmpty().split('\n').mapNotNull(::decodeSaved)
    }

    /** Shows the cached edition at once, then fetches a new one if a new day's is due (or [force]). */
    suspend fun refresh(force: Boolean = false) {
        if (!loadedCache) {
            loadedCache = true
            if (cache.exists()) {
                fetchedAt = cache.lastModified()
                withContext(Dispatchers.IO) { runCatching { parseEdition(cache.readText()) }.getOrNull() }
                    ?.let { edition.value = it }
            }
        }
        if (loading.value) return
        if (!force && !due()) return
        loading.value = true
        try {
            val html = withContext(Dispatchers.IO) { download(NEWS_URL) }
            val parsed = withContext(Dispatchers.Default) { parseEdition(html) }
            // A sign-in page or a changed layout reads as no sections: keep the last good copy.
            if (parsed.sections.isEmpty()) error("no sections")
            edition.value = parsed
            withContext(Dispatchers.IO) { cache.writeText(html) }
            fetchedAt = System.currentTimeMillis()
            failed.value = false
        } catch (e: Exception) {
            failed.value = true
        } finally {
            loading.value = false
        }
    }

    /**
     * A new edition is due when nothing was fetched since the last 07:30, or when the one fetched
     * after it is still the previous day's (published late) and the last try was a while ago.
     */
    private fun due(): Boolean {
        val e = edition.value ?: return true
        val publish = lastPublish()
        if (fetchedAt < publish.toInstant().toEpochMilli()) return true
        val current = e.date.contains(publish.format(DAY))
        return !current && System.currentTimeMillis() - fetchedAt > RETRY_MS
    }

    /** How long until [refresh] could find something new: the next 07:30, or the next retry. */
    fun untilNextCheck(): Long {
        val next = lastPublish().plusDays(1).toInstant().toEpochMilli() - System.currentTimeMillis()
        return next.coerceIn(60_000L, RETRY_MS)
    }

    fun isSaved(item: NewsItem) = saved.value.any { it.url == item.url }

    fun toggleSaved(item: NewsItem) {
        saved.value = if (isSaved(item)) saved.value.filter { it.url != item.url } else listOf(item) + saved.value
        prefs.edit().putString("saved", saved.value.joinToString("\n", transform = ::encodeSaved)).apply()
    }

    private fun encodeSaved(i: NewsItem) =
        listOf(i.url, i.title, i.source, i.time, i.image.orEmpty()).joinToString(SEP) { it.replace('\n', ' ') }

    private fun decodeSaved(line: String): NewsItem? {
        val f = line.split(SEP)
        if (f.size < 5 || f[0].isBlank()) return null
        return NewsItem(f[0], f[1], f[2], f[3], "", f[4].ifBlank { null })
    }

    private companion object {
        const val SEP = "\u001f"
    }
}

private fun download(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "GlassLauncher")
        if (c.responseCode != 200) error("HTTP ${c.responseCode}")
        val bytes = c.inputStream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_PAGE_BYTES) error("page too large")
            }
            out.toByteArray()
        }
        return String(bytes, Charsets.UTF_8)
    } finally {
        c.disconnect()
    }
}

private val DOTALL = setOf(RegexOption.DOT_MATCHES_ALL)
private val SECTION = Regex("""<section id="([^"]+)"><h2>(.*?)</h2>(.*?)</section>""", DOTALL)
private val SUMMARY = Regex("""<div class="ai-label">.*?</div>\s*<p>(.*?)</p>""", DOTALL)
private val ITEM = Regex("""<li id="[^"]+">(.*?)</li>""", DOTALL)
private val TITLE = Regex("""<a class="title" href="([^"]+)"[^>]*>(.*?)</a>""", DOTALL)
private val IMAGE = Regex("""<img src="([^"]+)"""")
private val META = Regex("""class="num">[^<]*</span>\s*([^<]*?)\s*<button""", DOTALL)
private val SNIP = Regex("""<p class="snip">(.*?)</p>""", DOTALL)
private val DATE = Regex("""<div class="date"><span>(.*?)</span>""", DOTALL)
private val TOTAL = Regex("""(\d+)\s*bài mới""")
private val TAGS = Regex("<[^>]+>")
private val SPACES = Regex("\\s+")

/** Tags out, entities decoded, whitespace collapsed. */
private fun text(html: String): String =
    Html.fromHtml(html.replace(TAGS, " "), Html.FROM_HTML_MODE_LEGACY).toString().replace(SPACES, " ").trim()

private fun attr(value: String): String = Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString().trim()

fun parseEdition(html: String): NewsEdition {
    val stamp = DATE.find(html)?.groupValues?.get(1)?.let(::text).orEmpty()
    // "Thứ Hai, 14/12/2026 07:01": the last word is the time.
    val cut = stamp.lastIndexOf(' ')
    val time = if (cut > 0 && stamp.substring(cut + 1).contains(':')) stamp.substring(cut + 1) else ""
    val date = if (time.isNotEmpty()) stamp.substring(0, cut) else stamp
    val sections = SECTION.findAll(html).mapNotNull { m ->
        val (id, name, body) = m.destructured
        val items = ITEM.findAll(body).mapNotNull { li ->
            val b = li.groupValues[1]
            val t = TITLE.find(b) ?: return@mapNotNull null
            val meta = META.find(b)?.groupValues?.get(1)?.let(::text).orEmpty()
            val dot = meta.lastIndexOf(" · ")
            NewsItem(
                url = attr(t.groupValues[1]),
                title = text(t.groupValues[2]),
                source = if (dot > 0) meta.substring(0, dot) else meta,
                time = if (dot > 0) meta.substring(dot + 3) else "",
                snippet = SNIP.find(b)?.groupValues?.get(1)?.let(::text).orEmpty(),
                image = IMAGE.find(b)?.groupValues?.get(1)?.let(::attr)?.let(::secureUrl),
            )
        }.toList()
        if (items.isEmpty()) null
        else NewsSection(id, text(name), SUMMARY.find(body)?.groupValues?.get(1)?.let(::text).orEmpty(), items)
    }.toList()
    return NewsEdition(date, time, TOTAL.find(html)?.groupValues?.get(1)?.toIntOrNull() ?: sections.sumOf { it.items.size }, sections)
}

/** Plain http is blocked by Android; most image hosts serve the same file over https. */
private fun secureUrl(u: String): String = when {
    u.startsWith("//") -> "https:$u"
    u.startsWith("http://") -> "https://" + u.removePrefix("http://")
    else -> u
}
