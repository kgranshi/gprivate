package com.example.ui.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminRepository
import com.example.data.BuiltInTracks
import com.example.data.CatalogGame
import com.example.data.CatalogTheme
import com.example.data.CatalogTrack
import com.example.data.FamilyMessage
import com.example.data.FamilyRepository
import com.example.data.FamilyRoom
import com.example.data.GameState
import com.example.data.MusicState
import com.example.media.AmbientMusicEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FamilyUiData(
    val rooms: List<FamilyRoom> = emptyList(),
    val selectedRoom: FamilyRoom? = null,
    val messages: List<FamilyMessage> = emptyList(),
    val catalogTracks: List<CatalogTrack> = emptyList(),
    val catalogGames: List<CatalogGame> = emptyList(),
    val catalogThemes: List<CatalogTheme> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class FamilyViewModel(
    private val repository: FamilyRepository,
    private val adminRepository: AdminRepository,
    private val musicEngine: AmbientMusicEngine,
    private val currentUserId: String,
    private val currentUserName: String,
) : ViewModel() {

    private var activeDisplayName: String = currentUserName
    private var activeAvatarBase64: String = ""

    private val _selectedFamilyId = MutableStateFlow<String?>(null)
    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _mediaBytesCache = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val mediaBytesCache: StateFlow<Map<String, ByteArray>> = _mediaBytesCache.asStateFlow()

    private val _loadingMediaIds = MutableStateFlow<Set<String>>(emptySet())
    val loadingMediaIds: StateFlow<Set<String>> = _loadingMediaIds.asStateFlow()

    private val roomsStream: StateFlow<List<FamilyRoom>> =
        repository.observeMyFamilyRooms(currentUserId)
            .catch { error ->
                if (error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val messagesStream: StateFlow<List<FamilyMessage>> =
        _selectedFamilyId
            .flatMapLatest { fid ->
                if (fid.isNullOrBlank()) flowOf(emptyList())
                else repository.observeFamilyMessages(fid, currentUserId).catch { emit(emptyList()) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val catalogTracksStream: StateFlow<List<CatalogTrack>> =
        adminRepository.observeActiveCatalogTracks(currentUserId)
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val catalogGamesStream: StateFlow<List<CatalogGame>> =
        adminRepository.observeActiveCatalogGames(currentUserId)
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val catalogThemesStream: StateFlow<List<CatalogTheme>> =
        adminRepository.observeActiveCatalogThemes(currentUserId)
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val uiData: StateFlow<FamilyUiData> = combine(
        roomsStream,
        _selectedFamilyId,
        messagesStream,
        catalogTracksStream,
        catalogGamesStream,
        catalogThemesStream,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val rooms = values[0] as List<FamilyRoom>
        val selectedId = values[1] as String?
        @Suppress("UNCHECKED_CAST")
        val messages = values[2] as List<FamilyMessage>
        @Suppress("UNCHECKED_CAST")
        val tracks = (values[3] as List<CatalogTrack>).filter { it.isAllowedInFamily() }
        @Suppress("UNCHECKED_CAST")
        val games = (values[4] as List<CatalogGame>).filter { it.isAllowedInFamily() }
        @Suppress("UNCHECKED_CAST")
        val themes = (values[5] as List<CatalogTheme>).filter { it.isAllowedInFamily() }

        val selected = rooms.firstOrNull { it.roomCode == selectedId }
        FamilyUiData(
            rooms = rooms,
            selectedRoom = selected,
            messages = messages,
            catalogTracks = tracks,
            catalogGames = games,
            catalogThemes = themes,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), FamilyUiData())

    init {
        viewModelScope.launch {
            combine(roomsStream, _selectedFamilyId, catalogTracksStream) { rooms, selectedId, tracks ->
                Triple(rooms.firstOrNull { it.roomCode == selectedId }, tracks, selectedId)
            }.collectLatest { (room, tracks, _) ->
                if (room == null) {
                    musicEngine.syncPlayback(BuiltInTracks.all.first().id, false, null)
                } else {
                    val m = room.music
                    val familyTracks = tracks.filter { it.isAllowedInFamily() }
                    val mp3Url = familyTracks.firstOrNull { it.trackId == m.trackId }?.mp3Url
                    val canAutoAdvance = m.updatedByUid == currentUserId ||
                        (m.updatedByUid.isBlank() && room.ownerUid == currentUserId)
                    musicEngine.syncPlayback(
                        trackId = m.trackId,
                        shouldPlay = m.playing,
                        mp3Url = mp3Url,
                        onTrackCompleted = if (canAutoAdvance) {
                            { nextTrack(room, familyTracks) }
                        } else null,
                    )
                }
            }
        }
    }

    fun updateIdentity(displayName: String, avatarBase64: String) {
        if (displayName.isNotBlank()) activeDisplayName = displayName
        activeAvatarBase64 = avatarBase64
    }

    fun clearError() {
        _actionError.value = null
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun openFamilyRoom(roomCode: String?) {
        _selectedFamilyId.value = roomCode
        if (roomCode == null) {
            musicEngine.syncPlayback("midnight_lofi", false, null)
        }
    }

    fun createFamilyRoom(
        roomName: String,
        initialMembers: List<Pair<String, String>> = emptyList(),
        initialGCodeQueries: List<String> = emptyList(),
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.createFamilyRoom(
                roomName = roomName,
                myDisplayName = activeDisplayName,
                initialMembers = initialMembers,
                initialGCodeQueries = initialGCodeQueries,
            )
                .onSuccess { created ->
                    _selectedFamilyId.value = created.roomCode
                    _statusBanner.value = "Family Room \"${created.roomName}\" created!"
                }
                .onFailure { _actionError.value = it.localizedMessage ?: "Failed to create Family Room." }
            _isBusy.value = false
        }
    }

    fun addMemberToRoom(
        room: FamilyRoom,
        rawQueryOrUid: String,
        knownDisplayName: String? = null,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.addMemberByGCode(
                room = room,
                rawQueryOrUid = rawQueryOrUid,
                knownDisplayName = knownDisplayName,
            )
                .onSuccess { addedName ->
                    _statusBanner.value = "$addedName added to ${room.roomName}!"
                }
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not add member to Family Room." }
            _isBusy.value = false
        }
    }

    fun joinFamilyRoom(code: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.joinFamilyRoomByCode(code, activeDisplayName)
                .onSuccess { joinedCode ->
                    _selectedFamilyId.value = joinedCode
                    _statusBanner.value = "Joined Family Room."
                }
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not join Family Room." }
            _isBusy.value = false
        }
    }

    fun leaveFamilyRoom(room: FamilyRoom) {
        viewModelScope.launch {
            _isBusy.value = true
            musicEngine.syncPlayback("midnight_lofi", false, null)
            repository.leaveFamilyRoom(room)
                .onSuccess {
                    _selectedFamilyId.value = null
                    _statusBanner.value = if (room.ownerUid == currentUserId) {
                        "Family Room closed."
                    } else {
                        "Left Family Room."
                    }
                }
                .onFailure { _actionError.value = it.localizedMessage }
            _isBusy.value = false
        }
    }

    fun sendFamilyMessage(
        room: FamilyRoom,
        text: String,
        replyToId: String = "",
        replyPreview: String = "",
    ) {
        if (text.isBlank()) return
        viewModelScope.launch {
            repository.sendFamilyMessage(
                room = room,
                text = text,
                myDisplayName = activeDisplayName,
                myAvatarBase64 = activeAvatarBase64,
                replyToId = replyToId,
                replyPreview = replyPreview,
            ).onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun sendFamilyMediaMessage(
        room: FamilyRoom,
        messageType: String,
        bytes: ByteArray,
        mimeType: String,
        durationSec: Int = 0,
        replyToId: String = "",
        replyPreview: String = "",
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.sendFamilyMediaMessage(
                room = room,
                myDisplayName = activeDisplayName,
                myAvatarBase64 = activeAvatarBase64,
                messageType = messageType,
                rawBytes = bytes,
                mimeType = mimeType,
                durationSec = durationSec,
                replyToId = replyToId,
                replyPreview = replyPreview,
            ).onFailure { _actionError.value = it.localizedMessage }
            _isBusy.value = false
        }
    }

    fun loadFamilyMedia(familyId: String, msg: FamilyMessage, onLoaded: ((ByteArray) -> Unit)? = null) {
        val mediaId = msg.mediaId
        if (mediaId.isBlank() || msg.chunkCount <= 0) return
        val cached = _mediaBytesCache.value[mediaId]
        if (cached != null) {
            onLoaded?.invoke(cached)
            return
        }
        if (mediaId in _loadingMediaIds.value) return
        viewModelScope.launch {
            _loadingMediaIds.value = _loadingMediaIds.value + mediaId
            repository.loadFamilyMediaBytes(familyId, mediaId, msg.chunkCount)
                .onSuccess { bytes ->
                    _mediaBytesCache.value = _mediaBytesCache.value + (mediaId to bytes)
                    onLoaded?.invoke(bytes)
                }
                .onFailure { _actionError.value = it.localizedMessage }
            _loadingMediaIds.value = _loadingMediaIds.value - mediaId
        }
    }

    fun toggleReaction(familyId: String, msg: FamilyMessage, emoji: String) {
        viewModelScope.launch {
            repository.toggleFamilyReaction(familyId, msg.id, msg.reactions, emoji)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun deleteOwnMessages(familyId: String, messages: List<FamilyMessage>) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteOwnFamilyMessages(familyId, messages)
                .onFailure { _actionError.value = it.localizedMessage }
            _isBusy.value = false
        }
    }

    fun selectAndPlayTrack(room: FamilyRoom, track: CatalogTrack) {
        val nextMusic = MusicState(
            trackId = track.trackId,
            trackTitle = track.title,
            artist = track.artist,
            playing = true,
            positionSec = 0L,
            updatedByUid = currentUserId,
            updatedByName = activeDisplayName,
        )
        viewModelScope.launch {
            repository.updateFamilyMusic(room, nextMusic)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun selectAndPlayBuiltInTrack(room: FamilyRoom, trackId: String) {
        val builtIn = BuiltInTracks.findById(trackId)
        val nextMusic = MusicState(
            trackId = builtIn.id,
            trackTitle = builtIn.title,
            artist = builtIn.artist,
            playing = true,
            positionSec = 0L,
            updatedByUid = currentUserId,
            updatedByName = activeDisplayName,
        )
        viewModelScope.launch {
            repository.updateFamilyMusic(room, nextMusic)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun togglePlayPause(room: FamilyRoom) {
        val nextMusic = room.music.copy(
            playing = !room.music.playing,
            updatedByUid = currentUserId,
            updatedByName = activeDisplayName,
        )
        viewModelScope.launch {
            repository.updateFamilyMusic(room, nextMusic)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun nextTrack(room: FamilyRoom, availableCatalogTracks: List<CatalogTrack> = catalogTracksStream.value.filter { it.isAllowedInFamily() }) {
        if (availableCatalogTracks.isNotEmpty() &&
            (availableCatalogTracks.any { it.trackId == room.music.trackId } || room.music.trackId.isNotBlank())
        ) {
            val idx = availableCatalogTracks.indexOfFirst { it.trackId == room.music.trackId }
            val next = if (idx >= 0) {
                availableCatalogTracks[(idx + 1) % availableCatalogTracks.size]
            } else {
                availableCatalogTracks.first()
            }
            selectAndPlayTrack(room, next)
            return
        }
        val idx = BuiltInTracks.all.indexOfFirst { it.id == room.music.trackId }
        val nextBuiltIn = BuiltInTracks.all[(idx + 1) % BuiltInTracks.all.size]
        selectAndPlayBuiltInTrack(room, nextBuiltIn.id)
    }

    fun startBuiltInGame(room: FamilyRoom, gameType: String) {
        if (gameType == "TRUTH_OR_DARE") return
        val board = when (gameType) {
            "TIC_TAC_TOE" -> "........."
            "CONNECT_FOUR" -> ".".repeat(42)
            "RPS_DUEL" -> "1|0|0|-|-"
            else -> "{}"
        }
        val nextGame = GameState(
            gameType = gameType,
            gameStatus = "ACTIVE",
            proposedByUid = currentUserId,
            proposedByName = activeDisplayName,
            turnUid = currentUserId,
            board = board,
            winnerUid = "",
            playerOneScore = room.game.playerOneScore,
            playerTwoScore = room.game.playerTwoScore,
        )
        viewModelScope.launch {
            repository.updateFamilyGame(room, nextGame)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun startCatalogGame(room: FamilyRoom, game: CatalogGame) {
        if (!game.isAllowedInFamily()) {
            _actionError.value = "Only family-safe games can run in Family Room."
            return
        }
        val board = when (game.templateType) {
            "HTML_WEB_GAME" -> "${game.gameId}|{}"
            "WORD_SCRAMBLE" -> {
                val word = game.prompts.firstOrNull()?.substringBefore("||")?.trim().orEmpty()
                "${game.gameId}|0|${word.toList().shuffled().joinToString("")}"
            }
            else -> "${game.gameId}|0|READY"
        }
        val nextGame = GameState(
            gameType = game.templateType,
            gameStatus = "ACTIVE",
            proposedByUid = currentUserId,
            proposedByName = activeDisplayName,
            turnUid = currentUserId,
            board = board,
            winnerUid = "",
            playerOneScore = room.game.playerOneScore,
            playerTwoScore = room.game.playerTwoScore,
        )
        viewModelScope.launch {
            repository.updateFamilyGame(room, nextGame)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun closeGame(room: FamilyRoom) {
        val nextGame = GameState(
            gameType = "NONE",
            gameStatus = "IDLE",
            playerOneScore = room.game.playerOneScore,
            playerTwoScore = room.game.playerTwoScore,
        )
        viewModelScope.launch {
            repository.updateFamilyGame(room, nextGame)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun updateFamilyHtmlGameState(room: FamilyRoom, stateJson: String, nextTurnToken: String? = null) {
        val g = room.game
        if (g.gameStatus != "ACTIVE") return
        val nextMember = room.memberUids.firstOrNull { it != currentUserId } ?: currentUserId
        val resolvedTurn = when (nextTurnToken?.trim()) {
            null, "" -> g.turnUid.ifBlank { currentUserId }
            "PARTNER" -> nextMember
            "ME" -> currentUserId
            else -> if (nextTurnToken in room.memberUids) nextTurnToken else g.turnUid.ifBlank { currentUserId }
        }
        val cleanJson = stateJson.ifBlank { "{}" }
        val encoded = if (g.gameType == "HTML_WEB_GAME") {
            val gameId = g.board.substringBefore("|")
            "$gameId|$cleanJson"
        } else cleanJson
        if (encoded.length > 16_384) return
        viewModelScope.launch {
            repository.updateFamilyGame(room, g.copy(board = encoded, turnUid = resolvedTurn))
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun reportFamilyHtmlGameResult(room: FamilyRoom, result: String) {
        val g = room.game
        if (g.gameStatus != "ACTIVE") return
        val cleanResult = result.trim()
        val winner = when {
            cleanResult == "DRAW" -> "DRAW"
            cleanResult == "P1" -> room.ownerUid
            cleanResult == "ME" -> currentUserId
            cleanResult.startsWith("BOT") -> cleanResult.take(64)
            cleanResult in room.memberUids -> cleanResult
            else -> currentUserId
        }
        viewModelScope.launch {
            repository.updateFamilyGame(
                room,
                g.copy(gameStatus = "FINISHED", turnUid = "", winnerUid = winner)
            ).onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun submitFamilyQuizOption(room: FamilyRoom, games: List<CatalogGame>, optionIdx: Int) {
        val g = room.game
        if (g.gameStatus != "ACTIVE" || g.gameType != "COUPLE_QUIZ") return
        val parts = g.board.split("|")
        val gameId = parts.getOrNull(0).orEmpty()
        val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val cg = games.firstOrNull { it.gameId == gameId } ?: return
        val fields = cg.prompts.getOrNull(idx)?.split("||") ?: return
        val isCorrect = optionIdx == (fields.getOrNull(4)?.toIntOrNull() ?: 0)
        val nextIdx = idx + 1
        val isFinished = nextIdx >= cg.prompts.size
        val nextScore = if (isCorrect) g.playerOneScore + 1L else g.playerOneScore
        viewModelScope.launch {
            repository.updateFamilyGame(
                room,
                g.copy(
                    board = if (isFinished) "$gameId|$idx|DONE" else "$gameId|$nextIdx|${if (isCorrect) "CORRECT" else "MISSED"}",
                    gameStatus = if (isFinished) "FINISHED" else "ACTIVE",
                    winnerUid = if (isFinished) currentUserId else "",
                    playerOneScore = nextScore,
                )
            )
        }
    }

    fun submitFamilyScrambleGuess(room: FamilyRoom, games: List<CatalogGame>, guess: String) {
        val g = room.game
        if (g.gameStatus != "ACTIVE" || g.gameType != "WORD_SCRAMBLE") return
        val parts = g.board.split("|")
        val gameId = parts.getOrNull(0).orEmpty()
        val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val cg = games.firstOrNull { it.gameId == gameId } ?: return
        val answer = cg.prompts.getOrNull(idx)?.substringBefore("||")?.trim().orEmpty()
        if (!guess.trim().equals(answer, ignoreCase = true)) {
            _actionError.value = "Not quite — try again!"
            return
        }
        val nextIdx = idx + 1
        val isFinished = nextIdx >= cg.prompts.size
        val nextBoard = if (isFinished) "$gameId|$idx|SOLVED" else {
            val word = cg.prompts.getOrNull(nextIdx)?.substringBefore("||")?.trim().orEmpty()
            "$gameId|$nextIdx|${word.toList().shuffled().joinToString("")}"
        }
        viewModelScope.launch {
            repository.updateFamilyGame(
                room,
                g.copy(
                    board = nextBoard,
                    gameStatus = if (isFinished) "FINISHED" else "ACTIVE",
                    winnerUid = if (isFinished) currentUserId else "",
                    playerOneScore = g.playerOneScore + 1L,
                )
            )
        }
    }

    fun updateFamilyTheme(room: FamilyRoom, theme: CatalogTheme?, fallbackPresetId: String) {
        if (theme != null && !theme.isAllowedInFamily()) {
            _actionError.value = "Adult-tagged themes are blocked in Family Room."
            return
        }
        val targetId = theme?.themeId ?: fallbackPresetId
        viewModelScope.launch {
            repository.updateFamilyTheme(room, targetId)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun postBanner(msg: String) {
        _statusBanner.value = msg
    }

    override fun onCleared() {
        super.onCleared()
        musicEngine.release()
    }
}
