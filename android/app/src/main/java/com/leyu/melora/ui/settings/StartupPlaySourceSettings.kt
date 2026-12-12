package com.leyu.melora.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.leyu.melora.playback.MeloraSettings
import com.leyu.melora.playback.PlatformSource
import com.leyu.melora.playback.StartupPlaySource
import com.leyu.melora.playback.UserLibrary
import com.leyu.melora.playback.sdk.BoardItem
import com.leyu.melora.playback.sdk.OnlineCache
import com.leyu.melora.playback.sdk.OnlinePlaylist
import com.leyu.melora.playback.sdk.OnlineRepository
import com.leyu.melora.ui.common.runCatchingCancellable
import com.leyu.melora.ui.theme.MeloraAppearance

internal enum class StartupSourcePage { Root, Playlists, Boards }

/** 播放设置里的「启动播放来源」行：显示当前选择，开关关闭时置灰禁用。 */
@Composable
internal fun StartupPlaySourceSettingRow(enabled: Boolean, onClick: () -> Unit) {
    val source by MeloraSettings.startupPlaySource.collectAsStateWithLifecycle()
    val playlists by UserLibrary.playlists.collectAsStateWithLifecycle()
    val favoritePlaylists by UserLibrary.favoritePlaylists.collectAsStateWithLifecycle()
    val invalid = startupSourceInvalid(source, playlists, favoritePlaylists)
    StartupSourceRow(
        title = "启动播放来源",
        subtitle = if (invalid) "${source.displayName}（已失效，将回退上次播放）" else source.displayName,
        selected = false,
        chevron = true,
        enabled = enabled,
        onClick = onClick,
    )
}

/** 指定歌单已被删除/取消收藏时视为失效，启动回退上次播放，设置页给出提示。 */
internal fun startupSourceInvalid(
    source: StartupPlaySource,
    playlists: List<UserLibrary.UserPlaylist>,
    favoritePlaylists: List<OnlinePlaylist>,
): Boolean = when (source.kind) {
    StartupPlaySource.Kind.UserPlaylist -> playlists.none { it.id == source.id }
    StartupPlaySource.Kind.FavoritePlaylist ->
        favoritePlaylists.none { it.source == source.source && it.id == source.id }
    else -> false
}

/**
 * 启动播放来源选择页：根页选固定来源或进入歌单/排行榜二级页，
 * 选中任意来源后保存并返回播放设置。
 */
@Composable
internal fun StartupPlaySourceSelector(
    page: StartupSourcePage,
    onPageChange: (StartupSourcePage) -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    when (page) {
        StartupSourcePage.Root -> StartupSourceRootPage(onPageChange, onBack, onDone)
        StartupSourcePage.Playlists -> StartupSourcePlaylistsPage(
            onBack = { onPageChange(StartupSourcePage.Root) },
            onDone = onDone,
        )
        StartupSourcePage.Boards -> StartupSourceBoardsPage(
            onBack = { onPageChange(StartupSourcePage.Root) },
            onDone = onDone,
        )
    }
}

