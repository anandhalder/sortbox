package app.sortbox.sms.ui.conversation

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sortbox.sms.data.MessageRepository
import app.sortbox.sms.telephony.MessageRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Runs work that must finish even after the chat screen closes. */
private val outliveExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
    android.util.Log.w("ConversationViewModel", "Pending send failed", e)
}
private val outlive = kotlinx.coroutines.CoroutineScope(
    kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO + outliveExceptionHandler,
)

class ConversationViewModel(
    private val repository: MessageRepository,
    private val threadId: Long,
    val address: String,
) : ViewModel() {

    private val _title = MutableStateFlow(address)
    val title: StateFlow<String> = _title.asStateFlow()

    /** Marks the thread read whenever a new message shows up while it is on screen. */
    val messages: StateFlow<List<MessageRow>> =
        repository.observeChat(threadId, address)
            .onEach { rows ->
                rows.filter { it.isIncoming && !it.read }.map { it.threadId }.distinct().forEach { repository.markRead(it) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            repository.contactName(address)?.let {
                _title.value = it
                _isContact.value = true
            }
            if (isGroup) {
                _names.value = address.split(',').associateWith { repository.contactName(it) ?: it }
            }
            repository.markRead(threadId)
        }
    }

    /** Active SIMs; the picker only shows when there are two or more. */
    val sims = repository.simCards()

    private val _selectedSim = MutableStateFlow(
        sims.firstOrNull { it.subscriptionId == app.sortbox.sms.telephony.SimCards.defaultSubscriptionId() }
            ?: sims.firstOrNull(),
    )
    val selectedSim: StateFlow<app.sortbox.sms.telephony.SimCard?> = _selectedSim.asStateFlow()

    fun selectSim(sim: app.sortbox.sms.telephony.SimCard) {
        _selectedSim.value = sim
    }

    /** A group text: several recipients, sent as MMS. */
    val isGroup: Boolean = ',' in address

    /** Pictures picked for the next message. */
    private val _images = MutableStateFlow<List<Uri>>(emptyList())
    val images: StateFlow<List<Uri>> = _images.asStateFlow()

    fun addImage(uri: Uri) { _images.value = _images.value + uri }

    fun removeImage(uri: Uri) { _images.value = _images.value - uri }

    /** Names of the people in a group, for the label above their bubbles. */
    private val _names = MutableStateFlow<Map<String, String>>(emptyMap())
    val names: StateFlow<Map<String, String>> = _names.asStateFlow()

    /** A text waiting out its Undo window. */
    data class PendingSend(
        val text: String,
        val images: List<Uri>,
        val subscriptionId: Int?,
        val sendAt: Long,
        val originalDraft: String = text,
        val replyTarget: MessageRow? = null,
    )

    private val _pending = MutableStateFlow<PendingSend?>(null)
    val pending: StateFlow<PendingSend?> = _pending.asStateFlow()
    private var pendingJob: kotlinx.coroutines.Job? = null
    private val sendMutex = kotlinx.coroutines.sync.Mutex()

    /** Sends now, or after [delaySeconds] with a chance to undo. */
    fun send(
        body: String,
        delaySeconds: Int = 0,
        originalDraft: String = body,
        replyTarget: MessageRow? = null,
    ) {
        val text = body.trim()
        val images = _images.value
        if (text.isEmpty() && images.isEmpty()) return
        val subscriptionId = if (sims.size > 1) _selectedSim.value?.subscriptionId else null
        _images.value = emptyList()
        flushPending()
        if (delaySeconds <= 0) {
            viewModelScope.launch { deliver(PendingSend(text, images, subscriptionId, 0, originalDraft, replyTarget)) }
            return
        }
        val item = PendingSend(text, images, subscriptionId, System.currentTimeMillis() + delaySeconds * 1000L, originalDraft, replyTarget)
        _pending.value = item
        viewModelScope.launch { repository.saveDraft(threadId, "") }
        pendingJob = viewModelScope.launch {
            kotlinx.coroutines.delay(delaySeconds * 1000L)
            if (_pending.value === item) {
                _pending.value = null
                deliver(item)
            }
        }
    }

    /** Stops the waiting text and hands it back for editing. */
    fun undoSend(): PendingSend? {
        val item = _pending.value ?: return null
        pendingJob?.cancel()
        _pending.value = null
        _images.value = item.images
        return item
    }

    /** Sends a waiting text straight away, e.g. when another one is sent or the screen closes. */
    private fun flushPending() {
        val item = _pending.value ?: return
        pendingJob?.cancel()
        _pending.value = null
        outlive.launch { deliver(item) }
    }

    private suspend fun deliver(item: PendingSend) {
        sendMutex.lock()
        try {
            if (item.images.isNotEmpty()) {
                repository.sendMms(address, item.text, item.images, item.subscriptionId)
            } else {
                repository.send(address, item.text, item.subscriptionId)
            }
            repository.saveDraft(threadId, "")
        } finally {
            sendMutex.unlock()
        }
    }

    override fun onCleared() {
        // Leaving the chat doesn't cancel a text that was sent with Undo.
        flushPending()
    }

    val starredIds: StateFlow<Set<Long>> =
        repository.observeStarredIds().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val scheduled: StateFlow<List<app.sortbox.sms.data.ScheduledMessageEntity>> =
        repository.observeScheduled(threadId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun toggleStar(message: MessageRow) = viewModelScope.launch {
        if (message.id in starredIds.value) repository.unstar(message.id) else repository.star(message)
    }

    fun deleteMessage(message: MessageRow) = viewModelScope.launch { repository.deleteMessage(message) }

    /** Queues the text for [sendAt]; pictures can't be scheduled yet, so they stay in the box. */
    fun schedule(body: String, sendAt: Long) {
        val text = body.trim()
        if (text.isEmpty()) return
        val subscriptionId = if (sims.size > 1) _selectedSim.value?.subscriptionId else null
        viewModelScope.launch {
            repository.schedule(threadId, address, text, sendAt, subscriptionId)
            repository.saveDraft(threadId, "")
        }
    }

    fun cancelScheduled(id: Long) = viewModelScope.launch { repository.cancelScheduled(id) }

    suspend fun loadDraft(): String? = repository.draft(threadId)

    fun saveDraft(body: String) {
        viewModelScope.launch { repository.saveDraft(threadId, body) }
    }

    /** True once the thread's address matches a saved contact. */
    private val _isContact = MutableStateFlow(false)
    val isContact: StateFlow<Boolean> = _isContact.asStateFlow()

    /** Reports the sender: blocks them so their texts go to Spam. */
    fun reportSpam() = viewModelScope.launch { repository.block(address, _title.value) }

    fun archive() = viewModelScope.launch { repository.archive(threadId) }

    fun block() = viewModelScope.launch { repository.block(address, _title.value) }

    fun delete() = viewModelScope.launch { repository.deleteThread(threadId) }

    fun retry(message: MessageRow) {
        viewModelScope.launch { repository.retry(message) }
    }
}
