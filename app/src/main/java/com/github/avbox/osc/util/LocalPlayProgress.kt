package com.github.avbox.osc.util

import org.json.JSONObject

/**
 * 本地视频播放进度：按文件路径记录最近一次播放位置，用于下次续播。
 *
 * 单独存在 KV 里，不掺和在线剧集的历史记录（那边按 source|id 组织，还要配合剧集列表）。
 * 只在「真的播过一段」时才记，快到片尾的位置不续播，避免一进去就跳结尾。
 */
object LocalPlayProgress {

    private const val MAX_ENTRIES = 300

    /** 少于这个时长不记录，避免刚点开就被记住 */
    private const val MIN_RESUME_MS = 15_000L

    /** 距离结尾不足这个时长视为看完，不再续播 */
    private const val NEAR_END_SLACK_MS = 10_000L

    fun load(path: String): Long {
        if (path.isEmpty()) return 0L
        val map = readAll()
        val item = map.optJSONObject(path) ?: return 0L
        val pos = item.optLong("p", 0L)
        val dur = item.optLong("d", 0L)
        if (pos <= MIN_RESUME_MS) return 0L
        if (dur > 0 && pos >= dur - NEAR_END_SLACK_MS) return 0L
        return pos
    }

    fun save(path: String, positionMs: Long, durationMs: Long) {
        if (path.isEmpty() || positionMs <= 0) return
        try {
            val map = readAll()
            val item = JSONObject()
            item.put("p", positionMs)
            item.put("d", if (durationMs > 0) durationMs else 0L)
            item.put("t", System.currentTimeMillis())
            map.put(path, item)
            trim(map)
            KV.put(KVKeys.LOCAL_PLAY_PROGRESS, map.toString())
        } catch (th: Throwable) {
            AppLog.e("LocalPlayProgress", "save failed", th)
        }
    }

    fun clear(path: String) {
        if (path.isEmpty()) return
        try {
            val map = readAll()
            if (!map.has(path)) return
            map.remove(path)
            KV.put(KVKeys.LOCAL_PLAY_PROGRESS, map.toString())
        } catch (th: Throwable) {
            AppLog.e("LocalPlayProgress", "clear failed", th)
        }
    }

    private fun readAll(): JSONObject {
        return try {
            val raw = KV.get(KVKeys.LOCAL_PLAY_PROGRESS, "")
            if (raw.isNullOrEmpty()) JSONObject() else JSONObject(raw)
        } catch (th: Throwable) {
            JSONObject()
        }
    }

    /** 超出上限时按最后播放时间淘汰最旧的，防止 KV 无限长 */
    private fun trim(map: JSONObject) {
        if (map.length() <= MAX_ENTRIES) return
        val keys = map.keys().asSequence().toList()
            .sortedBy { map.optJSONObject(it)?.optLong("t", 0L) ?: 0L }
        val excess = keys.size - MAX_ENTRIES
        for (i in 0 until excess) {
            map.remove(keys[i])
        }
    }
}
