package com.smartisan.music.ui.playlist

import androidx.compose.foundation.background

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.smartisan.music.R
import com.smartisan.music.data.playlist.UserPlaylistDetail
import com.smartisan.music.playback.LocalAudioLibrary
import com.smartisan.music.ui.components.*
import com.smartisan.music.ui.components.DetailCapsuleAction
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconButton
import com.smartisan.music.ui.components.DetailIconGlyph
import com.smartisan.music.ui.components.DetailMoreMenu
import com.smartisan.music.ui.components.LightStatusBarIcons
import com.smartisan.music.ui.components.SheetPlayAllRow
import com.smartisan.music.ui.components.formatTotalDuration
import com.smartisan.music.ui.library.LibraryBlank
import com.smartisan.music.ui.library.SmartisanMediaArtwork
import com.smartisan.music.ui.library.LibraryDivider
import com.smartisan.music.ui.library.LibraryFooter
import com.smartisan.music.ui.library.libraryListEntrance
import com.smartisan.music.ui.online.LocateCurrentFab
import com.smartisan.music.ui.online.locateToListIndex
import com.smartisan.music.ui.library.rememberLibraryListEntrance
import com.smartisan.music.ui.songs.SmartisanPlayingTitle
import com.smartisan.music.ui.songs.SongPlaybackState
import com.smartisan.music.ui.songs.qualityBadge
import com.smartisan.music.ui.songs.rememberSongPlaybackState
import kotlin.math.roundToInt

