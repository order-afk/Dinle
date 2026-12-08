package app.dinle.playback

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.PlaybackController
import app.dinle.core.tts.PlaybackStatus
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The MediaSession's view of [PlaybackController] (§3.3): mirrors its state, forwards commands to it, and holds
 * no playback logic of its own. One media item per chapter with an unknown duration (no fake seek bar), so the
 * notification's metadata changes per chapter, not per sentence.
 */
// SimpleBasePlayer and its State/MediaItemData builders are @UnstableApi in Media3 1.11; the version is pinned.
@OptIn(UnstableApi::class)
class TtsPlayer(
    private val controller: PlaybackController,
    private val findBook: suspend (BookId) -> Book?,
) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var book: Book? = null
    private var artwork: ByteArray? = null
    private var plainPlaylist: List<MediaItemData> = emptyList()
    private var playlist: List<MediaItemData> = emptyList()
    private var artworkIndex = -1

    /** Set by onPlaybackResumption just before Media3 calls setMediaItems + play on this player. */
    var resumeTarget: Pair<BookId, SegmentRef>? = null

    /** Items set by a controller while idle; the play that follows starts them (playback resumption). */
    private var pendingPlay: Pair<BookId, SegmentRef>? = null

    init {
        scope.launch {
            controller.state.collect { s ->
                if (s.bookId != book?.id) {
                    book = s.bookId?.let { findBook(it) }
                    // Read and downscaled once per book, off the main thread.
                    artwork = withContext(Dispatchers.IO) { CoverArtwork.load(book?.coverPath) }
                    plainPlaylist = book?.let { b -> b.chapters.indices.map { itemOf(b, it, null) } }.orEmpty()
                    playlist = plainPlaylist
                    artworkIndex = -1
                }
                invalidateState()
            }
        }
    }

    override fun getState(): State {
        val s = controller.state.value
        val (playbackState, playWhenReady) = mapStatus(s.status)
        val builder = State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlaybackState(playbackState)
            .setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        if (playlist.isNotEmpty()) {
            val index = (s.current?.chapterIndex ?: 0).coerceIn(0, playlist.lastIndex)
            withArtworkOn(index)
            builder.setPlaylist(playlist)
            builder.setCurrentMediaItemIndex(index)
            builder.setContentPositionMs(0)
        }
        if (s.status == PlaybackStatus.ERROR) {
            builder.setPlayerError(
                PlaybackException("playback failed: ${s.error}", null, PlaybackException.ERROR_CODE_UNSPECIFIED),
            )
        }
        return builder.build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val pending = pendingPlay
        pendingPlay = null
        when {
            playWhenReady && pending != null -> controller.play(pending.first, pending.second)
            playWhenReady -> controller.resume()
            else -> controller.pause()
        }
        return Futures.immediateVoidFuture()
    }

    /**
     * Phase 5 playback resumption: with the app swiped away, a headset Play makes Media3 ask the session callback
     * for items, set them here and press play. Our own mediaIds are "<bookId>/<chapter>"; the exact sentence comes
     * from [resumeTarget], so the media position (meaningless for TTS) is not used.
     */
    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        val item = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: mediaItems.firstOrNull()
        val parts = item?.mediaId?.split('/')
        val bookId = parts?.getOrNull(0)?.takeIf { it.isNotEmpty() }?.let(::BookId)
        val chapter = parts?.getOrNull(1)?.toIntOrNull()
        val target = resumeTarget
        resumeTarget = null
        pendingPlay = when {
            target != null && target.first == bookId -> target
            bookId != null && chapter != null -> bookId to SegmentRef(chapter, 0)
            else -> null
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (seekCommand == Player.COMMAND_SEEK_TO_NEXT || seekCommand == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) {
            controller.skip(+1)
        } else if (seekCommand == Player.COMMAND_SEEK_TO_PREVIOUS || seekCommand == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) {
            controller.skip(-1)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        controller.stop()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        scope.cancel()
        return Futures.immediateVoidFuture()
    }

    /**
     * What the MediaSession gets. BasePlayer ignores seekToNext on the last media item (the book's last chapter),
     * but "next" here means the next sentence, so next/previous go straight to the controller.
     */
    fun forSession(): Player = object : ForwardingPlayer(this) {
        override fun seekToNext() = controller.skip(+1)

        override fun seekToPrevious() = controller.skip(-1)
    }

    /**
     * Only the current chapter's item carries the cover bytes: the notification shows just that one, and bytes on
     * every item would multiply across the whole timeline sent to each controller.
     */
    private fun withArtworkOn(index: Int) {
        val b = book ?: return
        if (index == artworkIndex || artwork == null) return
        playlist = plainPlaylist.toMutableList().also { it[index] = itemOf(b, index, artwork) }
        artworkIndex = index
    }

    private fun itemOf(book: Book, listIndex: Int, artwork: ByteArray?): MediaItemData {
        val chapter = book.chapters[listIndex]
        val metadata = MediaMetadata.Builder()
            .setTitle(chapter.title)
            .setAlbumTitle(book.title)
            .setArtist(book.author)
            // Bytes, not a file:// URI: SystemUI has no read access to our files dir (EACCES).
            .setArtworkData(artwork, artwork?.let { MediaMetadata.PICTURE_TYPE_FRONT_COVER })
            .build()
        return MediaItemData.Builder(chapter.index)
            .setMediaItem(MediaItem.Builder().setMediaId("${book.id.value}/${chapter.index}").setMediaMetadata(metadata).build())
            .setDurationUs(C.TIME_UNSET)
            .setIsSeekable(false)
            .build()
    }

    companion object {
        private val COMMANDS: Player.Commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_STOP,
                // Only for playback resumption: Media3 offers it when the player is idle with no current item.
                Player.COMMAND_SET_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_RELEASE,
            )
            .build()

        /**
         * §3.3 state map. PREPARING counts as BUFFERING with playWhenReady: Media3 only runs the service in the
         * foreground for READY/BUFFERING + playWhenReady, and the engine load must not be frozen.
         */
        fun mapStatus(status: PlaybackStatus): Pair<Int, Boolean> = when (status) {
            PlaybackStatus.PREPARING, PlaybackStatus.BUFFERING -> Player.STATE_BUFFERING to true
            PlaybackStatus.PLAYING -> Player.STATE_READY to true
            PlaybackStatus.PAUSED -> Player.STATE_READY to false
            PlaybackStatus.ENDED -> Player.STATE_ENDED to false
            PlaybackStatus.IDLE, PlaybackStatus.ERROR -> Player.STATE_IDLE to false
        }
    }
}
