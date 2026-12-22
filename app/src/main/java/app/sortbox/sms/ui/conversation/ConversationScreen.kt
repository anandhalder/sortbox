@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.sortbox.sms.ui.conversation

import app.sortbox.sms.ui.tr

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.provider.Telephony
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.shape.RoundedCornerShape
import app.sortbox.sms.ui.chrome.AppAlertDialog
import androidx.compose.material3.AssistChip
import app.sortbox.sms.ui.chrome.AppDropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.zIndex
import app.sortbox.sms.ui.chrome.AppScaffold
import app.sortbox.sms.ui.chrome.AppTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.sortbox.core.OtpExtractor
import app.sortbox.sms.R
import app.sortbox.sms.data.MessageRepository
import app.sortbox.sms.telephony.MessageRow
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
// iMessage-style send: an unhurried glide with a long, soft landing (no bounce).
private const val SEND_FLIGHT_MS = 560
private val SendEase = androidx.compose.animation.core.CubicBezierEasing(0.25f, 0.8f, 0.25f, 1f)
private val SendEaseX = androidx.compose.animation.core.CubicBezierEasing(0.2f, 1f, 0.3f, 1f)

/** Newest message id the list has already reacted to; plain field, not state, on purpose. */
private class SeenNewest(var id: Any?)

