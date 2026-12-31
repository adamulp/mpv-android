package `is`.xyz.mpv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class StreamBookmark(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val uri: String,
    val pinned: Boolean = false,
    val pinOrder: Int = 0
)

data class M3uImportResult(
    val added: Int,
    val skipped: Int
)

object BookmarkStore {
    private const val PREFS = "mpv_bookmarks"
    private const val KEY = "items"

    fun load(context: Context): MutableList<StreamBookmark> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val items = MutableList(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            StreamBookmark(
                id = o.getString("id"),
                name = o.getString("name"),
                uri = o.getString("uri"),
                pinned = o.optBoolean("pinned", false),
                pinOrder = o.optInt("pinOrder", i)
            )
        }
        return ordered(items)
    }

    fun ordered(items: List<StreamBookmark>): MutableList<StreamBookmark> {
		val pinned = items.filter { it.pinned }.sortedBy { it.name.lowercase() }
		val unpinned = items.filter { !it.pinned }.sortedBy { it.name.lowercase() }
		return (pinned + unpinned).toMutableList()
	}

    fun save(context: Context, list: List<StreamBookmark>) {
        val normalized = ordered(list)
        val arr = JSONArray()
        normalized.forEach { b ->
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("name", b.name)
                put("uri", b.uri)
                put("pinned", b.pinned)
                put("pinOrder", b.pinOrder)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    fun add(context: Context, name: String, uri: String, pinned: Boolean) {
        val list = load(context)
        val nextPinOrder = if (pinned) (list.filter { it.pinned }.maxOfOrNull { it.pinOrder } ?: -1) + 1 else 0
        list.add(StreamBookmark(name = name, uri = uri, pinned = pinned, pinOrder = nextPinOrder))
        save(context, list)
    }

    fun update(context: Context, updated: StreamBookmark) {
        val list = load(context)
        val idx = list.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            val wasPinned = list[idx].pinned
            val pinOrder = when {
                updated.pinned && !wasPinned -> (list.filter { it.pinned }.maxOfOrNull { it.pinOrder } ?: -1) + 1
                updated.pinned -> list[idx].pinOrder
                else -> 0
            }
            list[idx] = updated.copy(pinOrder = pinOrder)
            save(context, list)
        }
    }

    fun togglePin(context: Context, id: String) {
        val list = load(context)
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val cur = list[idx]
            val nowPinned = !cur.pinned
            val nextOrder = if (nowPinned) (list.filter { it.pinned }.maxOfOrNull { it.pinOrder } ?: -1) + 1 else 0
            list[idx] = cur.copy(pinned = nowPinned, pinOrder = nextOrder)
            save(context, list)
        }
    }

    fun reorderPinned(context: Context, orderedPinnedIds: List<String>) {
        val list = load(context)
        val orderMap = orderedPinnedIds.withIndex().associate { it.value to it.index }
        val updated = list.map { b ->
            if (b.pinned && orderMap.containsKey(b.id)) {
                b.copy(pinOrder = orderMap.getValue(b.id))
            } else {
                b
            }
        }
        save(context, updated)
    }

    fun delete(context: Context, id: String) {
        val list = load(context)
        list.removeAll { it.id == id }
        save(context, list)
    }

    fun toM3u(bookmarks: List<StreamBookmark>): String = buildString {
        appendLine("#EXTM3U")
        for (b in bookmarks) {
            val safeName = b.name.replace("\r", " ").replace("\n", " ").replace(",", " ").trim()
            appendLine("#EXTINF:-1,$safeName")
            appendLine(b.uri.trim())
        }
    }

    fun importM3u(context: Context, content: String): M3uImportResult {
        val existing = load(context)
        val seenUris = existing.map { it.uri.trim() }.toHashSet()
        var pendingName: String? = null
        var added = 0
        var skipped = 0

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val commaIdx = line.indexOf(',')
                pendingName = if (commaIdx >= 0 && commaIdx + 1 < line.length) {
                    line.substring(commaIdx + 1).trim()
                } else {
                    null
                }
                continue
            }
            if (line.startsWith("#")) continue

            if (seenUris.contains(line)) {
                skipped++
            } else {
                val title = pendingName?.takeIf { it.isNotEmpty() }
                    ?: line.substringAfterLast('/').substringBefore('?').ifEmpty { line }
                existing.add(StreamBookmark(name = title, uri = line, pinned = false, pinOrder = 0))
                seenUris.add(line)
                added++
            }
            pendingName = null
        }

        if (added > 0) {
            save(context, existing)
        }
        return M3uImportResult(added = added, skipped = skipped)
    }
}
