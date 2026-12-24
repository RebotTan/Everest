package io.github.marckuku.listentime.ui

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Only public routing metadata is saved. Login inputs and challenges never belong in keys. */
@Serializable
internal sealed interface AppRoute : NavKey {
    @Serializable data object Home : AppRoute
    @Serializable data object Search : AppRoute
    @Serializable data class AllAlbums(val categoryId: Int = 0) : AppRoute
    @Serializable data class CategoryAlbums(val groupId: Int, val groupTitle: String, val channelId: Int? = null, val channelTitle: String? = null) : AppRoute
    @Serializable data class HotRanking(val pageId: Int) : AppRoute
    @Serializable data class AlbumPage(val albumId: String) : AppRoute {
        val contentKey: String get() = "album:$albumId"
    }
    @Serializable data class AnchorPage(val id: String, val resolveFromAlbum: Boolean = false) : AppRoute {
        val contentKey: String get() = "anchor:${if (resolveFromAlbum) "album" else "uid"}:$id"
    }
    /** 最近播放, opened from 继续听 in 听过. */
    @Serializable data object Recent : AppRoute
    /** 资料库搜索: episodes and albums in 听过. */
    @Serializable data object LibrarySearch : AppRoute
    /** One 听书 collection of 听过; [section] is a `LibrarySection` name. */
    @Serializable data class LibraryPage(val section: String) : AppRoute
    @Serializable data object Player : AppRoute
    /** 下载, opened from 通用 settings. */
    @Serializable data object Downloads : AppRoute
    /** 智能服务, opened from 通用 settings. */
    @Serializable data object AiSettings : AppRoute
    /** 外观, opened from 通用 settings. */
    @Serializable data object Appearance : AppRoute
    @Serializable data object ListenSettings : AppRoute
    @Serializable data object SpeechGlossaries : AppRoute
    /** 备份与恢复, opened from 应用 settings. */
    @Serializable data object Backup : AppRoute
    /** 关于, opened from 应用 settings: the version, updates and licences. */
    @Serializable data object About : AppRoute
    /** 开源许可, opened from 关于; [license] is a `License` name, absent for the list itself. */
    @Serializable data class Licenses(val license: String? = null) : AppRoute
    @Serializable data object Accounts : AppRoute
    @Serializable data object PhoneLogin : AppRoute
    @Serializable data class ImportLogin(val recoveryIdentity: String? = null) : AppRoute
}