@Composable
internal fun PlaylistDetailPage(
    active: Boolean,
    playlist: UserPlaylistDetail?,
    title: String,
    tracks: List<MediaItem>,
    libraryLoading: Boolean,
    editMode: Boolean,
    selectedTrackIds: Set<String>,
    browser: Player?,
    onShuffle: () -> Unit,
    onDeletePlaylist: () -> Unit,
    onEditModeChange: (Boolean) -> Unit,
    onAddOrRemoveClick: () -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onReorderTracks: (List<String>) -> Unit,
    onTrackSelectionChange: (String, Boolean) -> Unit,
    onTrackClick: (MediaItem, Int) -> Unit,
    onTrackMoreClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onPlayAll: () -> Unit = {},
) {
    if (active && !editMode) LightStatusBarIcons()
    val listState = rememberLazyListState()
    val playback = rememberSongPlaybackState(browser)
    val locateScope = rememberCoroutineScope()
    var flashMediaId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(flashMediaId) {
        if (flashMediaId != null) {
            kotlinx.coroutines.delay(1600L)
            flashMediaId = null
        }
    }
    var preview by remember(tracks) { mutableStateOf(tracks) }
    val dragState = rememberSmartisanListDragState(tracks)
    val latestTracks by rememberUpdatedState(tracks)
    val latestReorder by rememberUpdatedState(onReorderTracks)
    val density = LocalDensity.current
    val config = LocalViewConfiguration.current
    val handle = rememberSmartisanDrawablePainter(R.drawable.btn_drag_selector)
    val shadowTopPainter = rememberSmartisanDrawablePainter(R.drawable.shadow_top)
    val shadowBottomPainter = rememberSmartisanDrawablePainter(R.drawable.shadow_bottom)
    val shadowTop = shadowTopPainter.intrinsicSize.height.roundToInt()
    val shadowBottom = shadowBottomPainter.intrinsicSize.height.roundToInt()
    val rightMargin =
        with(density) { dimensionResource(R.dimen.listview_items_margin_right).roundToPx() }
    val rowHeight = with(density) { dimensionResource(R.dimen.listview_item_height).roundToPx() }
    val checkboxLeft = with(density) { dimensionResource(R.dimen.check_box_margin_left).toPx() }
    val checkboxWidth =
        rememberSmartisanDrawablePainter(R.drawable.check_box_selector).intrinsicSize.width
    val entrance =
        rememberLibraryListEntrance(tracks, active) { listState.layoutInfo.visibleItemsInfo.size }
    DisposableEffect(active, editMode, dragState) {
        onDispose { dragState.reset() }
    }
    Column(
        modifier
            .fillMaxSize()
            .background(LocalMusicColors.current.pageBackground)
    ) {
        if (active) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (true)
                    Box(
                        Modifier.fillMaxSize().pointerInput(
                            tracks,
                            editMode,
                            rowHeight,
                            shadowTop,
                            shadowBottom,
                            rightMargin,
                        ) {
                            awaitEachGesture {
                                val down =
                                    awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial,
                                    )
                                if (dragState.settling) {
                                    down.consume()
                                    return@awaitEachGesture
                                }
                                if (!editMode) return@awaitEachGesture
                                val item =
                                    listState.layoutInfo.visibleItemsInfo.firstOrNull {
                                        down.position.y >= it.offset &&
                                            down.position.y < it.offset + it.size &&
                                            it.index - PlaylistDetailHeaderItems in preview.indices
                                    } ?: return@awaitEachGesture
                                if (
                                    !smartisanDragHandleHit(
                                        down.position,
                                        size.width,
                                        item.offset,
                                        rowHeight,
                                        handle.intrinsicSize,
                                        rightMargin,
                                        config.touchSlop,
                                    )
                                )
                                    return@awaitEachGesture
                                if (
                                    !dragState.start(
                                        item.index - PlaylistDetailHeaderItems,
                                        item.offset,
                                        rowHeight,
                                        down.position.y,
                                        shadowTop,
                                    )
                                )
                                    return@awaitEachGesture
                                down.consume()
                                var released = false
                                fun update(y: Float) {
                                    dragState.move(
                                        y,
                                        size.height,
                                        shadowTop,
                                        shadowBottom,
                                        config.touchSlop,
                                    ) { pointerY ->
                                        smartisanDragTargetAt(
                                            pointerY,
                                            listState.layoutInfo.visibleItemsInfo
                                                .filter {
                                                    it.index - PlaylistDetailHeaderItems in
                                                        preview.indices
                                                }
                                                .map {
                                                    SmartisanDragRowBounds(
                                                        it.index - PlaylistDetailHeaderItems,
                                                        it.offset,
                                                        it.size,
                                                    )
                                                },
                                            preview.indices,
                                            size.height,
                                        )
                                    }
                                }
                                try {
                                    while (true) {
                                        val change =
                                            awaitPointerEvent(PointerEventPass.Initial)
                                                .changes
                                                .firstOrNull { it.id == down.id } ?: break
                                        if (change.isConsumed) break
                                        update(change.position.y)
                                        change.consume()
                                        if (!change.pressed) {
                                            released = true
                                            break
                                        }
                                    }
                                } finally {
                                    dragState.settle(
                                        released,
                                        shadowTop,
                                        rowTop = { target ->
                                            listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull {
                                                    it.index == target + PlaylistDetailHeaderItems
                                                }
                                                ?.offset
                                        },
                                        isCurrent = { latestTracks == tracks },
                                    ) { source, target ->
                                        preview =
                                            preview.toMutableList().apply {
                                                add(target, removeAt(source))
                                            }
                                        latestReorder(preview.map { it.mediaId })
                                    }
                                }
                            }
                        }
                    ) {
                        LazyColumn(
                            state = listState,
                            userScrollEnabled = dragState.drag == null && !dragState.settling,
                            modifier =
                                Modifier.fillMaxSize()
                                    .smartisanSlideSelection(
                                        editMode && dragState.drag == null && !dragState.settling,
                                        itemAt = { point ->
                                            listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull {
                                                    point.y >= it.offset &&
                                                        point.y < it.offset + it.size
                                                }
                                                ?.index
                                                ?.minus(PlaylistDetailHeaderItems)
                                                ?.takeIf { it in preview.indices }
                                        },
                                        edgeItemAt = { top ->
                                            listState.layoutInfo.visibleItemsInfo
                                                .filter {
                                                    it.index - PlaylistDetailHeaderItems in
                                                        preview.indices
                                                }
                                                .let {
                                                    if (top) it.firstOrNull()?.index
                                                    else it.lastOrNull()?.index
                                                }
                                                ?.minus(PlaylistDetailHeaderItems)
                                        },
                                        keyAt = { preview.getOrNull(it)?.mediaId },
                                        selectedKeys = selectedTrackIds,
                                        onSelectionChange = onTrackSelectionChange,
                                        canStart = {
                                            it.x in
                                                (checkboxLeft - config.touchSlop)..(checkboxLeft +
                                                        checkboxWidth +
                                                        config.touchSlop)
                                        },
                                        scrollBy = { listState.scrollBy(it) },
                                    ),
                        ) {
                            item(key = "detail-header") {
                                LocalPlaylistImmersiveHeader(
                                    title = title,
                                    tracks = preview,
                                    editMode = editMode,
                                    onBack = onBack,
                                    onSearchClick = onSearchClick,
                                    onShuffle = onShuffle,
                                    onEdit = { onEditModeChange(true) },
                                    onAddSongs = onAddOrRemoveClick,
                                    onDeletePlaylist = onDeletePlaylist,
                                )
                            }
                            item(key = "detail-sheet") {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .offset(y = (-18).dp)
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = 20.dp,
                                                topEnd = 20.dp,
                                            ),
                                        )
                                        .background(LocalMusicColors.current.pageBackground)
                                        .padding(top = 18.dp),
                                ) {
                                    if (editMode) {
                                        PlaylistDetailHeader(
                                            preview.size,
                                            selectedTrackIds.size,
                                            editMode,
                                            onShuffle,
                                            onDeletePlaylist,
                                            { onEditModeChange(true) },
                                            onAddOrRemoveClick,
                                            onToggleAll,
                                        )
                                    } else {
                                        SheetPlayAllRow(
                                            title = stringResource(R.string.cd_play_all),
                                            meta = preview.size.toString() + "首" +
                                                formatTotalDuration(
                                                    preview.sumOf {
                                                        it.mediaMetadata.durationMs ?: 0L
                                                    },
                                                ).let {
                                                    if (it.isBlank()) "" else " · " + it
                                                },
                                            enabled = preview.isNotEmpty(),
                                            onPlayAll = onPlayAll,
                                        ) {
                                            DetailIconButton(
                                                DetailIcon.Edit,
                                                stringResource(R.string.s_edit_track_list),
                                                LocalMusicColors.current.textPrimary,
                                                onClick = { onEditModeChange(true) },
                                            )
                                            DetailIconButton(
                                                DetailIcon.Add,
                                                stringResource(R.string.add_track),
                                                LocalMusicColors.current.textPrimary,
                                                onClick = onAddOrRemoveClick,
                                            )
                                        }
                                    }
                                }
                            }
                            if (!libraryLoading && preview.isEmpty()) {
                                item(key = "detail-empty") {
                                    LibraryBlank(
                                        R.drawable.blank_song,
                                        stringResource(R.string.no_song),
                                        stringResource(R.string.addsong_playlist),
                                    )
                                }
                            }
                            itemsIndexed(preview, key = { index, item -> (item.mediaId).toString() + "-" + index }) { index, item
                                ->
                                val layer = rememberSmartisanDragLayer(dragState, index)
                                Column(
                                    Modifier.libraryListEntrance(entrance) {
                                            index - listState.firstVisibleItemIndex
                                        }
                                        .smartisanDragItem(dragState, index, rowHeight)
                                        .background(
                                            if (flashMediaId == item.mediaId) {
                                                LocalMusicColors.current.playingRed
                                                    .copy(alpha = 0.16f)
                                            } else {
                                                Color.Transparent
                                            },
                                        )
                                ) {
                                    PlaylistTrackRow(
                                        item,
                                        editMode,
                                        item.mediaId in selectedTrackIds,
                                        playback,
                                        { onTrackClick(item, index) },
                                        { onTrackMoreClick(item) },
                                        Modifier.smartisanDragRecording(layer),
                                    )
                                }
                            }
                            item(key = "footer") {
                                LibraryFooter(R.plurals.track_count, preview.size)
                                Spacer(Modifier.height(28.dp))
                            }
                        }
                        SmartisanDragOverlay(dragState, shadowTopPainter, shadowBottomPainter)
                        val currentLocalIndex = preview.indexOfFirst {
                            it.mediaId == playback.mediaId
                        }
                        LocateCurrentFab(
                            listState = listState,
                            targetListIndex = if (!editMode && currentLocalIndex >= 0) {
                                currentLocalIndex + PlaylistDetailHeaderItems
                            } else {
                                null
                            },
                            onLocate = {
                                val target = preview.indexOfFirst {
                                    it.mediaId == playback.mediaId
                                }
                                if (target >= 0) {
                                    locateScope.locateToListIndex(
                                        listState,
                                        target + PlaylistDetailHeaderItems,
                                    ) {
                                        flashMediaId = preview[target].mediaId
                                    }
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 18.dp, bottom = 70.dp),
                        )
                    }
                Image(
                    rememberSmartisanDrawablePainter(R.drawable.title_bar_shadow_standard),
                    null,
                    Modifier.fillMaxWidth().height(1.dp).align(Alignment.TopCenter),
                    contentScale = ContentScale.FillBounds,
                )
            }
        }
    }
}

