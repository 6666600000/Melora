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

/**
 * 播放设置里的「启动播放来源」行：随机关闭时显示固定选择，
 * 随机开启时变为勾选池入口，显示已勾选个数；自动播放关闭时置灰禁用。
 */
@Composable
internal fun StartupPlaySourceSettingRow(enabled: Boolean, randomPool: Boolean, onClick: () -> Unit) {
    val source by MeloraSettings.startupPlaySource.collectAsStateWithLifecycle()
    val pool by MeloraSettings.startupRandomPool.collectAsStateWithLifecycle()
    val playlists by UserLibrary.playlists.collectAsStateWithLifecycle()
    val favoritePlaylists by UserLibrary.favoritePlaylists.collectAsStateWithLifecycle()
    val invalid = startupSourceInvalid(source, playlists, favoritePlaylists)
    StartupSourceRow(
        title = "启动播放来源",
        subtitle = when {
            randomPool -> "已选 ${pool.size} 个 · 每次随机抽一个"
            invalid -> "${source.displayName}（已失效，将回退上次播放）"
            else -> source.displayName
        },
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
 * 启动播放来源选择页：固定模式选中任意来源后保存并返回播放设置；
 * 随机模式为勾选池，点选切换勾选状态并停留在当前页，池子至少保留 1 个。
 */
@Composable
internal fun StartupPlaySourceSelector(
    page: StartupSourcePage,
    randomPool: Boolean,
    onPageChange: (StartupSourcePage) -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    when (page) {
        StartupSourcePage.Root -> StartupSourceRootPage(randomPool, onPageChange, onBack, onDone)
        StartupSourcePage.Playlists -> StartupSourcePlaylistsPage(
            randomPool = randomPool,
            onBack = { onPageChange(StartupSourcePage.Root) },
            onDone = onDone,
        )
        StartupSourcePage.Boards -> StartupSourceBoardsPage(
            randomPool = randomPool,
            onBack = { onPageChange(StartupSourcePage.Root) },
            onDone = onDone,
        )
    }
}

/** 随机池勾选状态：返回是否刚被拒绝（取消最后一个）与切换函数。 */
@Composable
private fun rememberStartupPoolToggle(): Pair<Boolean, (StartupPlaySource) -> Unit> {
    var refused by rememberSaveable { mutableStateOf(false) }
    val toggle: (StartupPlaySource) -> Unit = { value ->
        refused = !MeloraSettings.toggleStartupRandomPool(value)
    }
    return refused to toggle
}

@Composable
private fun StartupPoolHint(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = SettingsTextSub,
        modifier = Modifier.padding(horizontal = 6.dp),
    )
}

@Composable
private fun StartupSourceRootPage(
    randomPool: Boolean,
    onPageChange: (StartupSourcePage) -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val source by MeloraSettings.startupPlaySource.collectAsStateWithLifecycle()
    val pool by MeloraSettings.startupRandomPool.collectAsStateWithLifecycle()
    val favorites by UserLibrary.favorites.collectAsStateWithLifecycle()
    val playlists by UserLibrary.playlists.collectAsStateWithLifecycle()
    val favoritePlaylists by UserLibrary.favoritePlaylists.collectAsStateWithLifecycle()
    val invalid = startupSourceInvalid(source, playlists, favoritePlaylists)
    val invalidInPool = pool.count { startupSourceInvalid(it, playlists, favoritePlaylists) }
    val (toggleRefused, togglePool) = rememberStartupPoolToggle()

    fun pick(value: StartupPlaySource) {
        if (randomPool) {
            togglePool(value)
        } else {
            MeloraSettings.updateStartupPlaySource(value)
            onDone()
        }
    }

    fun isSelected(value: StartupPlaySource): Boolean =
        if (randomPool) pool.any { it.poolKey == value.poolKey } else source.kind == value.kind

    val playlistPoolCount = pool.count {
        it.kind == StartupPlaySource.Kind.UserPlaylist ||
            it.kind == StartupPlaySource.Kind.FavoritePlaylist
    }
    val boardPoolCount = pool.count { it.kind == StartupPlaySource.Kind.Board }

    SettingsSubPageScaffold(title = if (randomPool) "随机启动来源" else "启动播放来源", onBack = onBack) {
        item {
            SectionCaption(
                if (randomPool) "勾选后每次启动随机抽一个，不与上次重复" else "每次启动自动播放",
            )
        }
        item {
            SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                StartupSourceRow(
                    title = "上次播放",
                    subtitle = "恢复上次退出时的队列",
                    selected = isSelected(StartupPlaySource()),
                ) { pick(StartupPlaySource()) }
                SettingsDivider(Modifier.padding(horizontal = 14.dp))
                StartupSourceRow(
                    title = "我的喜欢",
                    subtitle = "${favorites.size} 首",
                    selected = isSelected(StartupPlaySource(StartupPlaySource.Kind.Favorites)),
                ) { pick(StartupPlaySource(StartupPlaySource.Kind.Favorites)) }
                SettingsDivider(Modifier.padding(horizontal = 14.dp))
                StartupSourceRow(
                    title = "每日推荐",
                    subtitle = "按你的收藏口味每日精选",
                    selected = isSelected(StartupPlaySource(StartupPlaySource.Kind.Daily)),
                ) { pick(StartupPlaySource(StartupPlaySource.Kind.Daily)) }
                SettingsDivider(Modifier.padding(horizontal = 14.dp))
                StartupSourceRow(
                    title = "猜你喜欢",
                    subtitle = "根据你最近听过的音乐推荐",
                    selected = isSelected(StartupPlaySource(StartupPlaySource.Kind.Guess)),
                ) { pick(StartupPlaySource(StartupPlaySource.Kind.Guess)) }
            }
        }
        item {
            SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                StartupSourceRow(
                    title = "我的歌单",
                    subtitle = when {
                        randomPool ->
                            if (playlistPoolCount > 0) "已选 $playlistPoolCount 个" else "自创歌单与收藏歌单"
                        source.kind == StartupPlaySource.Kind.UserPlaylist ||
                            source.kind == StartupPlaySource.Kind.FavoritePlaylist ->
                            if (invalid) "${source.displayName}（已失效）" else source.displayName
                        else -> "自创歌单与收藏歌单"
                    },
                    selected = if (randomPool) {
                        playlistPoolCount > 0
                    } else {
                        source.kind == StartupPlaySource.Kind.UserPlaylist ||
                            source.kind == StartupPlaySource.Kind.FavoritePlaylist
                    },
                    chevron = true,
                ) { onPageChange(StartupSourcePage.Playlists) }
                SettingsDivider(Modifier.padding(horizontal = 14.dp))
                StartupSourceRow(
                    title = "排行榜",
                    subtitle = when {
                        randomPool ->
                            if (boardPoolCount > 0) "已选 $boardPoolCount 个" else "选平台和榜单，如 TOP500、飙升榜"
                        source.kind == StartupPlaySource.Kind.Board -> {
                            val platform = PlatformSource.musicPlatform(source.source)?.boardLabel
                            listOfNotNull(platform, source.displayName).joinToString(" · ")
                        }
                        else -> "选平台和榜单，如 TOP500、飙升榜"
                    },
                    selected = if (randomPool) {
                        boardPoolCount > 0
                    } else {
                        source.kind == StartupPlaySource.Kind.Board
                    },
                    chevron = true,
                ) { onPageChange(StartupSourcePage.Boards) }
            }
        }
        if (randomPool && toggleRefused) {
            item { StartupPoolHint("至少保留一个来源，取消勾选前先勾选其他来源。") }
        }
        if (randomPool && invalidInPool > 0) {
            item {
                StartupPoolHint("勾选中有 $invalidInPool 个已失效（歌单被删或取消收藏），启动抽取时会自动跳过。")
            }
        }
        if (!randomPool && invalid) {
            item {
                StartupPoolHint("当前选择的歌单已不存在，启动时将回退到上次播放；重新选择后恢复指定来源。")
            }
        }
    }
}

