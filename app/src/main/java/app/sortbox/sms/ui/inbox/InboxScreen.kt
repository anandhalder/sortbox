package app.sortbox.sms.ui.inbox

import app.sortbox.sms.ui.tr
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import app.sortbox.sms.ui.chrome.AppNavigationBar
import app.sortbox.sms.ui.chrome.AppScaffold
import app.sortbox.sms.ui.chrome.AppTopAppBar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import app.sortbox.sms.ui.chrome.AppAlertDialog
import app.sortbox.sms.ui.chrome.AppDropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sortbox.core.Category
import app.sortbox.sms.R
import app.sortbox.sms.data.SortedConversation
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import java.text.DateFormat
import java.util.Date

internal val tabOrder = listOf(Category.PERSONAL, Category.TRANSACTIONS, Category.PROMOTIONS, Category.OTP)

internal fun Category.label(): String = when (this) {
    Category.PERSONAL -> "Personal"
    Category.TRANSACTIONS -> "Transactions"
    Category.PROMOTIONS -> "Promotions"
    Category.OTP -> "OTP"
}

internal fun Category.icon(): Int = when (this) {
    Category.PERSONAL -> app.sortbox.sms.R.drawable.ic_tab_personal
    Category.TRANSACTIONS -> app.sortbox.sms.R.drawable.ic_tab_transactions
    Category.PROMOTIONS -> app.sortbox.sms.R.drawable.ic_tab_promotions
    Category.OTP -> app.sortbox.sms.R.drawable.ic_tab_otp
}

