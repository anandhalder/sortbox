package app.sortbox.sms.ui.inbox

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sortbox.core.Category
import app.sortbox.sms.data.BlockedKeywordEntity
import app.sortbox.sms.data.BlockedSenderEntity
import app.sortbox.sms.data.MessageRepository
import app.sortbox.sms.data.SortedConversation
import app.sortbox.sms.telephony.DefaultSmsApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class InboxUiState(
    /** The inbox tabs: everything that is neither archived nor spam. */
    val conversationsByCategory: Map<Category, List<SortedConversation>> = emptyMap(),
    val archived: List<SortedConversation> = emptyList(),
    val spam: List<SortedConversation> = emptyList(),
    val hidden: List<SortedConversation> = emptyList(),
    val selectedCategory: Category = Category.PERSONAL,
    /** The custom tab on screen, or null when a built-in tab is. */
    val selectedFolder: Long? = null,
    val folders: List<app.sortbox.sms.data.FolderEntity> = emptyList(),
    val conversationsByFolder: Map<Long, List<SortedConversation>> = emptyMap(),
    val isDefaultSmsApp: Boolean = true,
)

class InboxViewModel(
    private val repository: MessageRepository,
    private val appContext: Context,
) : ViewModel() {

    private val settings = (appContext.applicationContext as app.sortbox.sms.SortboxApp).container.settings
    private val selectedCategory = MutableStateFlow(
        runCatching { Category.valueOf(settings.landingTab.value) }.getOrDefault(Category.PERSONAL),
    )
    private val defaultAppState = MutableStateFlow(true)
    private val selectedFolder = MutableStateFlow<Long?>(null)

    val uiState: StateFlow<InboxUiState> =
        combine(
            repository.observeSortedInbox(),
            selectedCategory,
            defaultAppState,
            selectedFolder,
            repository.observeFolders(),
        ) { conversations, selected, isDefault, folder, folders ->
            val (hidden, visible) = conversations.partition { it.isHidden }
            val (spam, notSpam) = visible.partition { it.isSpam }
            val (archived, inbox) = notSpam.partition { it.isArchived }
            InboxUiState(
                conversationsByCategory = inbox.filter { it.folderId == null }.pinnedFirst().groupBy { it.category },
                conversationsByFolder = inbox.filter { it.folderId != null }.pinnedFirst().groupBy { it.folderId!! },
                folders = folders,
                selectedFolder = folder?.takeIf { id -> folders.any { it.id == id } },
                archived = archived,
                spam = spam,
                hidden = hidden,
                selectedCategory = selected,
                isDefaultSmsApp = isDefault,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InboxUiState())

    val blockedSenders: StateFlow<List<BlockedSenderEntity>> =
        repository.observeBlockedSenders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val blockedKeywords: StateFlow<List<BlockedKeywordEntity>> =
        repository.observeBlockedKeywords().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectFolder(id: Long) { selectedFolder.value = id }

    /** Back to the user's chosen first tab, for a fresh start of the app. */
    fun openLandingTab() {
        selectedFolder.value = null
        selectedCategory.value = runCatching { Category.valueOf(settings.landingTab.value) }.getOrDefault(Category.PERSONAL)
    }

    fun selectCategory(category: Category) {
        selectedFolder.value = null
        selectedCategory.value = category
    }

    fun moveToCategory(conversation: SortedConversation, category: Category) = launch {
        repository.moveToCategory(conversation, category)
    }

    fun archive(conversation: SortedConversation) = launch { conversation.ids().forEach { repository.archive(it) } }

    fun hide(conversation: SortedConversation) = launch { conversation.ids().forEach { repository.setHidden(it, true) } }

    fun unhide(conversation: SortedConversation) = launch { conversation.ids().forEach { repository.setHidden(it, false) } }

    fun toggleMute(conversation: SortedConversation) = launch { conversation.ids().forEach { repository.setMuted(it, !conversation.isMuted) } }

    fun unarchive(conversation: SortedConversation) = launch { conversation.ids().forEach { repository.unarchive(it) } }

    fun block(conversation: SortedConversation) = launch { repository.block(conversation.address, conversation.title) }

    /** "Not spam": unblocks the sender. A blocked word in the text still keeps it in Spam. */
    fun notSpam(conversation: SortedConversation) = launch { repository.unblockAddress(conversation.address) }

    fun unblock(senderKey: String) = launch { repository.unblock(senderKey) }

    fun addKeyword(keyword: String) = launch { repository.addBlockedKeyword(keyword) }

    fun removeKeyword(keyword: String) = launch { repository.removeBlockedKeyword(keyword) }

    fun markAllRead(list: List<SortedConversation>) = launch { list.flatMap { it.ids() }.forEach { repository.markRead(it) } }

    fun archiveAll(list: List<SortedConversation>) = launch { list.flatMap { it.ids() }.forEach { repository.archive(it) } }

    fun deleteAll(list: List<SortedConversation>) = launch { list.flatMap { it.ids() }.forEach { repository.deleteThread(it) } }

    fun moveAll(list: List<SortedConversation>, category: Category) = launch {
        list.forEach { repository.moveToCategory(it, category) }
    }

    fun togglePin(conversation: SortedConversation) = launch {
        conversation.ids().forEach { repository.setPinned(it, !conversation.isPinned) }
    }

    fun markRead(conversation: SortedConversation) = launch { conversation.ids().forEach { repository.markRead(it) } }

    fun delete(conversation: SortedConversation) = launch { conversation.ids().forEach { repository.deleteThread(it) } }

    fun refreshDefaultAppState() {
        defaultAppState.value = DefaultSmsApp.isDefault(appContext)
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

/** Every thread behind a chat; several when a business texts from more than one sender ID. */
internal fun SortedConversation.ids(): List<Long> = mergedThreadIds.ifEmpty { listOf(threadId) }

/** Pinned chats first; the order within each group stays newest first. */
internal fun List<SortedConversation>.pinnedFirst(): List<SortedConversation> = sortedByDescending { it.isPinned }