@Composable
private fun StartupSourcePlaylistsPage(randomPool: Boolean, onBack: () -> Unit, onDone: () -> Unit) {
    val source by MeloraSettings.startupPlaySource.collectAsStateWithLifecycle()
    val pool by MeloraSettings.startupRandomPool.collectAsStateWithLifecycle()
    val playlists by UserLibrary.playlists.collectAsStateWithLifecycle()
    val favoritePlaylists by UserLibrary.favoritePlaylists.collectAsStateWithLifecycle()
    val collected = remember(favoritePlaylists) { favoritePlaylists.filterNot { it.isBookAlbum } }
    val (toggleRefused, togglePool) = rememberStartupPoolToggle()
    // 池中已失效的歌单（被删/取消收藏）单独列出，可取消勾选，启动抽取时自动跳过。
    val invalidInPool = if (randomPool) {
        pool.filter { startupSourceInvalid(it, playlists, favoritePlaylists) }
    } else {
        emptyList()
    }

    fun pick(value: StartupPlaySource) {
        if (randomPool) {
            togglePool(value)
        } else {
            MeloraSettings.updateStartupPlaySource(value)
            onDone()
        }
    }

    fun isSelected(value: StartupPlaySource): Boolean =
        if (randomPool) {
            pool.any { it.poolKey == value.poolKey }
        } else {
            source.kind == value.kind && source.source == value.source && source.id == value.id
        }

    SettingsSubPageScaffold(title = "我的歌单", onBack = onBack) {
        if (randomPool) {
            item { SectionCaption("勾选后加入随机池，可多选") }
        }
        item { SectionCaption("自创歌单") }
        if (playlists.isEmpty()) {
            item { StartupSourceEmptyText("还没有自创歌单") }
        } else {
            item {
                SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    playlists.forEachIndexed { index, playlist ->
                        if (index > 0) SettingsDivider(Modifier.padding(horizontal = 14.dp))
                        val value = StartupPlaySource(
                            kind = StartupPlaySource.Kind.UserPlaylist,
                            id = playlist.id,
                            name = playlist.name,
                            img = playlist.songs.firstOrNull()?.img,
                        )
                        StartupSourceRow(
                            title = playlist.name,
                            subtitle = "${playlist.songs.size} 首",
                            img = value.img,
                            selected = isSelected(value),
                        ) { pick(value) }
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
                        val value = StartupPlaySource(
                            kind = StartupPlaySource.Kind.FavoritePlaylist,
                            id = playlist.id,
                            source = playlist.source,
                            name = playlist.name,
                            img = playlist.img,
                        )
                        StartupSourceRow(
                            title = playlist.name,
                            subtitle = listOfNotNull(
                                platform,
                                playlist.total.takeIf { it > 0 }?.let { "$it 首" },
                            ).joinToString(" · ").ifBlank { null },
                            img = playlist.img,
                            selected = isSelected(value),
                        ) { pick(value) }
                    }
                }
            }
        }
        if (invalidInPool.isNotEmpty()) {
            item { SectionCaption("已失效") }
            item {
                SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    invalidInPool.forEachIndexed { index, value ->
                        if (index > 0) SettingsDivider(Modifier.padding(horizontal = 14.dp))
                        StartupSourceRow(
                            title = value.displayName,
                            subtitle = "已失效，启动抽取时自动跳过",
                            img = value.img,
                            selected = true,
                        ) { pick(value) }
                    }
                }
            }
        }
        if (randomPool && toggleRefused) {
            item { StartupPoolHint("至少保留一个来源，取消勾选前先勾选其他来源。") }
        }
    }
}

