package com.smartisan.music.data.online

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 下载队列：固定以最大并发数同时下载、单首/全部暂停与继续、
 * 每首真实进度。暂停下载中的任务在下一个数据块中止（进度保留显示，
 * 继续时从头下载，保证文件完整）；等待中任务暂停即移出调度。
 * 所有下载入口（多选/歌单全部/单曲）统一入队，下载管理页统一展示。
 */
internal object DownloadManager {

    enum class State { Waiting, Downloading, Paused, Done, AlreadyLocal, Failed }

    data class Task(
        val taskId: Long,
        val song: NeteaseSong,
        /** 渠道搜索歌曲（非空时取链走多脚本竞速，song 仅作展示行数据）。 */
        val channelSong: com.smartisan.music.data.lx.ChannelSong? = null,
        val state: State = State.Waiting,
        /** 0..100，-1 总长未知。 */
        val progress: Int = 0,
        val error: String? = null,
        /** 入队时播放音质档；解析后更新为实际来源音质标签。 */
        val qualityLabel: String = "",
    )

    private class PauseSignal : RuntimeException()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val tasks: StateFlow<List<Task>> = _tasks.asStateFlow()

    private var nextId = 1L
    private val jobs = mutableMapOf<Long, Job>()
    private val pauseRequested = mutableSetOf<Long>()
    @Volatile private var appContext: Context? = null