@Composable
private fun PlaylistTrackRow(
    item: MediaItem,
    editMode: Boolean,
    checked: Boolean,
    playback: SongPlaybackState,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectSmartisanPressedAsState()
    val progress by
        animateFloatAsState(
            if (editMode) 1f else 0f,
            tween(200, easing = PlaylistEditEasing),
            label = "playlistTrackEdit",
        )
    val checkbox =
        rememberSmartisanDrawablePainter(R.drawable.check_box_selector, checked = checked)
    val handle = rememberSmartisanDrawablePainter(R.drawable.btn_drag_selector, pressed = pressed)
    val density = LocalDensity.current
    val checkboxWidth = with(density) { checkbox.intrinsicSize.width.toDp() }
    val handleWidth = with(density) { handle.intrinsicSize.width.toDp() }
    val checkLeft = dimensionResource(R.dimen.check_box_margin_left)
    val handleRight = dimensionResource(R.dimen.listview_items_margin_right)
    val locale = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier
                .fillMaxWidth()
                .height(dimensionResource(R.dimen.listview_item_height))
                .clipToBounds()
                .background(if (pressed) LocalMusicColors.current.surfaceRaised else LocalMusicColors.current.surfaceCard)
                .semantics { if (editMode) selected = checked }
                .clickable(
                    source,
                    null,
                    role = if (editMode) Role.Checkbox else Role.Button,
                    onClick = smartisanClick(onClick),
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width((checkboxWidth + checkLeft) * progress).fillMaxHeight()) {
                if (progress > 0f)
                    Image(
                        checkbox,
                        null,
                        Modifier.align(Alignment.CenterEnd).requiredWidth(checkboxWidth),
                    )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp)),
            ) {
                SmartisanMediaArtwork(
                    item,
                    with(density) { 48.dp.roundToPx() },
                    R.drawable.noalbumcover_120,
                    Modifier.fillMaxSize(),
                )
                if (!editMode && item.mediaId == playback.mediaId) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        DetailIconGlyph(DetailIcon.Play, Color.White, Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                CompositionLocalProvider(LocalLayoutDirection provides locale) {
                    val title =
                        item.mediaMetadata.displayTitle?.toString()
                            ?: item.mediaMetadata.title?.toString()
                            ?: stringResource(R.string.unknown_song_title)
                    SmartisanPlayingTitle(
                        title,
                        !editMode && item.mediaId == playback.mediaId,
                        playback.playing,
                        smartisanTextSize(R.dimen.text_size_large),
                        Modifier.fillMaxWidth(),
                        pressed = pressed,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        qualityBadge(item)?.let { badge ->
                            Image(
                                rememberSmartisanDrawablePainter(badge),
                                null,
                                Modifier.padding(
                                    top =
                                        dimensionResource(
                                            R.dimen.listview_item_line_two_paddingtop
                                        ),
                                    end = dimensionResource(R.dimen.album_song_index_margin_left),
                                ),
                            )
                        }
                        BasicText(
                            listOf(
                                item.mediaMetadata.artist?.toString()
                                    ?: item.mediaMetadata.subtitle?.toString(),
                                item.mediaMetadata.albumTitle?.toString(),
                            ).filter { !it.isNullOrBlank() }
                                .joinToString(" - ")
                                .ifBlank { stringResource(R.string.unknown_artist) },
                            Modifier.padding(
                                top = dimensionResource(R.dimen.listview_item_line_two_paddingtop)
                            ),
                            style =
                                TextStyle(
                                    color =
                                        smartisanPressedTextColor(
                                            LocalMusicColors.current.settingItemSummaryTextColor,
                                            pressed,
                                        ),
                                    fontSize = smartisanTextSize(R.dimen.text_size_micro),
                                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                                ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            val duration =
                item.mediaMetadata.durationMs
                    ?.takeIf { it > 0 }
                    ?.let { "%d:%02d".format(it / 60000L, it / 1000L % 60L) }
                    .orEmpty()
            BasicText(
                duration,
                Modifier.padding(dimensionResource(R.dimen.album_listview_item_margin_top))
                    .padding(start = dimensionResource(R.dimen.alum_line_width)),
                style =
                    TextStyle(
                        color =
                            smartisanPressedTextColor(
                                LocalMusicColors.current.settingItemSummaryTextColor,
                                pressed,
                            ),
                        fontSize = smartisanTextSize(R.dimen.text_size_micro),
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
            if (!editMode) {
                val moreSource = remember { MutableInteractionSource() }
                val morePressed by moreSource.collectSmartisanPressedAsState()
                Image(
                    rememberSmartisanDrawablePainter(
                        R.drawable.btn_more_selector,
                        pressed = pressed || morePressed,
                    ),
                    stringResource(R.string.tab_more),
                    Modifier.padding(end = handleRight)
                        .size(dimensionResource(R.dimen.listview_item_height))
                        .clickable(moreSource, null, onClick = smartisanClick(onMore)),
                    contentScale = ContentScale.None,
                )
            }
            Box(Modifier.width((handleWidth + handleRight) * progress).fillMaxHeight()) {
                if (progress > 0f)
                    Image(
                        handle,
                        null,
                        Modifier.align(Alignment.CenterStart).requiredWidth(handleWidth),
                    )
            }
        }
    }
}

@Composable
private fun PlaylistDetailHeader(
    count: Int,
    selected: Int,
    editing: Boolean,
    onShuffle: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onAddRemove: () -> Unit,
    onToggleAll: (Boolean) -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(48.dp).background(LocalMusicColors.current.surfaceCard)) {
        AnimatedVisibility(
            !editing,
            enter = fadeIn(tween(200, easing = PlaylistEditEasing)),
            exit = fadeOut(tween(140, easing = PlaylistEditEasing)),
        ) {
            Layout(
                content = {
                    PlaylistActionButton(
                        R.drawable.btn_shuffle2_selector,
                        R.string.s_random_play,
                        onShuffle,
                    )
                    PlaylistActionButton(
                        R.drawable.btn_deletelist2_selector,
                        R.string.s_remove_track_list,
                        onDelete,
                    )
                    PlaylistActionButton(
                        R.drawable.btn_editlist2_selector,
                        R.string.s_edit_track_list,
                        onEdit,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            ) { children, constraints ->
                val overlap = 6.dp.roundToPx()
                val width = (constraints.maxWidth + overlap * 2) / 3
                val placeables = children.map {
                    it.measure(Constraints.fixed(width, constraints.maxHeight))
                }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeables.forEachIndexed { i, child -> child.place(i * (width - overlap), 0) }
                }
            }
        }
        AnimatedVisibility(
            editing,
            enter = fadeIn(tween(200, easing = PlaylistEditEasing)),
            exit = fadeOut(tween(140, easing = PlaylistEditEasing)),
        ) {
            val checked = count > 0 && count == selected
            val source = remember { MutableInteractionSource() }
            val localeDirection = LocalLayoutDirection.current
            val textDirection =
                if (localeDirection == LayoutDirection.Rtl) TextDirection.ContentOrRtl
                else TextDirection.ContentOrLtr
            val textAlign =
                if (localeDirection == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        rememberSmartisanDrawablePainter(
                            R.drawable.check_box_selector,
                            enabled = count > 0,
                            checked = checked,
                        ),
                        null,
                        Modifier.padding(start = dimensionResource(R.dimen.check_box_margin_left))
                            .toggleable(
                                checked,
                                source,
                                null,
                                enabled = count > 0,
                                role = Role.Checkbox,
                                onValueChange = onToggleAll,
                            ),
                    )
                    BasicText(
                        stringResource(R.string.selected_item_format, selected, count),
                        Modifier.weight(1f).padding(start = 18.dp),
                        style =
                            TextStyle(
                                color = LocalMusicColors.current.settingItemSummaryTextColor,
                                fontSize = smartisanTextSize(R.dimen.text_size_better),
                                textDirection = textDirection,
                                textAlign = textAlign,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                    )
                    val removing = selected > 0
                    val buttonSource = remember { MutableInteractionSource() }
                    val pressed by buttonSource.collectSmartisanPressedAsState()
                    Row(
                        Modifier.padding(end = 6.dp)
                            .height(30.dp)
                            .smartisanPainterBackground(
                                rememberSmartisanDrawablePainter(
                                    if (removing) R.drawable.btn_red_bg_selector
                                    else R.drawable.btn_add_song_selector,
                                    pressed = pressed,
                                )
                            )
                            .clickable(buttonSource, null, onClick = smartisanClick(onAddRemove)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            rememberSmartisanDrawablePainter(
                                if (removing) R.drawable.btn_delete_song2_selector
                                else R.drawable.btn_add_song2_selector
                            ),
                            null,
                            Modifier.padding(horizontal = 10.dp).size(14.dp),
                        )
                        BasicText(
                            stringResource(
                                if (removing) R.string.delete_track else R.string.add_track
                            ),
                            Modifier.padding(end = 10.dp),
                            style =
                                TextStyle(
                                    color =
                                        if (removing) Color(0xFFE5484D) else Color(0xFF3B82C4),
                                    fontSize = smartisanTextSize(R.dimen.button_text_size),
                                    fontWeight = FontWeight.Bold,
                                    textDirection = textDirection,
                                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                                ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistActionButton(icon: Int, title: Int, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectSmartisanPressedAsState()
    Row(
        Modifier.fillMaxSize()
            .smartisanPainterBackground(
                rememberSmartisanDrawablePainter(
                    R.drawable.title_button_bg_selector,
                    pressed = pressed,
                )
            )
            .clickable(source, null, onClick = smartisanClick(onClick)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Image(
            rememberSmartisanDrawablePainter(icon, pressed = pressed),
            null,
            Modifier.padding(end = 10.dp),
        )
        BasicText(
            stringResource(title),
            style =
                TextStyle(
                    color = LocalMusicColors.current.titleOrBtnTextColor,
                    fontSize = smartisanTextSize(R.dimen.button_text_size),
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
        )
    }
}

private fun qualityBadge(item: MediaItem): Int? =
    when (item.mediaMetadata.extras?.getString(LocalAudioLibrary.AudioQualityBadgeExtraKey)) {
        "flac" -> R.drawable.audio_quality_flac
        "ape" -> R.drawable.audio_quality_ape
        "wav" -> R.drawable.audio_quality_wav
        "aiff" -> R.drawable.audio_quality_aiff
        "alac" -> R.drawable.audio_quality_alac
        "cue" -> R.drawable.audio_quality_cue
        else -> null
    }

internal fun <T> Set<T>.togglePlaylistSelection(value: T): Set<T> =
    if (value in this) this - value else this + value

/** LazyColumn 中歌曲行之前的头部/内容区 item 数，拖拽与滑动多选 index 映射用。 */
private const val PlaylistDetailHeaderItems = 2

/** 本地歌单沉浸头部（图五）：首曲封面模糊背景 + 封面拼图 + 三个真实胶囊动作。 */
@Composable
private fun LocalPlaylistImmersiveHeader(
    title: String,
    tracks: List<MediaItem>,
    editMode: Boolean,
    onBack: () -> Unit,
    onSearchClick: () -> Unit,
    onShuffle: () -> Unit,
    onEdit: () -> Unit,
    onAddSongs: () -> Unit,
    onDeletePlaylist: () -> Unit,
) {
    val density = LocalDensity.current
    Box(Modifier.fillMaxWidth().background(Color(0xFF2A2D33))) {
        tracks.firstOrNull()?.let { first ->
            SmartisanMediaArtwork(
                first,
                with(density) { 360.dp.roundToPx() },
                R.drawable.noalbumcover_220,
                Modifier.matchParentSize().blur(28.dp),
            )
        }
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.38f), Color.Black.copy(alpha = 0.72f)),
                    ),
                ),
        )
        Column(Modifier.fillMaxWidth().padding(bottom = 40.dp)) {
            if (!editMode) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DetailIconButton(DetailIcon.Back, stringResource(R.string.back), Color.White, onBack)
                    Spacer(Modifier.weight(1f))
                    DetailIconButton(
                        DetailIcon.Search,
                        stringResource(R.string.tab_local_search),
                        Color.White,
                        onSearchClick,
                    )
                    DetailMoreMenu(
                        items = listOf(
                            stringResource(R.string.s_remove_track_list) to onDeletePlaylist,
                        ),
                        color = Color.White,
                    )
                }
            }
            // 编辑态外层 PlaylistTitleArea 已含状态栏留白，这里不再叠加，
            // 否则沉浸头部顶部会多出一整段状态栏高度的空白。
            Row(
                Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                // 封面拼图：前四首 2x2，不足四首用首曲大图，无曲默认封面。
                Box(
                    Modifier
                        .size(118.dp)
                        .clip(RoundedCornerShape(12.dp)),
                ) {
                    if (tracks.size >= 4) {
                        Column(Modifier.fillMaxSize()) {
                            Row(Modifier.weight(1f)) {
                                tracks.take(2).forEach { track ->
                                    SmartisanMediaArtwork(
                                        track,
                                        with(density) { 59.dp.roundToPx() },
                                        R.drawable.noalbumcover_120,
                                        Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                            }
                            Row(Modifier.weight(1f)) {
                                tracks.drop(2).take(2).forEach { track ->
                                    SmartisanMediaArtwork(
                                        track,
                                        with(density) { 59.dp.roundToPx() },
                                        R.drawable.noalbumcover_120,
                                        Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                            }
                        }
                    } else {
                        SmartisanMediaArtwork(
                            tracks.firstOrNull(),
                            with(density) { 118.dp.roundToPx() },
                            R.drawable.noalbumcover_220,
                            Modifier.fillMaxSize(),
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(
                        title,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = smartisanTextSize(R.dimen.text_size_large),
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    BasicText(
                        "本地歌单",
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = smartisanTextSize(R.dimen.text_size_small),
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        tracks.size.toString() + " 首" +
                            formatTotalDuration(
                                tracks.sumOf { it.mediaMetadata.durationMs ?: 0L },
                            ).let { if (it.isBlank()) "" else " · " + it },
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = smartisanTextSize(R.dimen.text_size_small),
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                    )
                }
            }
            if (!editMode) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DetailCapsuleAction(
                        label = stringResource(R.string.s_random_play),
                        icon = DetailIcon.Shuffle,
                        enabled = tracks.isNotEmpty(),
                        onClick = onShuffle,
                        modifier = Modifier.weight(1f),
                    )
                    DetailCapsuleAction(
                        label = stringResource(R.string.s_edit_track_list),
                        icon = DetailIcon.Edit,
                        onClick = onEdit,
                        modifier = Modifier.weight(1f),
                    )
                    DetailCapsuleAction(
                        label = stringResource(R.string.add_track),
                        icon = DetailIcon.Add,
                        onClick = onAddSongs,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