@Composable
fun ConversationScreen(
    repository: MessageRepository,
    settings: app.sortbox.sms.settings.Settings,
    threadId: Long,
    address: String,
    initialDraft: String,
    onBack: () -> Unit,
) {
    val viewModel: ConversationViewModel = viewModel(key = "thread-$threadId") {
        ConversationViewModel(repository, threadId, address)
    }
    val title by viewModel.title.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val names by viewModel.names.collectAsState()
    val starredIds by viewModel.starredIds.collectAsState()
    val scheduled by viewModel.scheduled.collectAsState()
    var draft by rememberSaveable(threadId) { mutableStateOf(initialDraft) }
    var scheduleOpen by remember { mutableStateOf(false) }
    if (scheduleOpen) {
        ScheduleDialog(
            onDismiss = { scheduleOpen = false },
            onPick = { at ->
                scheduleOpen = false
                viewModel.schedule(draft, at)
                draft = ""
            },
        )
    }
    var menuOpen by remember { mutableStateOf(false) }
    // "Remind me" on a message: pick when, then it shows in Reminders and notifies then.
    var remindAbout by remember { mutableStateOf<MessageRow?>(null) }
    remindAbout?.let { target ->
        val reminderContext = LocalContext.current
        ScheduleDialog(
            title = "Remind me",
            onDismiss = { remindAbout = null },
            onPick = { at ->
                remindAbout = null
                app.sortbox.sms.reminders.MessageReminders.add(
                    reminderContext, threadId, address, viewModel.title.value, target.body, at,
                )
                android.widget.Toast.makeText(
                    reminderContext,
                    "Reminder set for " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(at)),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            },
        )
    }
    var replyingTo by remember(threadId) { mutableStateOf<MessageRow?>(null) }
    // Where typed text sits on screen; a sent bubble starts its flight from here, as in iMessage.
    var composerAnchor by remember { mutableStateOf(Offset.Unspecified) }
    val screenDensity = androidx.compose.ui.platform.LocalDensity.current
    val bubbleColor by settings.bubbleColor.collectAsState()
    val savedReplies by settings.quickReplies.collectAsState()
    val wallpaper by settings.wallpaper.collectAsState()
    val wallpaperUri by settings.wallpaperUri.collectAsState()
    // Reaction texts are folded into a badge on the message they react to.
    val localReactions by settings.localReactions.collectAsState()
    val folded = remember(messages, localReactions) { foldReactions(messages, localReactions) }
    val isContact by viewModel.isContact.collectAsState()
    var markedSafe by remember(threadId) { mutableStateOf(settings.isMarkedSafe(threadId)) }
    var reportOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    if (reportOpen) {
        ReportSpamDialog(
            sender = address,
            onDismiss = { reportOpen = false },
            onReport = { alsoTrai ->
                reportOpen = false
                val latest = messages.lastOrNull { it.isIncoming }
                viewModel.reportSpam()
                if (alsoTrai && latest != null) reportToTrai(context, latest)
                onBack()
            },
        )
    }
    var confirmDelete by remember { mutableStateOf(false) }
    // Full-screen effects: played over everything, once per message.
    val effectsOn by settings.screenEffects.collectAsState()
    var playing by remember { mutableStateOf<EffectPlay?>(null) }
    val celebrate: (app.sortbox.core.ScreenEffect?) -> Unit = { effect ->
        if (effect != null && settings.screenEffects.value) playing = EffectPlay.of(effect)
    }
    // A new text from them that celebrates something, or a reaction to your message, plays when
    // you see it. Older than two days stays quiet, so opening an old chat doesn't go off.
    val newestIncoming = messages.lastOrNull { it.isIncoming }
    LaunchedEffect(newestIncoming?.id, effectsOn) {
        val msg = newestIncoming ?: return@LaunchedEffect
        if (!effectsOn || msg.id <= settings.effectSeen(threadId)) return@LaunchedEffect
        settings.setEffectSeen(threadId, msg.id)
        if (System.currentTimeMillis() - msg.date > 2 * 24 * 60 * 60_000L) return@LaunchedEffect
        val reaction = app.sortbox.core.Reactions.parse(msg.body)
        playing = when {
            reaction != null -> if (reaction.removed) null else EffectPlay.reaction(reaction.emoji)
            else -> app.sortbox.core.ScreenEffects.forText(msg.body)?.let(EffectPlay::of)
        } ?: playing
    }
    // Restore an unsent draft, and keep whatever is typed when leaving the thread.
    LaunchedEffect(threadId) {
        if (draft.isEmpty()) viewModel.loadDraft()?.let { draft = it }
    }
    val latestDraft by rememberUpdatedState(draft)
    DisposableEffect(threadId) {
        onDispose { viewModel.saveDraft(latestDraft) }
    }
    if (confirmDelete) {
        AppAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Delete conversation?")) },
            text = { Text("All messages with $title will be deleted from this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    draft = ""
                    viewModel.delete()
                    onBack()
                }) { Text(tr("Delete")) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Cancel")) } },
        )
    }

    Box(Modifier.fillMaxSize()) {
    AppScaffold(
        topBar = {
            AppTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        app.sortbox.sms.ui.chrome.Avatar(
                            name = title,
                            business = !app.sortbox.core.SenderId.parse(address).isPhoneNumber,
                            size = 34.dp,
                        )
                        Text(
                            title,
                            maxLines = 1,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "More options")
                        }
                        AppDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text(tr("Archive")) }, onClick = {
                                menuOpen = false
                                viewModel.archive()
                                onBack()
                            })
                            DropdownMenuItem(text = { Text(tr("Block sender")) }, onClick = {
                                menuOpen = false
                                viewModel.block()
                                onBack()
                            })
                            DropdownMenuItem(text = { Text(tr("Report spam")) }, onClick = {
                                menuOpen = false
                                reportOpen = true
                            })
                            DropdownMenuItem(text = { Text(tr("Delete")) }, onClick = {
                                menuOpen = false
                                confirmDelete = true
                            })
                        }
                    }
                },
            )
        },
        bottomBar = {
            val images by viewModel.images.collectAsState()
            val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                uri?.let(viewModel::addImage)
            }
            // Transparent so AppScaffold's blurred footer shows through, with a hairline on top.
            Column(
                modifier = Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            scheduled.forEach { item ->
                ScheduledRow(item.body, item.sendAt, onCancel = { viewModel.cancelScheduled(item.id) })
            }
            if (images.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    images.forEach { uri ->
                        Box {
                            MmsImage(uri, maxWidth = 96.dp)
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.inverseSurface,
                                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                                    .clickable { viewModel.removeImage(uri) },
                            ) {
                                Text(
                                    "✕",
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
            // Suggestions read the conversation, not just the last text: everything they sent since
            // your last reply, plus how you answered similar texts before (the last 300 messages).
            val latest = folded.visible.lastOrNull()
            val suggestions = remember(latest?.id) {
                if (latest == null || !latest.isIncoming) emptyList()
                else app.sortbox.core.SmartReplies.suggest(
                    latest.address,
                    folded.visible.takeLast(300).map {
                        app.sortbox.core.SmartReplies.Turn(it.body, fromMe = !it.isIncoming, at = it.date)
                    },
                )
            }
            val quickReplies by settings.quickReplies.collectAsState()
            val quickReplyUses by settings.quickReplyUses.collectAsState()
            // Business sender IDs (AX-AXISBK) can't take replies, so they get no reply shortcuts.
            val canReply = remember(address) {
                address.split(',').all { app.sortbox.core.SenderId.parse(it.trim()).isPhoneNumber }
            }
            val sendNow: (String) -> Unit = { text ->
                settings.recordQuickReplyUse(text)
                viewModel.send(text, delaySeconds = settings.undoSeconds.value)
                celebrate(app.sortbox.core.ScreenEffects.forText(text))
            }
            var quickSheetOpen by remember { mutableStateOf(false) }
            if (quickSheetOpen) {
                QuickReplySheet(
                    replies = remember(quickReplies, quickReplyUses) { settings.quickRepliesByUse() },
                    onDismiss = { quickSheetOpen = false },
                    onInsert = { reply ->
                        settings.recordQuickReplyUse(reply)
                        draft = if (draft.isBlank()) reply else draft.trimEnd() + " " + reply
                        quickSheetOpen = false
                    },
                    onSend = { reply -> sendNow(reply); quickSheetOpen = false },
                )
            }
            val pending by viewModel.pending.collectAsState()
            pending?.let { item ->
                UndoSendRow(
                    item.originalDraft,
                    item.sendAt,
                    onUndo = {
                        viewModel.undoSend()?.let { undone ->
                            draft = undone.originalDraft
                            replyingTo = undone.replyTarget
                        }
                    },
                )
            }
            replyingTo?.let { target ->
                ReplyPreview(target.body, onCancel = { replyingTo = null })
            }
            if (canReply && suggestions.isNotEmpty() && draft.isEmpty() && images.isEmpty() && replyingTo == null) {
                ReplySuggestions(
                    suggestions = suggestions,
                    onPick = { draft = it },
                    onSend = sendNow,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Attach: a picture, where you are (as a map link), or a contact's number.
                val addText: (String) -> Unit = { text -> draft = if (draft.isBlank()) text else draft.trimEnd() + "\n" + text }
                val pickContact = rememberLauncherForActivityResult(remember { PickPhoneNumber(context.applicationContext) }) { picked ->
                    picked?.let(addText)
                }
                val locationPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions(),
                ) { granted ->
                    if (granted.values.any { it }) shareLocation(context, addText)
                    else android.widget.Toast.makeText(context, "Location permission is needed to share where you are", android.widget.Toast.LENGTH_SHORT).show()
                }
                var attachMenu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { attachMenu = true }, modifier = Modifier.testTag("attach")) {
                        Icon(painterResource(R.drawable.ic_image), contentDescription = "Attach")
                    }
                    AppDropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(tr("Picture")) },
                            onClick = {
                                attachMenu = false
                                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.testTag("attach_picture"),
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Location")) },
                            onClick = {
                                attachMenu = false
                                val perms = arrayOf(
                                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                                )
                                if (perms.any { androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) {
                                    shareLocation(context, addText)
                                } else {
                                    locationPermission.launch(perms)
                                }
                            },
                            modifier = Modifier.testTag("attach_location"),
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Contact")) },
                            onClick = { attachMenu = false; pickContact.launch(Unit) },
                            modifier = Modifier.testTag("attach_contact"),
                        )
                    }
                }
                if (canReply) {
                    IconButton(onClick = { quickSheetOpen = true }, modifier = Modifier.testTag("quick_replies")) {
                        Icon(painterResource(R.drawable.ic_quick_reply), contentDescription = tr("Quick replies"))
                    }
                }
                if (viewModel.sims.size > 1) {
                    val sim by viewModel.selectedSim.collectAsState()
                    var simMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { simMenu = true }) {
                            Text("SIM ${(sim?.slot ?: 0) + 1}")
                        }
                        AppDropdownMenu(expanded = simMenu, onDismissRequest = { simMenu = false }) {
                            viewModel.sims.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        simMenu = false
                                        viewModel.selectSim(option)
                                    },
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.weight(1f).testTag("composer").onGloballyPositioned { field ->
                        // The text starts about 16dp inside the field's left edge.
                        composerAnchor = field.positionInRoot() + with(screenDensity) { Offset(16.dp.toPx(), 4.dp.toPx()) }
                    },
                    placeholder = { Text(tr(if (viewModel.isGroup || images.isNotEmpty()) "MMS message" else "Text message")) },
                    maxLines = 5,
                    // iMessage-style pill with a thin grey outline.
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.outline,
                        unfocusedBorderColor = app.sortbox.sms.ui.chrome.glassRim(),
                        // A see-through pill on the frosted footer.
                        focusedContainerColor = app.sortbox.sms.ui.chrome.glassFill(androidx.compose.ui.graphics.Color.Transparent, 0.5f),
                        unfocusedContainerColor = app.sortbox.sms.ui.chrome.glassFill(androidx.compose.ui.graphics.Color.Transparent, 0.5f),
                    ),
                )
                // The send button grows in with a little bounce once there's something to send.
                val sendScale by animateFloatAsState(
                    targetValue = if (draft.isNotBlank() || images.isNotEmpty()) 1f else 0.7f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "sendScale",
                )
                // Tap sends now; a long press offers effects and sending later.
                val canSend = draft.isNotBlank() || images.isNotEmpty()
                // A picked effect plays for you only; SMS can't carry it, so they see plain text.
                val doSend: (app.sortbox.core.ScreenEffect?) -> Unit = { picked ->
                    val target = replyingTo
                    val rawDraft = draft
                    viewModel.send(
                        if (target != null && rawDraft.isNotBlank()) app.sortbox.core.Quotes.compose(target.body, rawDraft) else rawDraft,
                        delaySeconds = settings.undoSeconds.value,
                        originalDraft = rawDraft,
                        replyTarget = target,
                    )
                    draft = ""
                    replyingTo = null
                    celebrate(picked ?: app.sortbox.core.ScreenEffects.forText(rawDraft))
                }
                var sendMenu by remember { mutableStateOf(false) }
                Box {
                AppDropdownMenu(expanded = sendMenu, onDismissRequest = { sendMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(tr("Send later")) },
                        onClick = { sendMenu = false; scheduleOpen = true },
                        enabled = draft.isNotBlank(),
                    )
                    if (effectsOn) {
                        HorizontalDivider()
                        app.sortbox.core.ScreenEffect.entries.forEach { effect ->
                            DropdownMenuItem(
                                text = { Text("Send with ${effect.label.lowercase()}") },
                                onClick = { sendMenu = false; doSend(effect) },
                                modifier = Modifier.testTag("send_effect_${effect.name}"),
                            )
                        }
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("send")
                        .graphicsLayer {
                            scaleX = sendScale
                            scaleY = sendScale
                        }
                        .clip(CircleShape)
                        .combinedClickable(
                            enabled = canSend,
                            onClickLabel = "Send",
                            onLongClickLabel = "More send options",
                            onClick = { doSend(null) },
                            onLongClick = { sendMenu = true },
                        ),
                ) {
                    // A filled blue circle once there's something to send, grey before that.
                    Box(
                        Modifier.size(36.dp).background(
                            if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            CircleShape,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_send),
                            contentDescription = "Send",
                            tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                }
            }
            }
        },
    ) { padding ->
        // Messages already there when the thread opens appear at once; only new ones animate.
        val shownAtOpen = remember(threadId) { mutableStateOf<Set<Long>?>(null) }
        LaunchedEffect(threadId, messages.isNotEmpty()) {
            if (shownAtOpen.value == null && messages.isNotEmpty()) {
                shownAtOpen.value = messages.mapTo(HashSet()) { it.id }
            }
        }
        val warning = remember(messages.lastOrNull { it.isIncoming }?.id, isContact) {
            messages.lastOrNull { it.isIncoming }?.let { app.sortbox.core.SpamCheck.check(it.address, it.body, isContact) }
        }
        // The list takes the bars' padding as content padding.
        Box(Modifier.fillMaxSize()) {
        if (warning != null && !markedSafe) {
            Box(Modifier.zIndex(1f).padding(top = padding.calculateTopPadding())) {
                SpamBanner(
                    reason = warning.reason,
                    onReport = { reportOpen = true },
                    onSafe = {
                        settings.markSafe(threadId)
                        markedSafe = true
                    },
                )
            }
        }
        Box(Modifier.fillMaxSize()) {
        ChatWallpaper(wallpaper, wallpaperUri)
        // Newest at the bottom, and the list starts scrolled there.
        val listState = rememberLazyListState()
        val visible = folded.visible
        // Like iMessage: when a text arrives or is sent while you're at the bottom, follow it.
        // A lazy list keeps its first visible item in place when one is added before it, which
        // would park the new text off-screen and then need a second, separate scroll. Asking for
        // index 0 in the same pass as the new data keeps the list pinned to the newest text, so
        // the older bubbles slide up via animateItem on the same curve as the send flight.
        val newestId = visible.lastOrNull()?.id
        val seen = remember { SeenNewest(newestId) }
        if (newestId != seen.id) {
            if (listState.firstVisibleItemIndex == 0) listState.requestScrollToItem(0)
            seen.id = newestId
        }
        LaunchedEffect(newestId) {
            // Slightly scrolled up: bring the new text into view.
            if (listState.firstVisibleItemIndex == 1) listState.animateScrollToItem(0)
        }
        // Only your latest text shows Sent / Delivered.
        val lastOutgoingId = visible.lastOrNull { !it.isIncoming }?.id
        // Swiping the chat left slides your bubbles aside and reveals every message's time.
        val reveal = remember(threadId) { Animatable(0f) }
        val revealMax = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            reverseLayout = true,
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 8.dp,
            ),
        ) {
            itemsIndexed(visible.asReversed(), key = { _, m -> m.id }) { reversedIndex, message ->
                val i = visible.lastIndex - reversedIndex
                val previous = visible.getOrNull(i - 1)
                val next = visible.getOrNull(i + 1)
                // iMessage groups a run of texts from the same sender: tight spacing, one tail.
                val firstInGroup = previous == null || !sameRun(previous, message)
                val lastInGroup = next == null || !sameRun(message, next)
                val showHeader = previous == null || message.date - previous.date > 60 * 60_000L
                val isNew = shownAtOpen.value?.contains(message.id) == false
                Column(Modifier.animateItem(
                    fadeInSpec = null,
                    placementSpec = androidx.compose.animation.core.tween(SEND_FLIGHT_MS, easing = SendEase),
                ).padding(top = if (firstInGroup) 10.dp else 2.dp)) {
                if (showHeader) {
                    Text(
                        chatHeader(message.date),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                }
                MessageBubble(
                    message = message,
                    tail = lastInGroup,
                    showStatus = message.id == lastOutgoingId,
                    reveal = reveal,
                    revealMax = revealMax,
                    sendOrigin = { composerAnchor },
                    senderLabel = if (viewModel.isGroup && message.isIncoming && firstInGroup) {
                        names[message.address] ?: names.entries.firstOrNull { (k, _) ->
                            k.filter(Char::isDigit).takeLast(10) == message.address.filter(Char::isDigit).takeLast(10)
                        }?.value ?: message.address
                    } else {
                        null
                    },
                    animateIn = isNew,
                    starred = message.id in starredIds,
                    onToggleStar = { viewModel.toggleStar(message) },
                    onDelete = { viewModel.deleteMessage(message) },
                    onRetry = { viewModel.retry(message) },
                    reactions = folded.reactions[message.id].orEmpty(),
                    bubbleColor = bubbleColor,
                    // Kept on this phone; no text is sent.
                    onReact = { emoji -> settings.toggleReaction(message.id, emoji) },
                    onReply = { replyingTo = message },
                    onRemind = { remindAbout = message },
                    onSaveAsQuickReply = if (!message.isIncoming && message.body.isNotBlank() && message.body.length <= 200 &&
                        message.body.trim() !in savedReplies
                    ) {
                        { settings.addQuickReply(message.body) }
                    } else {
                        null
                    },
                )
                }
            }
        }
        }
        }
    }
    playing?.let { play -> EffectOverlay(play, onDone = { playing = null }) }
    }
}