@Composable
private fun StartupSourceRootPage(
    onPageChange: (StartupSourcePage) -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val source by MeloraSettings.startupPlaySource.collectAsStateWithLifecycle()
    val favorites by UserLibrary.favorites.collectAsStateWithLifecycle()
    val playlists by UserLibrary.playlists.collectAsStateWithLifecycle()
    val favoritePlaylists by UserLibrary.favoritePlaylists.collectAsStateWithLifecycle()
    val invalid = startupSourceInvalid(source, playlists, favoritePlaylists)

    fun select(value: StartupPlaySource) {
        MeloraSettings.updateStartupPlaySource(value)
        onDone()
    }

    SettingsSubPageScaffold(title = "启动播放来源", onBack = onBack) {
        item { SectionCaption("每次启动自动播放") }
        item {
            SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                StartupSourceRow(
                    title = "上次播放",
                    subtitle = "恢复上次退出时的队列",
                    selected = source.kind == StartupPlaySource.Kind.Last,
                ) { select(StartupPlaySource()) }
                SettingsDivider(Modifier.padding(horizontal = 14.dp))
                StartupSourceRow(
                    title = "我的喜欢",
                    subtitle = "${favorites.size} 首",
                    selected = source.kind == StartupPlaySource.Kind.Favorites,
                ) { select(StartupPlaySource(StartupPlaySource.Kind.Favorites)) }
                SettingsDivider(Modifier.padding(horizontal = 14.dp))
                StartupSourceRow(
                    title = "每日推荐",
                    subtitle = "按你的收藏口味每日精选",
                    selected = source.kind == StartupPlaySource.Kind.Daily,
                ) { select(StartupPlaySource(StartupPlaySource.Kind.Daily)) }
                SettingsDivider(Modifier.padding(horizontal = 14.dp))
                StartupSourceRow(
                    title = "猜你喜欢",
                    subtitle = "根据你最近听过的音乐推荐",
                    selected = source.kind == StartupPlaySource.Kind.Guess,
                ) { select(StartupPlaySource(StartupPlaySource.Kind.Guess)) }
            }
        }
        item {
            SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                StartupSourceRow(
                    title = "我的歌单",
                    subtitle = when (source.kind) {
                        StartupPlaySource.Kind.UserPlaylist,
                        StartupPlaySource.Kind.FavoritePlaylist ->
                            if (invalid) "${source.displayName}（已失效）" else source.displayName
                        else -> "自创歌单与收藏歌单"
                    },
                    selected = source.kind == StartupPlaySource.Kind.UserPlaylist ||
                        source.kind == StartupPlaySource.Kind.FavoritePlaylist,
                    chevron = true,
                ) { onPageChange(StartupSourcePage.Playlists) }
                SettingsDivider(Modifier.padding(horizontal = 14.dp))
                StartupSourceRow(
                    title = "排行榜",
                    subtitle = if (source.kind == StartupPlaySource.Kind.Board) {
                        val platform = PlatformSource.musicPlatform(source.source)?.boardLabel
                        listOfNotNull(platform, source.displayName).joinToString(" · ")
                    } else {
                        "选平台和榜单，如 TOP500、飙升榜"
                    },
                    selected = source.kind == StartupPlaySource.Kind.Board,
                    chevron = true,
                ) { onPageChange(StartupSourcePage.Boards) }
            }
        }
        if (invalid) {
            item {
                Text(
                    "当前选择的歌单已不存在，启动时将回退到上次播放；重新选择后恢复指定来源。",
                    fontSize = 12.sp,
                    color = SettingsTextSub,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun StartupSourcePlaylistsPage(onBack: () -> Unit, onDone: () -> Unit) {
    val source by MeloraSettings.startupPlaySource.collectAsStateWithLifecycle()
    val playlists by UserLibrary.playlists.collectAsStateWithLifecycle()
    val favoritePlaylists by UserLibrary.favoritePlaylists.collectAsStateWithLifecycle()
    val collected = remember(favoritePlaylists) { favoritePlaylists.filterNot { it.isBookAlbum } }

    fun select(value: StartupPlaySource) {
        MeloraSettings.updateStartupPlaySource(value)
        onDone()
    }

    SettingsSubPageScaffold(title = "我的歌单", onBack = onBack) {
        item { SectionCaption("自创歌单") }
        if (playlists.isEmpty()) {
            item { StartupSourceEmptyText("还没有自创歌单") }
        } else {
            item {
                SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    playlists.forEachIndexed { index, playlist ->
                        if (index > 0) SettingsDivider(Modifier.padding(horizontal = 14.dp))
                        StartupSourceRow(
                            title = playlist.name,
                            subtitle = "${playlist.songs.size} 首",
                            img = playlist.songs.firstOrNull()?.img,
                            selected = source.kind == StartupPlaySource.Kind.UserPlaylist &&
                                source.id == playlist.id,
                        ) {
                            select(
                                StartupPlaySource(
                                    kind = StartupPlaySource.Kind.UserPlaylist,
                                    id = playlist.id,
                                    name = playlist.name,
                                    img = playlist.songs.firstOrNull()?.img,
                                ),
                            )
                        }
                    }
                }
            }
        }
        item { SectionCaption("收藏歌单") }
        if (collected.isEmpty()) {
            item { StartupSourceEmptyText("还没有收藏歌单") }
        } else {
            item {
                SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    collected.forEachIndexed { index, playlist ->
                        if (index > 0) SettingsDivider(Modifier.padding(horizontal = 14.dp))
                        val platform = PlatformSource.musicPlatform(playlist.source)?.boardLabel
                        StartupSourceRow(
                            title = playlist.name,
                            subtitle = listOfNotNull(
                                platform,
                                playlist.total.takeIf { it > 0 }?.let { "$it 首" },
                            ).joinToString(" · ").ifBlank { null },
                            img = playlist.img,
                            selected = source.kind == StartupPlaySource.Kind.FavoritePlaylist &&
                                source.source == playlist.source && source.id == playlist.id,
                        ) {
                            select(
                                StartupPlaySource(
                                    kind = StartupPlaySource.Kind.FavoritePlaylist,
                                    id = playlist.id,
                                    source = playlist.source,
                                    name = playlist.name,
                                    img = playlist.img,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartupSourceBoardsPage(onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val source by MeloraSettings.startupPlaySource.collectAsStateWithLifecycle()
    val leaderboardPlatform by MeloraSettings.leaderboardPlatform.collectAsStateWithLifecycle()
    var platformId by rememberSaveable {
        mutableStateOf(
            source.source.takeIf { source.kind == StartupPlaySource.Kind.Board }
                ?: leaderboardPlatform,
        )
    }
    val platform = PlatformSource.musicPlatform(platformId) ?: PlatformSource.Kuwo
    var boards by remember(platform.id) {
        mutableStateOf(OnlineCache.peek<List<BoardItem>>("boards.${platform.id}").orEmpty())
    }
    var loading by remember(platform.id) { mutableStateOf(boards.isEmpty()) }
    var error by remember(platform.id) { mutableStateOf<String?>(null) }
    var retryKey by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(platform.id, retryKey) {
        // 与排行榜页一致：15 分钟内缓存直接用，过期才重新拉取。
        val fresh = OnlineCache.get<List<BoardItem>>(
            "boards.${platform.id}", OnlineCache.CATALOG_TTL_MS,
        )
        if (fresh != null && retryKey == 0) {
            boards = fresh
            loading = false
            return@LaunchedEffect
        }
        if (boards.isEmpty()) loading = true
        error = null
        runCatchingCancellable { OnlineRepository.boards(context, platform.id) }
            .onSuccess { boards = it }
            .onFailure { if (boards.isEmpty()) error = it.message ?: "榜单加载失败" }
        loading = false
    }

    val musicBoards = remember(boards, platform.id) {
        boards.filterNot { it.isBookChart(platform.id) }
    }

    SettingsSubPageScaffold(title = "排行榜", onBack = onBack) {
        item { SectionCaption("平台") }
        item {
            SettingsCard {
                SettingsChoiceRow(
                    options = PlatformSource.boardOrder.map { it.id to it.boardLabel },
                    selected = platform.id,
                    onSelect = { platformId = it },
                )
            }
        }
        item { SectionCaption("${platform.boardLabel}榜单") }
        when {
            loading && musicBoards.isEmpty() -> item { StartupSourceEmptyText("正在加载榜单…") }
            error != null && musicBoards.isEmpty() -> item {
                Column(Modifier.padding(horizontal = 6.dp)) {
                    Text(error!!, fontSize = 13.sp, color = SettingsTextSub)
                    Text(
                        "重试",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = SettingsBrandBlue,
                        modifier = Modifier
                            .clickable(role = Role.Button) { retryKey++ }
                            .padding(vertical = 8.dp),
                    )
                }
            }
            musicBoards.isEmpty() -> item { StartupSourceEmptyText("该平台暂无榜单") }
            else -> item {
                SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    musicBoards.forEachIndexed { index, board ->
                        if (index > 0) SettingsDivider(Modifier.padding(horizontal = 14.dp))
                        StartupSourceRow(
                            title = board.name,
                            subtitle = null,
                            img = board.img,
                            selected = source.kind == StartupPlaySource.Kind.Board &&
                                source.source == platform.id && source.id == board.bangid,
                        ) {
                            MeloraSettings.updateStartupPlaySource(
                                StartupPlaySource(
                                    kind = StartupPlaySource.Kind.Board,
                                    id = board.bangid,
                                    source = platform.id,
                                    name = board.name,
                                    img = board.img,
                                ),
                            )
                            onDone()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartupSourceEmptyText(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        color = SettingsTextSub,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
    )
}

@Composable
private fun StartupSourceRow(
    title: String,
    subtitle: String?,
    img: String? = null,
    selected: Boolean,
    chevron: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (img != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MeloraAppearance.softFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.MusicNote,
                    contentDescription = null,
                    tint = SettingsTextSub,
                    modifier = Modifier.size(18.dp),
                )
                AsyncImage(
                    model = img,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(40.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = SettingsTextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    color = SettingsTextSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (selected) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = "已选择",
                tint = SettingsBrandBlue,
                modifier = Modifier.size(20.dp),
            )
        }
        if (chevron) {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = SettingsTextSub,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
