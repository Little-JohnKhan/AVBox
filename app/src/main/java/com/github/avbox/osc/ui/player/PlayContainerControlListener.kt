package com.github.avbox.osc.ui.player

import android.text.TextUtils
import com.github.avbox.osc.api.ApiConfig
import com.github.avbox.osc.bean.ParseBean
import com.github.avbox.osc.data.WatchProgressStore
import com.github.avbox.osc.player.controller.VodControlListener
import com.github.avbox.osc.player.state.DanmuSettingSheetState
import com.github.avbox.osc.util.DanmuSettingsState
import com.github.avbox.osc.util.AppLog
import org.json.JSONObject
import java.util.HashMap

class PlayContainerControlListener(private val container: PlayContainer) : VodControlListener {

    override fun showDanmuSetting() {
        if (!container.isAttached()) return
        container.playerController.getUiState().openDanmuSettingSheet(
            DanmuSettingSheetState(
                onOpenSearch = { container.openDanmuSearchSheet() },
                onReset = {
                    DanmuSettingsState.reset()
                    container.applyDanmuSettings(false)
                },
                onSettingsApplied = { forColor -> container.applyDanmuSettings(forColor) },
            ),
        )
    }

    /**
     * 长按弹幕按钮 = 切换「设置页那个持久开关」，并立即生效。
     *
     * 原来是纯临时的（重进播放就恢复），和设置页那个开关是两套状态，
     * 用户得跑进设置页才能真关掉。这里直接落到 DanmuSettingsState 上。
     */
    override fun toggleDanmu(): Boolean {
        val danmu = container.danmuLoadController ?: return false
        val next = !DanmuSettingsState.config.open
        DanmuSettingsState.open = next
        if (next) {
            danmu.reloadForPlayback()
            // reloadForPlayback 只置 pendingPrepare，不会自己起播：
            // 必须再调一次 startIfReady，否则要等用户拖动进度条才会显示弹幕
            danmu.startIfReady()
            return true
        }
        danmu.close()
        return false
    }

    override fun showEpisodes() {
        container.pageHostRef?.showEpisodeSheet()
    }

    override fun searchDanmuUi(longClick: Boolean) {
        val vod = container.scheduler.vod()
        val series = if (vod == null) {
            null
        } else {
            container.scheduler.currentSeries(vod.playFlag, vod.playIndex)
        }
        ApiConfig.get().searchDanmuUi(
            vod?.name ?: "",
            series?.name ?: "",
            longClick,
        )
    }

    override fun playNext(rmProgress: Boolean) {
        val preProgressKey = container.scheduler.progressKey()
        val preOwner = container.scheduler.progressOwner()
        container.playNext(rmProgress)
        if (rmProgress && preProgressKey != null) {
            WatchProgressStore.clear(preOwner ?: "", preProgressKey, discard = true)
        }
    }

    override fun playPre() {
        container.playPrevious()
    }

    override fun changeParse(pb: ParseBean) {
        container.scheduler.requestParse(pb)
    }

    override fun updatePlayerCfg(
        suppressAutoSwitch: Boolean,
        suppressDecodeFallback: Boolean,
        mutate: (JSONObject) -> Unit,
    ) {
        container.scheduler.updatePlayerCfg(mutate, suppressAutoSwitch, suppressDecodeFallback)
    }

    override fun replay(replay: Boolean) {
        container.reviveEngineIfReleased()
        container.scheduler.prepareUserReplay()
        if (replay) {
            container.playViaScheduler(true)
        } else {
            container.replayCurrentAddress()
        }
    }

    override fun onNearEndProgress(positionMs: Long, durationMs: Long) {
        container.scheduler.onNearEndProgress(positionMs, durationMs)
    }

    override fun closeSubtitles() {
        container.closeSubtitles()
    }

    override fun selectSubtitle() {
        try {
            container.selectMySubtitle()
        } catch (e: Exception) {
            AppLog.e("PlayContainer", e)
        }
    }

    override fun selectAudioTrack() {
        container.selectMyAudioTrack()
    }

    override fun selectVideoTrack() {
        container.selectMyVideoTrack()
    }

    override fun prepared() {
        container.initSubtitleView()
        container.kernelView?.prepared()
        container.startDanmuIfReady()
        // 慢线路（解析/换源超过 resetSpeed 的重试窗口）会导致记忆倍速没应用上，
        // 每次都重新按 cfg 应用一遍，保证按钮显示与实际速度一致
        container.playerController?.resetSpeed()
    }

    override fun startPlayUrl(url: String, headers: HashMap<String, String>?) {
        if (!TextUtils.isEmpty(container.scheduler.m3u8SourceUrl()) &&
            !container.scheduler.isM3u8ProxyUrl(url)
        ) {
            container.scheduler.clearM3u8ProxyUrl()
        }
        container.scheduler.goPlayUrl(url, headers)
    }

    override fun onM3u8ProxyUrl(proxyUrl: String, sourceUrl: String) {
        container.scheduler.onM3u8ProxyResolved(proxyUrl, sourceUrl)
    }

    override fun clickCast() {
        container.showCastDialog()
    }
}