/** The header's sections: Messages, Reminders and Finance, all shown in place. */
@Composable
private fun SectionTabs(selectedIndex: Int, onSelect: (Int) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    androidx.compose.material3.PrimaryTabRow(
        selectedTabIndex = selectedIndex,
        containerColor = Color.Transparent,
        contentColor = primary,
        divider = {},
        indicator = {
            // A short bar under the active label rather than one the full tab width.
            Box(
                Modifier.tabIndicatorOffset(selectedIndex)
                    .fillMaxSize()
                    .wrapContentSize(Alignment.BottomCenter)
                    .size(width = 40.dp, height = 3.dp)
                    .background(primary, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
            )
        },
    ) {
        listOf(
            R.drawable.ic_section_messages to "Messages",
            R.drawable.ic_section_reminders to "Reminders",
            R.drawable.ic_section_finance to "Finance",
        ).forEachIndexed { index, (icon, label) ->
            Tab(
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
                selectedContentColor = primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                icon = { Icon(painterResource(icon), contentDescription = null) },
                text = { Text(tr(label), maxLines = 1) },
                modifier = Modifier.testTag("section_$label"),
            )
        }
    }
}

/** One pill in the tab chip bar. */
internal class TabChip(
    val tag: String,
    val label: String,
    val onClick: () -> Unit,
    val isSelected: Boolean = false,
    val unread: Boolean = false,
    val onLongClick: (() -> Unit)? = null,
)

/** Organizer-style row of pill chips that scrolls sideways when there are many tabs. */
@Composable
private fun TabChipBar(chips: List<TabChip>, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        chips.forEach { PillChip(it) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PillChip(chip: TabChip) {
    val shape = RoundedCornerShape(50)
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(shape)
            .then(
                if (chip.isSelected) Modifier.background(colors.primary)
                else Modifier.border(1.dp, colors.outline, shape),
            )
            .combinedClickable(onClick = chip.onClick, onLongClick = chip.onLongClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag(chip.tag),
    ) {
        Text(
            chip.label,
            color = if (chip.isSelected) colors.onPrimary else colors.onSurface,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
        )
        if (chip.unread) {
            Box(
                Modifier.align(Alignment.TopEnd)
                    .offset(x = 9.dp, y = (-3).dp)
                    .size(7.dp)
                    .background(colors.error, androidx.compose.foundation.shape.CircleShape),
            )
        }
    }
}

/** Something you can do to a conversation from its long-press menu. */
data class RowAction(val label: String, val run: (SortedConversation) -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    viewModel: InboxViewModel,
    onOpenConversation: (SortedConversation) -> Unit,
    onNewMessage: () -> Unit,
    onSearch: () -> Unit,
    onArchived: () -> Unit,
    onSpam: () -> Unit,
    onBlockList: () -> Unit,
    onBackup: () -> Unit,
    onParcels: () -> Unit,
    remindersContent: @Composable (PaddingValues) -> Unit,
    financeContent: @Composable (PaddingValues) -> Unit,
    onSettings: () -> Unit,
    starredContent: @Composable (PaddingValues) -> Unit,
    onHidden: () -> Unit,
    onFolders: () -> Unit = {},
    onCleanup: () -> Unit = {},
    lockedTabs: Set<String> = emptySet(),
    onAuthenticate: (title: String, onSuccess: () -> Unit) -> Unit = { _, ok -> ok() },
    bottomTabs: Boolean = false,
    swipeRight: String = "ARCHIVE",
    swipeLeft: String = "READ",
) {
    val state by viewModel.uiState.collectAsState()
    // 0 Messages, 1 Reminders, 2 Finance: each shows in place, under the same header.
    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    // Starred is one more tab of the message list, shown in place like the categories.
    var starredOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = section != 0) { section = 0 }
    var overflowOpen by remember { mutableStateOf(false) }
    var themesOpen by remember { mutableStateOf(false) }
    if (themesOpen) {
        val appSettings = (LocalContext.current.applicationContext as app.sortbox.sms.SortboxApp).container.settings
        val paletteName by appSettings.palette.collectAsState()
        // Picks apply live, so you see each theme behind the dialog as you tap.
        app.sortbox.sms.ui.chrome.AppAlertDialog(
            onDismissRequest = { themesOpen = false },
            title = { Text(tr("Themes")) },
            text = { app.sortbox.sms.ui.chrome.ThemePicker(paletteName, appSettings::setPalette) },
            confirmButton = { TextButton(onClick = { themesOpen = false }) { Text(tr("Done")) } },
        )
    }
    // Multi-select: long-press "Select", then tap rows to add or remove them.
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val currentFolder = state.selectedFolder
    val current = if (currentFolder != null) state.conversationsByFolder[currentFolder].orEmpty()
    else state.conversationsByCategory[state.selectedCategory].orEmpty()
    val currentTabKey = currentFolder?.let { "folder:$it" } ?: state.selectedCategory.name
    // A locked tab stays covered until the fingerprint or screen lock opens it.
    var unlockTick by remember { mutableStateOf(0) }
    val tabLocked = !starredOpen && currentTabKey in lockedTabs && !app.sortbox.sms.security.AppLock.isTabUnlocked(currentTabKey).also { unlockTick }
    val unlockCurrent = {
        onAuthenticate("Open locked tab") {
            app.sortbox.sms.security.AppLock.unlockTab(currentTabKey)
            unlockTick++
        }
    }
    val picked = current.filter { it.threadId in selected }
    LaunchedEffect(current) {
        val visibleIds = current.mapTo(HashSet()) { it.threadId }
        val pruned = selected.intersect(visibleIds)
        if (pruned.size != selected.size) selected = pruned
    }
    // Built-in categories, Starred, the user's own tabs, then a chip to make a new one.
    // A red dot marks a chip that has unread chats, like Organizer.
    val chips = buildList {
        tabOrder.forEach { category ->
            add(
                TabChip(
                    tag = "chip_${category.name}",
                    label = (if (category.name in lockedTabs) "🔒 " else "") + tr(category.label()),
                    isSelected = !starredOpen && currentFolder == null && state.selectedCategory == category,
                    unread = state.conversationsByCategory[category].orEmpty().any { it.unreadCount > 0 },
                    onClick = { starredOpen = false; viewModel.selectCategory(category); selected = emptySet() },
                ),
            )
        }
        add(
            TabChip(
                tag = "chip_STARRED",
                label = tr("Starred"),
                isSelected = starredOpen,
                onClick = { starredOpen = true; selected = emptySet() },
            ),
        )
        state.folders.forEach { folder ->
            add(
                TabChip(
                    tag = "folder_tab",
                    label = (if ("folder:${folder.id}" in lockedTabs) "🔒 " else "") + folder.name,
                    isSelected = !starredOpen && currentFolder == folder.id,
                    unread = state.conversationsByFolder[folder.id].orEmpty().any { it.unreadCount > 0 },
                    onClick = { starredOpen = false; viewModel.selectFolder(folder.id); selected = emptySet() },
                    // Long-press a custom tab to edit its rules, lock it or delete it.
                    onLongClick = onFolders,
                ),
            )
        }
        add(TabChip(tag = "chip_add_tab", label = "+ " + tr("Add tab"), onClick = onFolders))
    }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    if (confirmBulkDelete) {
        AppAlertDialog(
            onDismissRequest = { confirmBulkDelete = false },
            title = { Text("Delete ${picked.size} conversations?") },
            text = { Text(tr("All their messages will be deleted from this phone.")) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAll(picked)
                    selected = emptySet()
                    confirmBulkDelete = false
                }, modifier = Modifier.testTag("bulk_delete_confirm")) { Text(tr("Delete")) }
            },
            dismissButton = { TextButton(onClick = { confirmBulkDelete = false }) { Text(tr("Cancel")) } },
        )
    }

    AppScaffold(
        topBar = {
            Column {
            if (selected.isNotEmpty()) {
                SelectionBar(
                    count = picked.size,
                    onClose = { selected = emptySet() },
                    onSelectAll = { selected = current.mapTo(HashSet()) { it.threadId } },
                    onMarkRead = { viewModel.markAllRead(picked); selected = emptySet() },
                    onArchive = { viewModel.archiveAll(picked); selected = emptySet() },
                    onDelete = { confirmBulkDelete = true },
                    moveTargets = tabOrder.filter { it != state.selectedCategory },
                    onMove = { category -> viewModel.moveAll(picked, category); selected = emptySet() },
                )
            } else {
            AppTopAppBar(
                title = { Text("Sortbox") },
                actions = {
                    IconButton(onClick = onSearch, modifier = Modifier.testTag("search")) {
                        Icon(painterResource(R.drawable.ic_search), contentDescription = "Search")
                    }
                    Box {
                        IconButton(onClick = { overflowOpen = true }, modifier = Modifier.testTag("more")) {
                            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "More options")
                        }
                        AppDropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                            val archivedLabel = if (state.archived.isEmpty()) "Archived" else "Archived (${state.archived.size})"
                            val spamLabel = if (state.spam.isEmpty()) "Spam" else "Spam (${state.spam.size})"
                            DropdownMenuItem(text = { Text(archivedLabel) }, onClick = { overflowOpen = false; onArchived() })
                            DropdownMenuItem(text = { Text(spamLabel) }, onClick = { overflowOpen = false; onSpam() })
                            DropdownMenuItem(
                                text = { Text(tr("Blocked senders and words")) },
                                onClick = { overflowOpen = false; onBlockList() },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Hidden chats")) },
                                onClick = { overflowOpen = false; onHidden() },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Money")) },
                                onClick = { overflowOpen = false; section = 2 },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Starred")) },
                                onClick = { overflowOpen = false; section = 0; starredOpen = true; selected = emptySet() },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Upcoming bills and trips")) },
                                onClick = { overflowOpen = false; section = 1 },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Parcels")) },
                                onClick = { overflowOpen = false; onParcels() },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Backup and restore")) },
                                onClick = { overflowOpen = false; onBackup() },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Clean up")) },
                                onClick = { overflowOpen = false; onCleanup() },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Custom tabs and locks")) },
                                onClick = { overflowOpen = false; onFolders() },
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Themes")) },
                                onClick = { overflowOpen = false; themesOpen = true },
                                modifier = Modifier.testTag("themes"),
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Settings")) },
                                onClick = { overflowOpen = false; onSettings() },
                            )
                        }
                    }
                },
            )
            }
                // Organizer layout: Messages / Reminders / Finance across the header.
                SectionTabs(selectedIndex = section, onSelect = { section = it; selected = emptySet() })
                if (section == 0 && !bottomTabs && selected.isEmpty()) TabChipBar(chips)
            }
        },
        bottomBar = {
            // Category and custom-tab chips sit at the bottom, within thumb reach.
            if (section == 0 && bottomTabs && selected.isEmpty()) {
                Column(Modifier.testTag("bottom_tabs")) {
                    androidx.compose.material3.HorizontalDivider(
                        color = if (app.sortbox.sms.ui.chrome.isGlass) app.sortbox.sms.ui.chrome.glassRim()
                        else MaterialTheme.colorScheme.outlineVariant,
                    )
                    TabChipBar(chips, Modifier.navigationBarsPadding())
                }
            }
        },
        floatingActionButton = {
            // Organizer's round blue compose button.
            if (section == 0) androidx.compose.material3.FloatingActionButton(
                onClick = onNewMessage,
                modifier = Modifier.testTag("new_message"),
                shape = androidx.compose.foundation.shape.CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(painterResource(R.drawable.ic_edit), contentDescription = tr("New message"))
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            // The list runs under the blurred header and footer; padding keeps the ends reachable.
            val listPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 72.dp)
            when (section) {
                1 -> { remindersContent(padding); return@Box }
                2 -> { financeContent(padding); return@Box }
            }
            if (starredOpen) {
                starredContent(listPadding)
                return@Box
            }
            if (tabLocked) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(listPadding).padding(32.dp).testTag("tab_locked"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("This tab is locked", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = unlockCurrent, modifier = Modifier.testTag("unlock_tab")) { Text(tr("Unlock")) }
                }
                return@Box
            }

            val moves = tabOrder.map { category ->
                category to RowAction("Move to ${category.label()}") { viewModel.moveToCategory(it, category) }
            }
            ConversationList(
                contentPadding = listPadding,
                conversations = current,
                emptyText = "Nothing here yet.",
                onOpen = { if (selected.isEmpty()) onOpenConversation(it) else selected = selected.toggle(it.threadId) },
                selection = selected,
                actionsFor = { conversation ->
                    listOf(
                        RowAction("Select") { selected = selected + it.threadId },
                        RowAction(if (conversation.isPinned) "Unpin" else "Pin", viewModel::togglePin),
                    ) +
                    moves.filter { it.first != conversation.category }.map { it.second } + listOf(
                        RowAction("Archive", viewModel::archive),
                        RowAction(if (conversation.isMuted) "Unmute" else "Mute", viewModel::toggleMute),
                        RowAction("Hide chat", viewModel::hide),
                        RowAction("Block sender", viewModel::block),
                    )
                },
                onDelete = viewModel::delete,
                swipe = SwipeConfig(
                    right = swipeRight,
                    left = swipeLeft,
                    run = { action, conversation ->
                        when (action) {
                            "ARCHIVE" -> viewModel.archive(conversation)
                            "READ" -> viewModel.markRead(conversation)
                            "PIN" -> viewModel.togglePin(conversation)
                        }
                    },
                ).takeIf { selected.isEmpty() },
            )
        }
    }
}