@Composable
private fun StartupSourceBoardsPage(randomPool: Boolean, onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val source by MeloraSettings.startupPlaySource.collectAsStateWithLifecycle()
    val pool by MeloraSettings.startupRandomPool.collectAsStateWithLifecycle()
    val leaderboardPlatform by MeloraSettings.leaderboardPlatform.collectAsStateWithLifecycle()
    val (toggleRefused, togglePool) = rememberStartupPoolToggle()
    var platformId by rememberSaveable {
        mutableStateOf(
            when {
                randomPool -> pool.firstOrNull { it.kind == StartupPlaySource.Kind.Board }?.source
                source.kind == StartupPlaySource.Kind.Board -> source.source
                else -> null
            } ?: leaderboardPlatform,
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
    // 榜单列表加载成功后，池中该平台已不存在的榜单视为失效，可取消勾选。
    val invalidInPool = if (randomPool && !loading && error == null && boards.isNotEmpty()) {
        pool.filter {
            it.kind == StartupPlaySource.Kind.Board && it.source == platform.id &&
                musicBoards.none { board -> board.bangid == it.id }
        }
    } else {
        emptyList()
    }

    fun pick(value: StartupPlaySource) {
        if (randomPool) {
            togglePool(value)
        } else {
            MeloraSettings.updateStartupPlaySource(value)
            onDone()
        }
    }

    fun isSelected(value: StartupPlaySource): Boolean =
        if (randomPool) {
            pool.any { it.poolKey == value.poolKey }
        } else {
            source.kind == StartupPlaySource.Kind.Board &&
                source.source == value.source && source.id == value.id
        }

    SettingsSubPageScaffold(title = "排行榜", onBack = onBack) {
        if (randomPool) {
            item { SectionCaption("勾选后加入随机池，可跨平台多选") }
        }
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
                        val value = StartupPlaySource(
                            kind = StartupPlaySource.Kind.Board,
                            id = board.bangid,
                            source = platform.id,
                            name = board.name,
                            img = board.img,
                        )
                        StartupSourceRow(
                            title = board.name,
                            subtitle = null,
                            img = board.img,
                            selected = isSelected(value),
                        ) { pick(value) }
                    }
                }
            }
        }
        if (invalidInPool.isNotEmpty()) {
            item { SectionCaption("已失效") }
            item {
                SettingsCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    invalidInPool.forEachIndexed { index, value ->
                        if (index > 0) SettingsDivider(Modifier.padding(horizontal = 14.dp))
                        StartupSourceRow(
                            title = value.displayName,
                            subtitle = "已失效，启动抽取时自动跳过",
                            img = value.img,
                            selected = true,
                        ) { pick(value) }
                    }
                }
            }
        }
        if (randomPool && toggleRefused) {
            item { StartupPoolHint("至少保留一个来源，取消勾选前先勾选其他来源。") }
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