/**
 * A chat bubble. New bubbles pop in on a spring from the corner nearest their sender, rising
 * from the composer for your own texts and from the left edge for incoming ones.
 */
@Composable
private fun MessageBubble(
    message: MessageRow,
    tail: Boolean,
    showStatus: Boolean,
    reveal: Animatable<Float, AnimationVector1D>,
    revealMax: Float,
    sendOrigin: () -> Offset,
    senderLabel: String?,
    animateIn: Boolean,
    starred: Boolean,
    onToggleStar: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    reactions: List<String>,
    bubbleColor: String,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    modifier: Modifier = Modifier,
    onSaveAsQuickReply: (() -> Unit)? = null,
    onRemind: () -> Unit = {},
) {
    val (ownFill, ownText) = outgoingBubble(bubbleColor)
    // Swipe a bubble to the right to reply to it.
    val swipe = remember(message.id) { Animatable(0f) }
    val swipeScope = androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val trigger = with(density) { 64.dp.toPx() }
    val context = LocalContext.current
    val failed = message.type == Telephony.Sms.MESSAGE_TYPE_FAILED
    val progress = remember(message.id) { Animatable(if (animateIn) 0f else 1f) }
    // For a text you just sent: how far its resting place is from the text field.
    val flies = animateIn && !message.isIncoming
    // Where the flight starts (fixed on screen) and where the bubble's slot is right now. The slot
    // keeps moving while the list scrolls and its neighbours slide, so the flight aims at the
    // live slot every frame instead of a spot measured once; that's what keeps it smooth.
    var flightStart by remember(message.id) { mutableStateOf<Offset?>(null) }
    var slot by remember(message.id) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(message.id) {
        if (animateIn) {
            if (flies) {
                // Wait for the first layout, which tells us where the bubble lands.
                snapshotFlow { flightStart }.first { it != null }
                progress.animateTo(1f, androidx.compose.animation.core.tween(SEND_FLIGHT_MS, easing = SendEase))
            } else {
                // An incoming text pops in from the left with a small bounce.
                progress.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 500f))
            }
        }
    }
    val menuOpenState = remember { mutableStateOf(false) }
    val origin = if (message.isIncoming) TransformOrigin(0f, 1f) else TransformOrigin(1f, 1f)
    // Only the last bubble of a run gets the tail corner.
    val round = 18.dp
    val corner = if (tail) 4.dp else round
    val shape = if (message.isIncoming) {
        RoundedCornerShape(topStart = round, topEnd = round, bottomEnd = round, bottomStart = corner)
    } else {
        RoundedCornerShape(topStart = round, topEnd = round, bottomEnd = corner, bottomStart = round)
    }
    Box(
        modifier = modifier.fillMaxWidth().pointerInput(message.id) {
            // The first movement decides: right replies to this bubble, left reveals times.
            var mode = 0
            detectHorizontalDragGestures(
                onDragStart = { mode = 0 },
                onDragEnd = {
                    if (mode == 1 && swipe.value >= trigger) onReply()
                    swipeScope.launch { swipe.animateTo(0f, spring(dampingRatio = 0.6f)) }
                    swipeScope.launch { reveal.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 300f)) }
                },
                onDragCancel = {
                    swipeScope.launch { swipe.animateTo(0f) }
                    swipeScope.launch { reveal.animateTo(0f) }
                },
            ) { change, dx ->
                change.consume()
                if (mode == 0) mode = if (dx < 0) 2 else 1
                if (mode == 1) {
                    swipeScope.launch { swipe.snapTo((swipe.value + dx).coerceIn(0f, trigger * 1.4f)) }
                } else {
                    swipeScope.launch { reveal.snapTo((reveal.value - dx).coerceIn(0f, revealMax)) }
                }
            }
        },
    ) {
        Text(
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.date)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterEnd).graphicsLayer {
                val r = reveal.value
                alpha = (r / revealMax).coerceIn(0f, 1f)
                translationX = revealMax - r
            },
        )
        if (swipe.value > 8f) {
            Text(
                "↩",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary.copy(alpha = (swipe.value / trigger).coerceIn(0f, 1f)),
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp),
            )
        }
        Column(
            modifier = Modifier
                .align(if (message.isIncoming) Alignment.CenterStart else Alignment.CenterEnd)
                // Your bubbles slide left with the time reveal; incoming ones stay put, as in iMessage.
                .offset {
                    val shift = if (message.isIncoming) 0f else reveal.value
                    androidx.compose.ui.unit.IntOffset((swipe.value - shift).toInt(), 0)
                }
                .widthIn(max = 320.dp)
                .combinedClickable(
                    onClick = { if (failed) onRetry() },
                    onLongClick = { menuOpenState.value = true },
                )
                // Measured before the layer below, so it is the bubble's resting place.
                .then(
                    if (!flies) Modifier else Modifier.onGloballyPositioned { coords ->
                        if (progress.value >= 1f) return@onGloballyPositioned
                        val landing = coords.positionInRoot()
                        slot = landing
                        if (flightStart == null) {
                            val origin0 = sendOrigin()
                            flightStart = if (origin0.isSpecified) origin0 else landing + Offset(0f, with(density) { 72.dp.toPx() })
                        }
                    },
                )
                .graphicsLayer {
                    val p = progress.value
                    if (flies) {
                        // iMessage send: the bubble leaves from where the text was typed and
                        // glides up and across into place, growing slightly as it settles.
                        val start = flightStart
                        if (start == null) {
                            alpha = 0f
                        } else {
                            // Sideways settles first, the rise lingers: a soft arc, not a straight line.
                            val px = SendEaseX.transform(p)
                            val from = start - slot
                            translationX = from.x * (1f - px)
                            translationY = from.y * (1f - p)
                            scaleX = 0.92f + 0.08f * p
                            scaleY = 0.92f + 0.08f * p
                            alpha = 1f
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                    } else {
                        scaleX = 0.5f + 0.5f * p
                        scaleY = 0.5f + 0.5f * p
                        translationY = (1f - p) * 16.dp.toPx()
                        alpha = (p * 2f).coerceIn(0f, 1f)
                        transformOrigin = origin
                    }
                },
            horizontalAlignment = if (message.isIncoming) Alignment.Start else Alignment.End,
        ) {
            AppDropdownMenu(expanded = menuOpenState.value, onDismissRequest = { menuOpenState.value = false }) {
                Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    app.sortbox.core.Reactions.choices.forEach { emoji ->
                        Text(
                            emoji,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { menuOpenState.value = false; onReact(emoji) }
                                .padding(6.dp)
                                .testTag("react_$emoji"),
                        )
                    }
                }
                DropdownMenuItem(text = { Text(tr("Reply")) }, onClick = { menuOpenState.value = false; onReply() })
                DropdownMenuItem(text = { Text(tr(if (starred) "Unstar" else "Star")) }, onClick = { menuOpenState.value = false; onToggleStar() })
                DropdownMenuItem(
                    text = { Text(tr("Remind me")) },
                    onClick = { menuOpenState.value = false; onRemind() },
                    modifier = Modifier.testTag("remind_me"),
                )
                DropdownMenuItem(text = { Text(tr("Copy text")) }, onClick = { menuOpenState.value = false; copyText(context, message.body) })
                onSaveAsQuickReply?.let { save ->
                    DropdownMenuItem(
                        text = { Text(tr("Save as quick reply")) },
                        onClick = {
                            menuOpenState.value = false
                            save()
                            android.widget.Toast.makeText(context, "Saved to quick replies", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("save_quick_reply"),
                    )
                }
                DropdownMenuItem(text = { Text(tr("Delete message")) }, onClick = { menuOpenState.value = false; onDelete() })
            }
            senderLabel?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, bottom = 2.dp),
                )
            }
            message.attachments.filter { it.mimeType.startsWith("image/") }.forEach { picture ->
                MmsImage(picture.uri, modifier = Modifier.padding(bottom = 4.dp))
            }
            if (message.body.isNotBlank() || message.attachments.isEmpty()) {
                val quote = app.sortbox.core.Quotes.split(message.body)
                // Over a glowing theme, incoming bubbles are frosted glass with a bright rim.
                val glass = app.sortbox.sms.ui.chrome.isGlass
                Surface(
                    shape = shape,
                    color = when {
                        failed -> MaterialTheme.colorScheme.errorContainer
                        message.isIncoming -> app.sortbox.sms.ui.chrome.glassFill(MaterialTheme.colorScheme.surfaceVariant, 0.62f)
                        else -> ownFill
                    },
                    contentColor = when {
                        failed -> MaterialTheme.colorScheme.onErrorContainer
                        message.isIncoming -> if (glass) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        else -> ownText
                    },
                    border = if (glass && message.isIncoming && !failed) {
                        androidx.compose.foundation.BorderStroke(1.dp, app.sortbox.sms.ui.chrome.glassRim())
                    } else {
                        null
                    },
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        if (quote != null) {
                            Text(
                                quote.first,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                modifier = Modifier
                                    .padding(bottom = 4.dp)
                                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("quoted"),
                            )
                        }
                        Text(text = quote?.second ?: message.body, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (reactions.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp,
                        shadowElevation = 1.dp,
                        modifier = Modifier.offset(y = (-6).dp).padding(horizontal = 6.dp).testTag("reaction_badge"),
                    ) {
                        Text(reactions.joinToString(""), modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                    }
                }
            }
            if (message.isIncoming) {
                OtpExtractor.extract(message.body)?.let { otp ->
                    AssistChip(onClick = { copyOtp(context, otp) }, label = { Text("Copy $otp") })
                }
            }
            // "Sending…" fades into "Sent" and then "Delivered", under your latest text only.
            // Failed texts always say so; other times are revealed by swiping left.
            // It waits for a sent bubble to land, and grows or shrinks rather than popping, so
            // the previous text's "Delivered" folds away smoothly as the new one arrives.
            val landed by remember(message.id) { derivedStateOf { progress.value >= 1f } }
            val statusText = (if (starred) "★ " else "") + if (showStatus || failed) statusLine(message) else ""
            var lastStatus by remember(message.id) { mutableStateOf(statusText) }
            if (statusText.isNotEmpty()) lastStatus = statusText
            androidx.compose.animation.AnimatedVisibility(
                visible = (showStatus || failed || starred) && (landed || !flies),
                enter = fadeIn(tween(220)) + androidx.compose.animation.expandVertically(tween(260, easing = SendEase)),
                exit = fadeOut(tween(150)) + androidx.compose.animation.shrinkVertically(tween(260, easing = SendEase)),
            ) {
                AnimatedContent(
                    targetState = lastStatus,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                    label = "status",
                ) { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/** Texts from the same sender within two minutes of each other form one run. */
private fun sameRun(a: MessageRow, b: MessageRow): Boolean =
    a.isIncoming == b.isIncoming && a.address == b.address && kotlin.math.abs(b.date - a.date) < 2 * 60_000L

/** Centred time header, iMessage style: "Today 9:41 AM", "Yesterday 8:02 PM", "Mon, 21 Dec 7:15 AM". */
private fun chatHeader(millis: Long): String {
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
    val then = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    val today = java.util.Calendar.getInstance()
    val days = (today.get(java.util.Calendar.YEAR) - then.get(java.util.Calendar.YEAR)) * 365 +
        today.get(java.util.Calendar.DAY_OF_YEAR) - then.get(java.util.Calendar.DAY_OF_YEAR)
    return when (days) {
        0 -> "Today $time"
        1 -> "Yesterday $time"
        else -> java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.getDefault()).format(Date(millis)) + " $time"
    }
}

private fun statusLine(message: MessageRow): String {
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.date))
    if (message.isIncoming) return time
    return when (message.type) {
        Telephony.Sms.MESSAGE_TYPE_OUTBOX, Telephony.Sms.MESSAGE_TYPE_QUEUED -> "Sending…"
        Telephony.Sms.MESSAGE_TYPE_FAILED -> "Not sent. Tap to try again."
        else -> if (message.status == Telephony.Sms.STATUS_COMPLETE) "$time · Delivered" else "$time · Sent"
    }
}

private fun copyOtp(context: Context, otp: String) {
    val clip = ClipData.newPlainText("One-time code", otp)
    clip.description.extras = PersistableBundle().apply {
        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

/** Messages to show, with reaction texts taken out and turned into badges on their targets. */
internal class FoldedMessages(val visible: List<MessageRow>, val reactions: Map<Long, List<String>>)

internal fun foldReactions(messages: List<MessageRow>, local: Map<Long, String> = emptyMap()): FoldedMessages {
    val hidden = HashSet<Long>()
    // Per target, who reacted with what: one reaction per side, like iMessage.
    val byTarget = LinkedHashMap<Long, LinkedHashMap<Boolean, String>>()
    messages.forEachIndexed { index, message ->
        val reaction = app.sortbox.core.Reactions.parse(message.body) ?: return@forEachIndexed
        // Reaction texts you sent with older versions are clutter now; hide them even unmatched.
        if (!message.isIncoming) hidden += message.id
        val target = (index - 1 downTo 0).asSequence().map { messages[it] }
            .firstOrNull { it.id !in hidden && app.sortbox.core.Reactions.matches(reaction.quoted, it.body) }
            ?: return@forEachIndexed
        hidden += message.id
        val sides = byTarget.getOrPut(target.id) { LinkedHashMap() }
        if (reaction.removed) sides.remove(message.isIncoming) else sides[message.isIncoming] = reaction.emoji
    }
    // Your own reactions live on this phone and take the place of any you sent as texts before.
    val present = messages.mapTo(HashSet()) { it.id }
    local.forEach { (id, emoji) ->
        if (id in present) byTarget.getOrPut(id) { LinkedHashMap() }[false] = emoji
    }
    return FoldedMessages(
        visible = messages.filter { it.id !in hidden },
        reactions = byTarget.mapValues { it.value.values.toList() }.filterValues { it.isNotEmpty() },
    )
}

@Composable
private fun ReplyPreview(body: String, onCancel: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp).testTag("reply_preview"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Replying to", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(body, maxLines = 1, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onCancel) { Text("✕") }
    }
}

/** "Sending in 3 s · Undo" while a text waits out its undo window. */
@Composable
private fun UndoSendRow(text: String, sendAt: Long, onUndo: () -> Unit) {
    var left by remember(sendAt) { mutableStateOf(((sendAt - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)) }
    LaunchedEffect(sendAt) {
        while (left > 0) {
            kotlinx.coroutines.delay(250)
            left = ((sendAt - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp).testTag("undo_send_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Sending in $left s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(text, maxLines = 1, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onUndo, modifier = Modifier.testTag("undo_send")) { Text(tr("Undo")) }
    }
}