/** What a swipe on a chat does; DELETE still asks first. */
class SwipeConfig(val right: String, val left: String, val run: (String, SortedConversation) -> Unit)

internal fun swipeLabel(action: String, conversation: SortedConversation): String = when (action) {
    "ARCHIVE" -> "Archive"
    "READ" -> "Mark read"
    "PIN" -> if (conversation.isPinned) "Unpin" else "Pin"
    "DELETE" -> "Delete"
    else -> ""
}

/**
 * A list of conversations. Tap opens one; long-press shows [actionsFor] plus Delete, which asks
 * for confirmation first because it removes the messages from the phone.
 */
@Composable
fun ConversationList(
    conversations: List<SortedConversation>,
    emptyText: String,
    onOpen: (SortedConversation) -> Unit,
    actionsFor: (SortedConversation) -> List<RowAction>,
    onDelete: (SortedConversation) -> Unit,
    modifier: Modifier = Modifier,
    selection: Set<Long> = emptySet(),
    swipe: SwipeConfig? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    var confirmDelete by remember { mutableStateOf<SortedConversation?>(null) }
    if (conversations.isEmpty()) {
        Text(
            text = emptyText,
            style = MaterialTheme.typography.bodyMedium,
            modifier = modifier.padding(contentPadding).padding(32.dp),
        )
    } else {
        LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
            items(conversations, key = { it.threadId }) { conversation ->
                ConversationRow(
                    modifier = Modifier.animateItem(),
                    conversation = conversation,
                    onClick = { onOpen(conversation) },
                    selected = conversation.threadId in selection,
                    selecting = selection.isNotEmpty(),
                    swipe = swipe?.let { config ->
                        SwipeConfig(config.right, config.left) { action, c ->
                            if (action == "DELETE") confirmDelete = c else config.run(action, c)
                        }
                    },
                    actions = actionsFor(conversation) + RowAction("Delete") { confirmDelete = it },
                )
            }
        }
    }
    confirmDelete?.let { target ->
        AppAlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(tr("Delete conversation?")) },
            text = { Text("All messages with ${target.title} will be deleted from this phone.") },
            confirmButton = {
                TextButton(onClick = { onDelete(target); confirmDelete = null }) { Text(tr("Delete")) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(tr("Cancel")) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conversation: SortedConversation,
    onClick: () -> Unit,
    actions: List<RowAction>,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selecting: Boolean = false,
    swipe: SwipeConfig? = null,
) {
    val offset = remember(conversation.threadId) { Animatable(0f) }
    val currentConversation by rememberUpdatedState(conversation)
    val currentSwipe by rememberUpdatedState(swipe)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val threshold = with(density) { 96.dp.toPx() }
    val unread = conversation.unreadCount > 0
    val weight = if (unread) FontWeight.Bold else FontWeight.Normal
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier = modifier.then(
            if (swipe == null) Modifier else Modifier.pointerInput(conversation.threadId, swipe.right, swipe.left) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val activeSwipe = currentSwipe ?: return@detectHorizontalDragGestures
                        val action = when {
                            offset.value >= threshold -> activeSwipe.right
                            offset.value <= -threshold -> activeSwipe.left
                            else -> "NONE"
                        }
                        if (action != "NONE") activeSwipe.run(action, currentConversation)
                        scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.7f)) }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f) } },
                ) { change, dx ->
                    val next = offset.value + dx
                    // Only move in a direction that has an action.
                    val allowed = (next > 0 && swipe.right != "NONE") || (next < 0 && swipe.left != "NONE")
                    if (allowed) {
                        change.consume()
                        scope.launch { offset.snapTo(next.coerceIn(-threshold * 1.5f, threshold * 1.5f)) }
                    }
                }
            },
        ),
    ) {
        if (swipe != null && offset.value != 0f) {
            val right = offset.value > 0
            val action = if (right) swipe.right else swipe.left
            Box(
                Modifier.matchParentSize().background(
                    if (action == "DELETE") MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                ).padding(horizontal = 24.dp),
                contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Text(
                    swipeLabel(action, conversation),
                    fontWeight = if (kotlin.math.abs(offset.value) >= threshold) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
        ListItem(
            modifier = Modifier.combinedClickable(
                onClick = onClick,
                onLongClick = { if (selecting) onClick() else menuOpen = true },
                onLongClickLabel = "More actions",
            ).testTag(if (selected) "row_selected" else "row")
                .offset { IntOffset(offset.value.toInt(), 0) },
            // Clear rows let the theme's backdrop show; a row being swiped turns opaque so the
            // action underneath only shows where the row has moved away.
            colors = ListItemDefaults.colors(
                containerColor = when {
                    selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (app.sortbox.sms.ui.chrome.isGlass) 0.7f else 1f)
                    offset.value != 0f -> MaterialTheme.colorScheme.surface
                    else -> Color.Transparent
                },
            ),
            // Organizer style: letter avatar, bold name when unread, time and a blue count on the right.
            leadingContent = if (selecting) {
                { androidx.compose.material3.Checkbox(checked = selected, onCheckedChange = { onClick() }) }
            } else {
                {
                    app.sortbox.sms.ui.chrome.Avatar(
                        name = conversation.title,
                        business = !app.sortbox.core.SenderId.parse(conversation.address).isPhoneNumber,
                    )
                }
            },
            headlineContent = {
                Text(
                    text = (if (conversation.isPinned) "📌 " else "") + conversation.title,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            supportingContent = {
                val draft = conversation.draft
                Text(
                    text = if (draft != null) "Draft: $draft" else conversation.snippet,
                    fontWeight = weight,
                    fontStyle = if (draft != null) FontStyle.Italic else FontStyle.Normal,
                    color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = shortTime(conversation.date),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    )
                    if (unread) {
                        Box(
                            Modifier.padding(top = 4.dp)
                                .background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                        ) {
                            Text(
                                if (conversation.unreadCount > 99) "99+" else conversation.unreadCount.toString(),
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            },
        )
        AppDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(tr(action.label)) },
                    onClick = {
                        menuOpen = false
                        action.run(conversation)
                    },
                )
            }
        }
    }
}

private fun Set<Long>.toggle(id: Long): Set<Long> = if (id in this) this - id else this + id

/** Time for today's texts, otherwise a short date such as "21 Dec". */
internal fun shortTime(millis: Long): String {
    val then = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    val now = java.util.Calendar.getInstance()
    val sameDay = then.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) &&
        then.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR)
    return if (sameDay) DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
    else java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(Date(millis))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onMarkRead: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    moveTargets: List<Category>,
    onMove: (Category) -> Unit,
) {
    var moreOpen by remember { mutableStateOf(false) }
    AppTopAppBar(
        title = { Text("$count selected", modifier = Modifier.testTag("selection_count")) },
        navigationIcon = { TextButton(onClick = onClose) { Text("✕") } },
        actions = {
            TextButton(onClick = onMarkRead, modifier = Modifier.testTag("bulk_read")) { Text(tr("Read")) }
            TextButton(onClick = onArchive, modifier = Modifier.testTag("bulk_archive")) { Text(tr("Archive")) }
            Box {
                IconButton(onClick = { moreOpen = true }, modifier = Modifier.testTag("bulk_more")) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "More actions")
                }
                AppDropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                    DropdownMenuItem(text = { Text(tr("Select all")) }, onClick = { moreOpen = false; onSelectAll() })
                    moveTargets.forEach { category ->
                        DropdownMenuItem(text = { Text(tr("Move to ${category.label()}")) }, onClick = { moreOpen = false; onMove(category) })
                    }
                    DropdownMenuItem(text = { Text(tr("Delete")) }, onClick = { moreOpen = false; onDelete() })
                }
            }
        },
    )
}