    private fun ensureInit(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * 入队并自动开始。重复的不下也不显示：本地已有同一首、或已在队列
     * （等待/下载/已完成）直接跳过不建任务；暂停中的重复项自动继续；
     * 失败过的清掉旧行重新入队。其余新歌入队后立即按最大并发自动开始。
     * 返回新增数。
     */
    fun enqueue(context: Context, songs: List<NeteaseSong>): Int {
        ensureInit(context)
        val distinct = songs.distinctBy { it.id }
        val localIds = alreadyLocalSongIds(distinct)
        var added = 0
        var pausedToResume: List<Long> = emptyList()
        synchronized(this) {
            val existing = _tasks.value.filter { task ->
                distinct.any { it.id == task.song.id }
            }
            pausedToResume = existing
                .filter { it.state == State.Paused }
                .map { it.taskId }
            val duplicateIds = existing
                .filter { it.state != State.Failed }
                .map { it.song.id }
                .toSet()
            val failedTaskIds = existing
                .filter { it.state == State.Failed }
                .map { it.taskId }
                .toSet()
            val fresh = distinct.filter {
                it.id !in duplicateIds && it.id !in localIds
            }
            if (failedTaskIds.isNotEmpty() || fresh.isNotEmpty()) {
                val quality = com.smartisan.music.data.settings
                    .AudioSourceSettingsStore(context).current().quality.label
                _tasks.update { current ->
                    current.filter { it.taskId !in failedTaskIds } +
                        fresh.map {
                            Task(taskId = nextId++, song = it, qualityLabel = quality)
                        }
                }
                added = fresh.size
            }
        }
        if (pausedToResume.isNotEmpty()) resume(context, pausedToResume)
        if (added > 0) schedule()
        return added
    }

    /**
     * 渠道歌曲入队：按渠道 mediaId 去重（等待/下载/已完成不重复建任务，
     * 暂停中自动继续，失败清旧行重下）；本地已有同名同歌手同时长不重复下。
     */
    fun enqueueChannel(
        context: Context,
        songs: List<com.smartisan.music.data.lx.ChannelSong>,
    ): Int {
        ensureInit(context)
        com.smartisan.music.data.lx.ChannelSongStore.remember(context, songs)
        val distinct = songs.distinctBy { it.mediaId }
        val localTitles = alreadyLocalSongIds(
            distinct.map {
                NeteaseSong(
                    id = 0L, name = it.name, artistText = it.singer,
                    albumName = it.albumName, durationMs = it.durationMs,
                )
            },
        )
        // alreadyLocalSongIds 按 id 返回，渠道歌 id 恒 0：改按标题判定是否本地已有。
        val localExisting = if (localTitles.isNotEmpty()) {
            distinct.filter { song ->
                alreadyLocalSongIds(
                    listOf(
                        NeteaseSong(
                            id = 1L, name = song.name, artistText = song.singer,
                            albumName = song.albumName, durationMs = song.durationMs,
                        ),
                    ),
                ).isNotEmpty()
            }.map { it.mediaId }.toSet()
        } else {
            emptySet()
        }
        var added = 0
        var pausedToResume: List<Long> = emptyList()
        synchronized(this) {
            val existing = _tasks.value.filter { task ->
                task.channelSong != null &&
                    distinct.any { it.mediaId == task.channelSong.mediaId }
            }
            pausedToResume = existing
                .filter { it.state == State.Paused }
                .map { it.taskId }
            val duplicateIds = existing
                .filter { it.state != State.Failed }
                .mapNotNull { it.channelSong?.mediaId }
                .toSet()
            val failedTaskIds = existing
                .filter { it.state == State.Failed }
                .map { it.taskId }
                .toSet()
            val fresh = distinct.filter {
                it.mediaId !in duplicateIds && it.mediaId !in localExisting
            }
            if (failedTaskIds.isNotEmpty() || fresh.isNotEmpty()) {
                val quality = com.smartisan.music.data.settings
                    .AudioSourceSettingsStore(context).current().quality.label
                _tasks.update { current ->
                    current.filter { it.taskId !in failedTaskIds } +
                        fresh.map { channel ->
                            Task(
                                taskId = nextId++,
                                song = NeteaseSong(
                                    id = 0L,
                                    name = channel.name,
                                    artistText = channel.singer,
                                    albumName = channel.albumName,
                                    coverUrl = channel.coverUrl,
                                    durationMs = channel.durationMs,
                                ),
                                channelSong = channel,
                                qualityLabel = quality,
                            )
                        }
                }
                added = fresh.size
            }
        }
        if (pausedToResume.isNotEmpty()) resume(context, pausedToResume)
        if (added > 0) schedule()
        return added
    }

    /** 本地库已有同一首歌的在线 id 集合（本地优先同一套匹配，按标题分组加速）。 */
    private fun alreadyLocalSongIds(songs: List<NeteaseSong>): Set<Long> {
        val candidates = runCatching {
            com.smartisan.music.playback.OnlinePlaybackResolver
                .localCandidatesProvider?.invoke()
        }.getOrNull().orEmpty()
        if (candidates.isEmpty() || songs.isEmpty()) return emptySet()
        val matcher = com.smartisan.music.playback.LocalFirstMatcher
        val byTitle = candidates
            .filter { !it.hidden && it.uri.isNotBlank() }
            .groupBy { matcher.normalizeTitle(it.title) }
        return songs.filter { song ->
            val sameTitle = byTitle[matcher.normalizeTitle(song.name)].orEmpty()
            sameTitle.isNotEmpty() && matcher.findMatch(
                com.smartisan.music.playback.LocalFirstMatcher.OnlineSong(
                    title = song.name,
                    artist = song.artistText,
                    album = song.albumName,
                    durationMs = song.durationMs,
                ),
                sameTitle,
            ) != null
        }.map { it.id }.toSet()
    }

    /** 按歌名+歌手+时长在下载任务里找原曲（获取封面歌词按 id 直达）。 */
    fun songForLocal(title: String, artist: String, durationMs: Long): NeteaseSong? {
        fun normalize(value: String): String =
            value.lowercase().replace(Regex("[\\s\\p{P}·・/_\\-]+"), "")
        val normalizedTitle = normalize(title)
        val normalizedArtist = normalize(artist)
        if (normalizedTitle.isEmpty()) return null
        return _tasks.value
            .map { it.song }
            .filter {
                normalize(it.name) == normalizedTitle &&
                    (normalizedArtist.isEmpty() ||
                        normalize(it.artistText) == normalizedArtist ||
                        normalize(it.artistText).contains(normalizedArtist) ||
                        normalizedArtist.contains(normalize(it.artistText)))
            }
            .minByOrNull {
                if (durationMs > 0 && it.durationMs > 0) {
                    kotlin.math.abs(it.durationMs - durationMs)
                } else {
                    Long.MAX_VALUE
                }
            }
    }

    fun pause(taskIds: Collection<Long>) {
        synchronized(this) {
            pauseRequested.addAll(taskIds)
            _tasks.update { current ->
                current.map { task ->
                    if (task.taskId in taskIds &&
                        (task.state == State.Waiting || task.state == State.Downloading)
                    ) {
                        task.copy(state = State.Paused)
                    } else {
                        task
                    }
                }
            }
        }
    }

    fun resume(context: Context, taskIds: Collection<Long>) {
        ensureInit(context)
        synchronized(this) {
            pauseRequested.removeAll(taskIds.toSet())
            // 暂停中的旧任务可能卡在解析阶段不退出、占着并发槽，
            // 继续前先取消旧 job，否则全部开始点了没反应。
            taskIds.forEach { id -> jobs.remove(id)?.cancel() }
            _tasks.update { current ->
                current.map { task ->
                    if (task.taskId in taskIds &&
                        (task.state == State.Paused || task.state == State.Failed)
                    ) {
                        task.copy(state = State.Waiting, progress = 0, error = null)
                    } else {
                        task
                    }
                }
            }
        }
        schedule()
    }

    fun pauseAll() = pause(_tasks.value.map { it.taskId })

    fun resumeAll(context: Context) = resume(context, _tasks.value.map { it.taskId })

    fun remove(taskIds: Collection<Long>) {
        synchronized(this) {
            taskIds.forEach { id ->
                pauseRequested.add(id)
                jobs.remove(id)?.cancel()
            }
            _tasks.update { current -> current.filter { it.taskId !in taskIds } }
        }
        schedule()
    }

    fun clearFinished() {
        _tasks.update { current ->
            current.filter {
                it.state != State.Done && it.state != State.AlreadyLocal &&
                    it.state != State.Failed
            }
        }
    }

    private fun schedule() {
        val context = appContext ?: return
        synchronized(this) {
            val downloadingIds = _tasks.value
                .filter { it.state == State.Downloading }
                .map { it.taskId }.toSet()
            val active = jobs.entries.count {
                it.value.isActive && it.key in downloadingIds
            }
            var slots = MAX_CONCURRENCY - active
            if (slots <= 0) return
            val waiting = _tasks.value.filter { it.state == State.Waiting }
            for (task in waiting) {
                if (slots <= 0) break
                slots -= 1
                startTask(context, task)
            }
        }
    }

    private fun startTask(context: Context, task: Task) {
        updateTask(task.taskId) { it.copy(state = State.Downloading, error = null) }
        // 先登记 job 再启动：并发 schedule 时 active 计数不漏，
        // 同一任务不会被重复启动。
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val outcome = if (task.channelSong != null) {
                    SongDownloader.downloadChannel(
                        context,
                        task.channelSong,
                        onResolvedQuality = { quality ->
                            updateTask(task.taskId) { it.copy(qualityLabel = quality) }
                        },
                        onProgress = { percent ->
                            if (synchronized(this@DownloadManager) {
                                    task.taskId in pauseRequested
                                }
                            ) {
                                throw PauseSignal()
                            }
                            updateTask(task.taskId) {
                                if (it.state == State.Downloading) {
                                    it.copy(progress = percent)
                                } else {
                                    it
                                }
                            }
                        },
                    )
                } else SongDownloader.download(
                    context,
                    task.song,
                    onResolvedQuality = { quality ->
                        updateTask(task.taskId) { it.copy(qualityLabel = quality) }
                    },
                    onProgress = { percent ->
                        if (synchronized(this@DownloadManager) {
                                task.taskId in pauseRequested
                            }
                        ) {
                            throw PauseSignal()
                        }
                        updateTask(task.taskId) {
                            if (it.state == State.Downloading) {
                                it.copy(progress = percent)
                            } else {
                                it
                            }
                        }
                    },
                )
                when (outcome) {
                    is SongDownloader.Outcome.Saved -> updateTask(task.taskId) {
                        it.copy(state = State.Done, progress = 100)
                    }
                    // 本地已有同一首：重复不下，任务行直接移除不显示。
                    is SongDownloader.Outcome.AlreadyLocal -> _tasks.update { current ->
                        current.filter { it.taskId != task.taskId }
                    }
                }
            } catch (signal: PauseSignal) {
                updateTask(task.taskId) {
                    if (it.state == State.Downloading) {
                        it.copy(state = State.Paused)
                    } else {
                        it
                    }
                }
            } catch (error: Throwable) {
                val paused = synchronized(this@DownloadManager) {
                    task.taskId in pauseRequested
                }
                updateTask(task.taskId) {
                    when {
                        paused && it.state == State.Downloading ->
                            it.copy(state = State.Paused)
                        it.state == State.Downloading ->
                            it.copy(
                                state = State.Failed,
                                error = error.message ?: "下载失败",
                            )
                        else -> it
                    }
                }
            } finally {
                synchronized(this@DownloadManager) {
                    jobs.remove(task.taskId)
                    if (_tasks.value.none { it.taskId == task.taskId }) {
                        pauseRequested.remove(task.taskId)
                    }
                }
                schedule()
            }
        }
        jobs[task.taskId] = job
        job.start()
    }

    private fun updateTask(taskId: Long, transform: (Task) -> Task) {
        _tasks.update { current ->
            current.map { if (it.taskId == taskId) transform(it) else it }
        }
    }

    private const val MAX_CONCURRENCY = 5
}
