package com.mochyy.mochymusic.importer

import android.content.Context
import com.mochyy.mochymusic.constants.SoundCloudAutoSyncKey
import com.mochyy.mochymusic.constants.SoundCloudSyncLikesKey
import com.mochyy.mochymusic.constants.SoundCloudSyncPlaylistsKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.ImportedPlaylist
import com.mochyy.mochymusic.db.entities.ImportedPlaylistTrack
import com.mochyy.mochymusic.db.entities.ImportedSong
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.modules.ModuleRegistry
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudModule
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudPlaylistItem
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudTrackItem
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudUser
import com.mochyy.mochymusic.ui.screens.settings.importsync.clearWebSession
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

data class SoundCloudSyncState(
    val signedIn: Boolean = false,
    val user: SoundCloudUser? = null,
    val running: Boolean = false,
    val label: String = "",
    val message: String? = null,
    val lastSyncedAtMs: Long = 0L,
    val syncedLikesCount: Int = 0,
    val syncedPlaylistsCount: Int = 0,
)

/**
 * Manages SoundCloud account session state and persists liked tracks and playlists
 * into Mochy's local Room library (`SC_<id>` songs & `ImportSource.SOUNDCLOUD` records).
 */
@Singleton
class SoundCloudSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val registry: ModuleRegistry,
    private val sourceModules: SourceModules,
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
            Timber.e(e, "SoundCloud sync task failed")
        },
    )
    private var syncJob: Job? = null

    private val _state = MutableStateFlow(SoundCloudSyncState())
    val state: StateFlow<SoundCloudSyncState> = _state.asStateFlow()

    init {
        refreshState()
    }

    private fun scModule(): SoundCloudModule? = registry.module(SoundCloudModule.Id) as? SoundCloudModule

    fun refreshState() {
        scope.launch {
            val mod = scModule()
            val signedIn = mod?.isUserSignedIn() == true
            val user = if (signedIn) mod?.currentUser() else null
            val dbLikes = runCatching {
                database.importedSongsByNameAsc(ImportSource.SOUNDCLOUD.key).first().count { it.song.liked }
            }.getOrDefault(mod?.syncedLikesCount() ?: 0)
            val dbPlaylists = runCatching {
                database.importedPlaylists().first().count { it.source == ImportSource.SOUNDCLOUD.key }
            }.getOrDefault(mod?.syncedPlaylistsCount() ?: 0)
            val lastSynced = mod?.lastSyncedAtMs() ?: 0L

            _state.value = _state.value.copy(
                signedIn = signedIn,
                user = user,
                lastSyncedAtMs = lastSynced,
                syncedLikesCount = dbLikes,
                syncedPlaylistsCount = dbPlaylists,
            )
        }
    }

    fun onWebSignInSucceeded() {
        refreshState()
        if (context.dataStore.get(SoundCloudAutoSyncKey, true)) {
            syncNow()
        }
    }

    suspend fun signInWithManualToken(rawToken: String): Result<SoundCloudUser> = withContext(Dispatchers.IO) {
        val mod = scModule()
            ?: return@withContext Result.failure(IllegalStateException("Không tìm thấy module SoundCloud."))
        val (token, scheme) = mod.extractCandidateToken("oauth_token", rawToken)
            ?: return@withContext Result.failure(IllegalArgumentException("Mã oauth_token không hợp lệ."))
        val user = mod.verifyAndSaveCandidateToken(token, scheme)
            ?: return@withContext Result.failure(IllegalArgumentException("Mã oauth_token không hợp lệ hoặc đã hết hạn."))
        sourceModules.setEnabled(SoundCloudModule.Id, true)
        sourceModules.refresh()
        onWebSignInSucceeded()
        Result.success(user)
    }

    fun syncNow() {
        if (syncJob?.isActive == true) return
        val mod = scModule()
        if (mod == null || !mod.isUserSignedIn()) {
            _state.value = _state.value.copy(
                signedIn = false,
                user = null,
                running = false,
                label = "",
                message = "Bạn chưa đăng nhập tài khoản SoundCloud.",
            )
            return
        }

        _state.value = _state.value.copy(
            signedIn = true,
            user = mod.currentUser(),
            running = true,
            label = "Đang xác thực tài khoản SoundCloud…",
            message = null,
        )

        syncJob = scope.launch {
            try {
                val me = mod.fetchMe()
                if (me == null) {
                    _state.value = _state.value.copy(
                        signedIn = mod.isUserSignedIn(),
                        user = mod.currentUser(),
                        running = false,
                        label = "",
                        message = "Không xác thực được tài khoản SoundCloud. Vui lòng đăng nhập lại.",
                    )
                    return@launch
                }

                val syncLikes = context.dataStore.get(SoundCloudSyncLikesKey, true)
                val syncPlaylists = context.dataStore.get(SoundCloudSyncPlaylistsKey, true)
                if (!syncLikes && !syncPlaylists) {
                    _state.value = _state.value.copy(
                        signedIn = true,
                        user = me,
                        running = false,
                        label = "",
                        message = "Chưa bật mục đồng bộ nào. Hãy bật bài đã thích hoặc danh sách phát.",
                    )
                    return@launch
                }

                var likedTracks: List<SoundCloudTrackItem> = emptyList()
                var scPlaylists: List<SoundCloudPlaylistItem> = emptyList()

                if (syncLikes) {
                    _state.value = _state.value.copy(
                        user = me,
                        label = "Đang tải bài hát đã thích SoundCloud…",
                    )
                    likedTracks = mod.fetchAllLikedTracks(maxTracks = 500)
                }

                if (syncPlaylists) {
                    _state.value = _state.value.copy(
                        user = me,
                        label = "Đang tải danh sách phát SoundCloud…",
                    )
                    scPlaylists = mod.fetchUserPlaylists(maxPlaylists = 50)
                }

                _state.value = _state.value.copy(label = "Đang lưu vào thư viện Mochy…")
                persistIntoDatabase(likedTracks, scPlaylists)

                val dbLikes = runCatching {
                    database.importedSongsByNameAsc(ImportSource.SOUNDCLOUD.key).first().count { it.song.liked }
                }.getOrDefault(likedTracks.size)
                val dbPlaylists = runCatching {
                    database.importedPlaylists().first().count { it.source == ImportSource.SOUNDCLOUD.key }
                }.getOrDefault(scPlaylists.size)
                val syncedAt = System.currentTimeMillis()
                mod.saveSyncSummary(dbLikes, dbPlaylists, syncedAt)
                sourceModules.refresh()

                _state.value = SoundCloudSyncState(
                    signedIn = true,
                    user = me,
                    running = false,
                    label = "",
                    message = "Đã lưu ${likedTracks.size} bài yêu thích và ${scPlaylists.size} danh sách phát SoundCloud vào Mochy.",
                    lastSyncedAtMs = syncedAt,
                    syncedLikesCount = dbLikes,
                    syncedPlaylistsCount = dbPlaylists,
                )
            } catch (e: CancellationException) {
                _state.value = _state.value.copy(running = false, label = "")
                throw e
            } catch (e: Exception) {
                Timber.e(e, "SoundCloud sync failed")
                _state.value = _state.value.copy(
                    running = false,
                    label = "",
                    message = "Đồng bộ SoundCloud thất bại: ${e.message ?: e.javaClass.simpleName}",
                )
            }
        }
    }

    private suspend fun persistIntoDatabase(
        likedTracks: List<SoundCloudTrackItem>,
        scPlaylists: List<SoundCloudPlaylistItem>,
    ) {
        val now = LocalDateTime.now()
        database.withTransaction {
            likedTracks.forEachIndexed { index, track ->
                val songId = "SC_${track.id}"
                val trackTime = now.minusSeconds(index.toLong())
                val durationSec = (track.durationMs / 1000L).toInt().coerceAtLeast(0)
                val artistName = track.artist.ifBlank { "SoundCloud" }
                val existing = getSongByIdBlocking(songId)
                if (existing == null) {
                    insert(
                        MediaMetadata(
                            id = songId,
                            title = track.title,
                            artists = listOf(
                                MediaMetadata.Artist(
                                    id = track.artistId?.let { "${com.mochyy.mochymusic.ui.screens.soundcloud.SoundCloudArtistIdPrefix}$it" },
                                    name = artistName,
                                ),
                            ),
                            duration = durationSec,
                            thumbnailUrl = track.artworkUrl,
                        ),
                    ) {
                        it.copy(
                            liked = true,
                            likedDate = trackTime,
                            inLibrary = trackTime,
                            addedByLike = true,
                        )
                    }
                } else {
                    update(
                        existing.song.copy(
                            title = track.title,
                            duration = if (durationSec > 0) durationSec else existing.song.duration,
                            thumbnailUrl = track.artworkUrl ?: existing.song.thumbnailUrl,
                            liked = true,
                            likedDate = existing.song.likedDate ?: trackTime,
                            inLibrary = existing.song.inLibrary ?: trackTime,
                        ),
                    )
                }
                insert(ImportedSong(songId = songId, source = ImportSource.SOUNDCLOUD.key, importedAt = trackTime))
            }

            scPlaylists.forEach { scPl ->
                val existingImport = importedPlaylistByRemoteId(ImportSource.SOUNDCLOUD.key, scPl.id)
                val existingPl = existingImport?.let { playlistEntity(it.playlistId) }
                val cover = scPl.artworkUrl ?: scPl.tracks.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
                val playlistId: String
                if (existingPl != null) {
                    playlistId = existingPl.id
                    update(
                        existingPl.copy(
                            name = scPl.title,
                            thumbnailUrl = cover ?: existingPl.thumbnailUrl,
                            bookmarkedAt = existingPl.bookmarkedAt ?: now,
                            lastUpdateTime = now,
                        ),
                    )
                } else {
                    if (existingImport != null) {
                        deleteImportedPlaylist(existingImport.playlistId)
                    }
                    val entity = PlaylistEntity(
                        name = scPl.title,
                        thumbnailUrl = cover,
                        createdAt = now,
                        lastUpdateTime = now,
                        bookmarkedAt = now,
                        isEditable = true,
                        isLocal = false,
                    )
                    playlistId = entity.id
                    insert(entity)
                    insert(
                        ImportedPlaylist(
                            playlistId = playlistId,
                            source = ImportSource.SOUNDCLOUD.key,
                            sessionId = null,
                            importedAt = now,
                            remoteId = scPl.id,
                            remoteUrl = scPl.permalinkUrl,
                            lastSyncedAt = now,
                            authorName = scPl.authorName,
                            authorAvatarUrl = scPl.authorAvatarUrl,
                            authorUrl = scPl.authorProfileUrl,
                        ),
                    )
                }

                val currentRows = playlistSongMaps(playlistId, 0)
                val existingSongIds = currentRows.mapTo(HashSet()) { it.songId }
                var nextPos = (currentRows.maxOfOrNull { it.position } ?: -1) + 1

                for (track in scPl.tracks) {
                    val songId = "SC_${track.id}"
                    val durationSec = (track.durationMs / 1000L).toInt().coerceAtLeast(0)
                    val artistName = track.artist.ifBlank { "SoundCloud" }
                    val existingSong = getSongByIdBlocking(songId)
                    if (existingSong == null) {
                        insert(
                            MediaMetadata(
                                id = songId,
                                title = track.title,
                                artists = listOf(
                                    MediaMetadata.Artist(
                                        id = track.artistId?.let { "${com.mochyy.mochymusic.ui.screens.soundcloud.SoundCloudArtistIdPrefix}$it" },
                                        name = artistName,
                                    ),
                                ),
                                duration = durationSec,
                                thumbnailUrl = track.artworkUrl,
                            ),
                        ) {
                            it.copy(inLibrary = now)
                        }
                    } else if (existingSong.song.inLibrary == null) {
                        update(existingSong.song.copy(inLibrary = now))
                    }
                    insert(ImportedSong(songId = songId, source = ImportSource.SOUNDCLOUD.key, importedAt = now))
                    if (songId !in existingSongIds) {
                        insert(PlaylistSongMap(playlistId = playlistId, songId = songId, position = nextPos++))
                        existingSongIds += songId
                    }
                }

                updateImportedPlaylistOrigin(
                    playlistId = playlistId,
                    remoteId = scPl.id,
                    remoteUrl = scPl.permalinkUrl,
                    syncedAt = now,
                    authorName = scPl.authorName,
                    authorAvatarUrl = scPl.authorAvatarUrl,
                    authorUrl = scPl.authorProfileUrl,
                )
                insertImportedPlaylistTracks(scPl.tracks.map { ImportedPlaylistTrack(playlistId, "sc:${it.id}") }.distinct())
            }
        }
    }

    fun signOut() {
        syncJob?.cancel()
        syncJob = null
        scModule()?.signOutAccount()
        scope.launch(Dispatchers.Main) {
            runCatching {
                clearWebSession(
                    listOf(
                        "https://soundcloud.com",
                        "https://www.soundcloud.com",
                        "https://m.soundcloud.com",
                        "https://secure.soundcloud.com",
                        "https://api-v2.soundcloud.com",
                    ),
                )
            }
        }
        sourceModules.refresh()
        _state.value = SoundCloudSyncState()
    }

    fun clearMessage() {
        if (!_state.value.running) {
            _state.value = _state.value.copy(message = null)
        }
    }
}
