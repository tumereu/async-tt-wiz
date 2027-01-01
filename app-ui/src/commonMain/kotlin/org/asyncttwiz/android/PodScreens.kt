package org.asyncttwiz.android

import org.asyncttwiz.appui.BackHandler
import org.asyncttwiz.appui.LeaveScreenBackHandler
import org.asyncttwiz.appui.ScreenBackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.screenOrientation
import org.asyncttwiz.appui.ScreenOrientation
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.appui.edgeToEdgeDialogProperties

@Composable
fun PodsDestination(controller: PodController, accountId: String, navigation: (() -> Unit)?,
    lobby: LobbyController?, manageCubes: () -> Unit, mainMenu: (() -> Unit)? = null) {
    val state = controller.state
    // DRF-141: Prepare cube covers the pod screen until Done or Back.
    if (controller.cubePreparation.state.open) { PodCubePreparationScreen(controller.cubePreparation); return }
    val pickTab = state.detail?.phase == PodPhase.DRAFTING && state.tab == PodTab.DRAFT
    val playScreen = state.detail?.phase?.let { it != PodPhase.SETUP } == true
    val pickMessages = remember { SnackbarHostState() }
    LaunchedEffect(pickTab, state.error, state.notice, state.uncertain) {
        if (pickTab) (state.error ?: state.notice ?: "Request not confirmed".takeIf { state.uncertain })?.let {
            val result = pickMessages.showSnackbar(it, actionLabel = "Retry".takeIf { state.uncertain })
            if (result == SnackbarResult.ActionPerformed) controller.retry()
        }
    }
    DisposableEffect(controller) { onDispose { controller.flushSetup(leaving = true) } }
    LaunchedEffect(controller, state.selected) { controller.shown() }
    // The pod list and the open pod are read again every 10 s while shown with the app in front, on the main thread's clock
    WhileInFront(controller, state.selected) { controller.watch(state.selected?.let { "pod $it" } ?: "pod list") }
    // DRF-239: an open pod's picks count as seen only while its screen is in front; coming to the front tells what happened since
    WhileInFront(controller, state.selected) { state.selected?.let(controller::inFront) ?: {} }
    // DRF-170: an open pod's chat is read again every few seconds
    state.selected?.let { PodChatRefresh(controller.chat, it, state.chatOpen, "pod screen") }
    LaunchedEffect(state.selected, state.setup?.revision, state.uncertain) {
        if (state.setup != null) { delay(600); controller.flushSetup() }
    }
    ScreenBackHandler(state.selected != null || state.creating != null) { controller.back() }
    // WEB-004: in the browser Esc leaves the draft as Back does, once nothing is open over it
    LeaveScreenBackHandler(pickTab) { controller.back() }
    Box(Modifier.fillMaxSize()) {
        // WEB-038 (owner playtest 2026-11-16): on the desktop layout the pods list, New pod and a pod's setup keep a readable width
        // centred in their room; a started pod (or one still loading) takes the whole room
        val readable = state.creating != null || state.selected == null || state.detail?.phase == PodPhase.SETUP
        Column((if (readable) Modifier.desktopReadable() else Modifier).fillMaxSize()) {
            if (!playScreen) ScreenHeader(if (state.creating != null) "New pod" else state.detail?.name ?: "Pods", navigation) {
                if (state.selected == null && state.creating == null) {
                    ScreenCreateAction("New pod", "add", { controller.newPod() }, Modifier.testTag("new-pod"))
                } else if (state.creating != null) {
                    PodPresetsButton(controller.presets)
                } else {
                    state.detail?.let {
                        if (it.phase == PodPhase.SETUP && it.creator.accountId == accountId && !state.choosingMember)
                            PodPresetsButton(controller.presets, enabled = !state.uncertain)
                        PodChatButton(controller, it.id, accountId)
                        PodOverflow(controller, it.creator.accountId == accountId, it.phase,
                            startNow = it.pendingInvitations.isNotEmpty() && podCanStart(it))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.creating != null -> NewPodScreen(controller)
                    state.selected != null -> InitialLoadArea(state.detail != null, failed = state.error != null,
                        retry = { controller.refresh(requested = true) }, loading = state.loading) {
                        state.detail?.let { detail ->
                            Column(Modifier.fillMaxSize()) {
                                if (detail.phase == PodPhase.SETUP) PodMemberStrip(detail)
                                if (state.choosingMember && lobby != null) PodChooseMember(controller, lobby, detail)
                                else if (detail.phase == PodPhase.SETUP) PodSetupScreen(controller, detail, accountId, lobby)
                                else PodDraftScreen(controller, detail, accountId, lobby, navigation, mainMenu)
                            }
                        }
                    }
                    else -> PodsList(state, accountId, controller::open, controller::respond) { controller.refresh(requested = true) }
                }
                if (!pickTab) {
                    FloatingTransientError(state.error ?: state.notice, controller::dismissError, Modifier.align(Alignment.BottomCenter))
                    if (state.uncertain) ScreenIconButton("Retry pod request", "refresh", controller::retry,
                        Modifier.align(Alignment.BottomEnd), enabled = !state.loading)
                }
                lobby?.let { PodChallengeFeedback(it.state, it::retryPodChallenge, it::dismissSessionError, Modifier.matchParentSize()) }
            }
        }
        if (pickTab) SnackbarHost(pickMessages, Modifier.align(Alignment.BottomCenter))
    }
    if (controller.presets.state.open) PodPresetsDialog(controller.presets)
    // DRF-170: the pod's chat as a side panel, as the table's (LOB-066)
    val chatPod = state.detail?.takeIf { state.chatOpen && it.id == state.selected }
    if (chatPod != null) {
        androidx.compose.ui.window.Dialog(onDismissRequest = controller::closeChat, properties = edgeToEdgeDialogProperties()) {
            val landscape = screenOrientation() == ScreenOrientation.LANDSCAPE
            Box(Modifier.fillMaxSize()) {
                PodChatPanel(controller.chat, chatPod.id, accountId,
                    chatPod.members.firstOrNull { it.account.accountId == accountId }?.account?.username ?: "You",
                    controller::closeChat, Modifier.align(Alignment.CenterEnd).fillMaxWidth(if (landscape) .5f else 1f))
            }
        }
    }
    if (controller.setPicker.state.open) {
        val target = controller.setPicker.state.target
        if (controller.setPicker.state.pool != null) PodPoolDialog(controller)
        else if (target == null) PodSourcePickerDialog(controller, manageCubes)
        else PodPackSetDialog(controller, target, state.creating?.settings ?: state.setup?.settings ?: state.detail?.settings ?: DraftSettings())
    }
    if (state.confirmation != null && state.detail != null) {
        val action = state.confirmation
        ScreenDialog(controller::dismissConfirmation, title = when (action) {
            PodConfirmation.DESTROY -> "Destroy pod"
            PodConfirmation.LEAVE -> "Leave pod"
            PodConfirmation.CANCEL -> "Cancel draft"
            PodConfirmation.SUBMIT -> "Submit deck"
            PodConfirmation.START -> "Start now"
        }, actions = {
            DialogCancelButton(when (action) {
                PodConfirmation.DESTROY, PodConfirmation.LEAVE -> "Keep pod"
                PodConfirmation.CANCEL -> "Keep draft"
                PodConfirmation.SUBMIT, PodConfirmation.START -> "Cancel"
            }, controller::dismissConfirmation, enabled = !state.uncertain && state.pending == 0)
            DialogMainButton(if (state.uncertain) "Retry" else when (action) {
                PodConfirmation.DESTROY -> "Destroy"
                PodConfirmation.LEAVE -> "Leave"
                PodConfirmation.CANCEL -> "Cancel draft"
                PodConfirmation.SUBMIT -> "Submit"
                PodConfirmation.START -> "Start now"
            }, if (state.uncertain) controller::retry else controller::confirm,
                enabled = !state.loading && (state.pending == 0 || state.uncertain), danger = action != PodConfirmation.SUBMIT && action != PodConfirmation.START,
                icon = if (state.uncertain) "refresh" else when (action) {
                    PodConfirmation.DESTROY -> "delete"
                    PodConfirmation.LEAVE -> "logout"
                    PodConfirmation.CANCEL -> "cancel"
                    PodConfirmation.SUBMIT -> "send"
                    PodConfirmation.START -> "start"
                })
        }) {
            Text(podConfirmationText(action, state.detail))
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    // DRF-308 (owner, 2026-11-22): the creator confirms removing a member, named
    val removing = state.removing
    if (removing != null && state.detail != null) {
        ScreenDialog(controller::dismissRemoval, Modifier.testTag("pod-remove-dialog"), title = "Remove member", actions = {
            DialogCancelButton("Cancel", controller::dismissRemoval)
            DialogMainButton("Remove", controller::confirmRemoval, Modifier.testTag("pod-remove-confirm"), danger = true, icon = "logout")
        }) {
            Text(podRemovalText(removing, state.detail))
        }
    }
}

/** DRF-308: the removal's confirmation, naming the member and the pod. */
fun podRemovalText(member: AccountIdentity, detail: PodDetail) = "Remove ${member.username} from ${detail.name}?"

/** Available even when the original pod or opponent can no longer be opened. */
@Composable
fun PodChallengeFeedback(state: LobbyState, retry: () -> Unit, dismiss: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier) {
        if (state.retryPodChallenge) {
            HoldTip("Retry challenge", Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                FilledTonalIconButton(retry, enabled = !state.mutating) { EntryIcon("Retry challenge", "refresh") }
            }
        }
        FloatingTransientError(state.error, dismiss, Modifier.align(Alignment.BottomCenter))
    }
}

/** The pod's ⋮ menu; with a started pod's [info] (DRF-076, DRF-341) its first row opens Pod info. */
@Composable
private fun PodOverflow(controller: PodController, creator: Boolean, phase: PodPhase, compact: Boolean = false,
    startNow: Boolean = false, info: PodDetail? = null) {
    var expanded by remember { mutableStateOf(false) }
    var showingInfo by remember { mutableStateOf(false) }
    Box {
        if (compact) HoldTip("Pod actions") { IconButton({ expanded = true }, Modifier.size(32.dp)) { EntryIcon("Pod actions", "more") } }
        else ScreenIconButton("Pod actions", "more", { expanded = true })
        DropdownMenu(expanded, { expanded = false }) {
            // DRF-341 (owner, 2026-12-04): Pod info first
            if (info != null) DropdownMenuItem(text = { Text("Pod info") }, modifier = Modifier.testTag("pod-info"), onClick = {
                expanded = false; showingInfo = true
            })
            // Starting is otherwise "Start when everyone accepts" while invitations are pending.
            if (creator && phase == PodPhase.SETUP && startNow) DropdownMenuItem(text = { Text("Start now") }, onClick = {
                expanded = false; controller.requestConfirmation(PodConfirmation.START)
            })
            if (creator && phase == PodPhase.DRAFTING) DropdownMenuItem(text = { Text("Cancel draft") }, onClick = {
                expanded = false; controller.requestConfirmation(PodConfirmation.CANCEL)
            })
            DropdownMenuItem(text = { Text(if (creator) "Destroy" else "Leave") }, onClick = {
                expanded = false; controller.requestConfirmation(if (creator) PodConfirmation.DESTROY else PodConfirmation.LEAVE)
            })
        }
    }
    if (showingInfo && info != null) PodInfoDialog(info, controller.setPicker.state::set) { showingInfo = false }
}

/** DRF-170: the pod screens' chat button, a dot on it while the pod's chat holds messages of other members you haven't read. */
@Composable
private fun PodChatButton(controller: PodController, podId: String, accountId: String) {
    val unread = controller.chat.views[podId]?.unread(accountId) ?: 0
    Box {
        HoldTip("Pod chat") {
            IconButton(controller::openChat, Modifier.size(48.dp).testTag("pod-chat-button")
                .semantics { stateDescription = if (unread > 0) "$unread unread messages" else "" }) { EntryIcon("Pod chat", "chat") }
        }
        if (unread > 0) UnreadDot(Modifier.align(Alignment.TopEnd).padding(10.dp).testTag("pod-chat-unread"))
    }
}

/** A small dot in the other player's colour: unread chat messages (LOB-066, DRF-170). */
@Composable
fun UnreadDot(modifier: Modifier = Modifier) {
    Box(modifier.size(6.dp).background(OpponentTableColor, CircleShape))
}

@Composable
fun PodsList(state: PodState, accountId: String?, open: (String) -> Unit, respond: (String, Boolean) -> Unit,
    refresh: () -> Unit) {
    InitialLoadArea(state.loaded, failed = state.error != null, retry = refresh, loading = state.loading) {
        // DRF-012: one list in the shared pod order (DRF-013), invitations answered in place.
        val entries = orderedPods(state.pods, state.invitations)
        val stackWidth = podStackWidth(state.pods, accountId)
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("MY PODS (${state.pods.size})", style = MaterialTheme.typography.labelLarge)
                if (entries.isEmpty()) Text("No pods yet")
            }
            items(entries, key = { if (it.invitation != null) "invitation:${it.id}" else it.id }) { entry ->
                val invitation = entry.invitation
                val pod = entry.pod
                // An entry is a pod or an invitation to one
                if (invitation == null) {
                    if (pod != null) PodRow(pod, accountId, { open(entry.id) }, stackWidth = stackWidth, chatUnread = pod.chatUnread)
                    else Faults.report("PodScreens", "pod entry without a pod or invitation", mapOf("entry" to entry.id))
                }
                else OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(invitation.name, fontWeight = FontWeight.Bold)
                        // DRF-012 (owner, 2026-12-04): what the pod drafts, under its name
                        if (invitation.source.isNotBlank()) Text(invitation.source, Modifier.testTag("pod-invitation-source"),
                            style = MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Avatar(invitation.creator); Text(invitation.creator.username)
                        }
                        // DRF-264: a Custom booster invitation tells its passes before accepting
                        if (invitation.mode == DraftMode.CUSTOM_BOOSTER) Text("Custom booster: ${podPassesSummary(invitation.passes)}",
                            Modifier.testTag("pod-invitation-passes"), style = MaterialTheme.typography.bodySmall)
                        // DRF-287: an Arena invitation tells its format before accepting
                        invitation.arena?.takeIf { invitation.mode == DraftMode.ARENA }?.let { format ->
                            Text(podArenaFormat(format), Modifier.testTag("pod-invitation-format"), style = MaterialTheme.typography.bodySmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScreenButton({ respond(invitation.podId, true) }, enabled = state.pending == 0) { ButtonLabel("ready", "Accept") }
                            ScreenOutlinedButton({ respond(invitation.podId, false) }, enabled = state.pending == 0) { ButtonLabel("close", "Decline") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PodRow(pod: PodSummary, accountId: String?, open: () -> Unit, modifier: Modifier = Modifier, quick: Boolean = false,
    stackWidth: Dp = podStackWidth(listOf(pod), accountId), chatUnread: Int = 0) {
    val highlighted = pod.attention == PodAttention.YOUR_PICK
    val fill = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    Surface(onClick = open, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = fill,
        border = BorderStroke(1.dp, if (highlighted) MaterialTheme.colorScheme.primary else ScreenBorder)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // DRF-012: the side menu's compact stack of the other members (LOB-018).
            AvatarStack(podNavigationAvatars(pod.members, accountId), ring = fill, width = stackWidth)
            Column(Modifier.weight(1f)) {
                // DRF-012 (owner, 2026-11-30): while the pod's chat holds messages of other members you haven't read, the chat
                // bubble every game and pod row has right after its name
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(pod.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold)
                    UnreadChatMark(chatUnread, pod.id)
                }
                Text(if (quick) "Your pick" else podStatus(pod), style = MaterialTheme.typography.bodySmall)
            }
            EntryIcon(null, "chevron")
        }
    }
}

/** DRF-161: a chosen cube's (known from the cube list) or set's Automatum support; a pack grid's (DRF-177) is every one
 * of its sets', the cards none of them can play together. */
private fun podSourceSupport(controller: PodController, cubeId: String?, setCode: String?, packs: List<String> = listOfNotNull(setCode)): CardListSupport? {
    cubeId?.let { id -> return controller.state.cubes.find { it.id == id }?.automatum }
    val supports = packs.ifEmpty { listOfNotNull(setCode) }.distinct().map { controller.setPicker.state.support(it) ?: return null }
    return supports.firstOrNull()?.let { first -> if (supports.size == 1) first else first.copy(byHand = supports.flatMap { it.byHand }.distinct()) }
}

/** The pack grid (DRF-177) of the set pod form being shown: its sets from the card records, editable and switchable
 * between one set and mixed packs when [editable]. */
private fun podPackGridUi(controller: PodController, packs: List<String>, editable: Boolean): PodPackGridUi? =
    packs.takeIf { it.isNotEmpty() }?.let { PodPackGridUi(it, controller.setPicker.state::set, controller::choosePacks.takeIf { editable },
        controller.packMixing(it), controller::togglePackMixing.takeIf { editable }, { controller.toggleChaos() }.takeIf { editable }) }

@Composable
private fun NewPodScreen(controller: PodController) {
    val state = controller.state
    val draft = state.creating ?: return
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val source = state.sourcePreview ?: draft.set?.podSource() ?: state.cubes.find { it.id == draft.cubeId }?.let { PodSource(it.name, it.totalCopies) }
            val setCode = draft.set?.code.takeIf { draft.cubeId == null }
            LaunchedEffect(setCode) { if (setCode != null) controller.setPicker.loadSupport() }
            val packs = draft.formPacks
            val support = if (state.sourcePreview != null) null else podSourceSupport(controller, draft.cubeId, setCode, draft.packs)
            PodSettingsForm(draft.name, draft.settings, source, 2, true, controller::newName, controller::chooseSet,
                controller::newSettings, controller::reroll, automatum = support,
                grid = podPackGridUi(controller, packs, state.sourcePreview == null))
            // I-D52 (DRF-161): a source Automatum can't play fully can't start a pod.
            if (support?.supported == false) Text(AUTOMATUM_SOURCE_BLOCKED, Modifier.testTag("automatum-blocked"),
                color = MaterialTheme.colorScheme.error)
            // DRF-319 (owner 2026-11-26): the Game settings every game started from the pod begins with, at the form's end
            // DRF-342 (owner, 2026-12-14): the match length, chosen here only
            PodGameSettingsCard(draft.settings.gameSettings, true, draft.bestOf, controller::newBestOf) { value ->
                controller.newSettings { it.copy(gameSettings = value) } }
        }
        Button(controller::create, Modifier.fillMaxWidth().padding(horizontal = 8.dp), enabled = (draft.cubeId != null || draft.set != null) && draft.name.isNotBlank() &&
            draft.settings.let { it.validate(it.seats(2)) }.isEmpty() && state.pending == 0 && !state.uncertain && state.sourcePreview == null &&
            podSourceSupport(controller, draft.cubeId, draft.set?.code, draft.packs)?.supported != false) { ButtonLabel("add", "Create") }
    }
}

@Composable
private fun PodMemberStrip(detail: PodDetail) {
    Row(Modifier.fillMaxWidth().testTag("pod-member-strip").horizontalScroll(rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        detail.members.forEach { member ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(member.account)
                Text(member.account.username, style = MaterialTheme.typography.labelMedium)
                Text(podMemberStatus(member, detail.phase, detail.settings.mode), style = MaterialTheme.typography.labelSmall,
                    color = if (member.packsWaiting > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // DRF-297: the setup's bot seats after the members; DRF-314: with the warning where they pick without card ratings
        val warning = podBotWarning(detail.source)
        podSetupBots(detail.settings).forEach { bot ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (warning != null) PodBotAvatarWarning(warning, 32.dp) { Avatar(bot) } else Avatar(bot)
                Text(bot.username, style = MaterialTheme.typography.labelMedium)
                Text("bot", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    HorizontalDivider()
}

@Composable
private fun PodSetupScreen(controller: PodController, detail: PodDetail, accountId: String, lobby: LobbyController?) {
    val state = controller.state
    val creator = detail.creator.accountId == accountId
    val enabled = creator
    val edit = state.setup
    val settings = edit?.settings ?: detail.settings
    val source = state.sourcePreview ?: detail.source
    LaunchedEffect(detail.id, creator) { if (creator) controller.loadCubes() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val setCode = edit?.set?.code ?: source.setCode.takeIf { edit?.cubeId == null && source.kind == PodSourceKind.SET }
        LaunchedEffect(detail.id, setCode) { if (setCode != null) controller.setPicker.loadSupport() }
        // DRF-177: the pod's pack grid (the setup edit's predicted source holds an edited one)
        val packs = if (setCode == null) emptyList() else edit?.set?.let { listOf(it.code) }
            ?: source.packSets.ifEmpty { listOf(setCode) }.let { PodPackGrid.normalize(it, settings) }
        val support = if (state.sourcePreview != null) null else podSourceSupport(controller, edit?.cubeId, setCode, packs)
        PodSettingsForm(edit?.name ?: detail.name, settings, source, detail.members.size, enabled,
            { controller.editSetup(name = it) }, controller::chooseSet, controller::editSettings, automatum = support,
            grid = podPackGridUi(controller, packs, enabled && state.sourcePreview == null && !state.uncertain))
        val unsupported = support?.supported == false
        // DRF-141: the creator moves this pod's cards between the cube's Main and Maybe before drafting.
        if (creator && source.kind == PodSourceKind.CUBE && state.sourcePreview == null && edit?.cubeId == null && edit?.set == null)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ScreenOutlinedButton({ controller.cubePreparation.open(detail.id) }, Modifier.testTag("prepare-cube"),
                    enabled = state.pending == 0 && !state.uncertain) {
                    EntryIcon(null, "prepare"); Spacer(Modifier.width(8.dp)); Text("Prepare cube")
                }
                Text(podCubeSections(source), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        // DRF-030, DRF-297: the bot seats count and are listed after the members
        Text("Members (${settings.seats(detail.members.size)}/${settings.mode.players.last})", style = MaterialTheme.typography.titleMedium)
        // DRF-030 (owner, 2026-11-22): for the creator every row but their own ends in a ✕: a member's removes them (DRF-308,
        // confirmed), a bot's removes that bot seat (DRF-296), a pending invitation's cancels it (DRF-307)
        val removable = !state.uncertain
        detail.members.forEach { member ->
            MemberLine(member.account, "accepted") {
                if (creator && member.account.accountId != detail.creator.accountId)
                    ScreenIconButton("Remove ${member.account.username}", "close", { controller.requestRemoval(member.account) },
                        Modifier.testTag("pod-remove-member-${member.account.accountId}"), enabled = removable)
            }
        }
        // DRF-314 (owner, 2026-11-25): bots that pick without card ratings carry a warning; while a new source is being
        // saved, the server tells once it has it
        val botWarning = when {
            edit?.cubeId != null -> podBotWarning(PodSource())
            edit?.set != null || state.sourcePreview != null -> null
            else -> podBotWarning(detail.source)
        }
        LaunchedEffect(detail.id, botWarning, settings.bots) {
            if (settings.bots > 0) AppLog.info("pod", "Setup: ${settings.bots} bots, ${botWarning ?: "picking by card ratings"}")
        }
        podSetupBots(settings).forEachIndexed { index, bot ->
            MemberLine(bot, "bot") {
                botWarning?.let { HoldWarningIcon(it, Modifier.testTag("pod-bot-warning-${index + 1}")) }
                if (creator) ScreenIconButton("Remove ${bot.username}", "close", { controller.removeBot(bot.username) },
                    Modifier.testTag("pod-remove-bot-${index + 1}"), enabled = enabled)
            }
        }
        detail.pendingInvitations.forEach { invitee ->
            MemberLine(invitee, "invitation pending") {
                if (creator) ScreenIconButton("Cancel ${invitee.username}'s invitation", "close", { controller.cancelInvitation(invitee) },
                    Modifier.testTag("pod-cancel-invitation-${invitee.accountId}"), enabled = removable)
            }
        }
        // DRF-296, DRF-301 (owner, 2026-11-23): a solo draft (its creator alone with bots) has no one to play against
        podSoloWarning(detail, settings)?.let { Text(it, Modifier.testTag("pod-solo-warning"), color = MaterialTheme.colorScheme.error) }
        if (creator) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ScreenOutlinedButton({ controller.chooseMember(true); lobby?.contacts(false) },
                    enabled = lobby != null && detail.members.size + detail.pendingInvitations.size < 8) { EntryIcon("Invite player", "person") }
                Spacer(Modifier.weight(1f))
                // DRF-296: Add bot beside the invite button, in the modes that take bots
                if (settings.mode.botSeats) {
                    botWarning?.let { HoldWarningIcon(it, Modifier.testTag("pod-add-bot-warning")) }
                    PodAddBotButton(settings, enabled, controller::addBot)
                }
            }
            detail.autoStartOff?.let { Text(podAutoStartOffText(it, settings.mode), color = MaterialTheme.colorScheme.error) }
            val idle = state.setup == null && state.sourcePreview == null && state.pending == 0 && !state.uncertain
            val limit = podPlayerLimitText(detail.copy(settings = settings))
            if (detail.pendingInvitations.isEmpty())
                ScreenButton(controller::start, enabled = idle && podCanStart(detail) && !unsupported) { ButtonLabel("start", "Start draft") }
            else if (detail.autoStart) ScreenOutlinedButton({ controller.autoStart(false) }, enabled = idle) { ButtonLabel("pending", podAutoStartLabel(detail)) }
            else ScreenButton({ controller.autoStart(true) }, enabled = idle && limit == null && !unsupported) { ButtonLabel("pending", podAutoStartLabel(detail)) }
            // I-D52 (DRF-161): a source Automatum can't play fully can't start a draft.
            if (unsupported) Text(AUTOMATUM_SOURCE_BLOCKED, Modifier.testTag("automatum-blocked"), color = MaterialTheme.colorScheme.error)
            // DRF-035, DRF-036: why Start or auto-start is not offered with this many players.
            limit?.let { Text(it, Modifier.testTag("pod-player-limit"), color = MaterialTheme.colorScheme.error) }
        } else if (detail.autoStart) {
            Text("Starts automatically when everyone accepts", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // DRF-319 (owner 2026-11-26): the Game settings every game started from the pod begins with, at the screen's end
        // DRF-342: the match length, fixed once the pod is made, greyed for everyone
        PodGameSettingsCard(settings.gameSettings, enabled, detail.bestOf) { value -> controller.editSettings { it.copy(gameSettings = value) } }
    }
}

/** "360 main · 12 maybe": the prepared cube's sections. */
fun podCubeSections(source: PodSource) = "${source.totalCopies} main · ${source.maybeCopies} maybe"

@Composable
private fun PodChooseMember(controller: PodController, lobby: LobbyController, detail: PodDetail) {
    // DRF-030 (owner, 2026-11-22): inviting keeps the picker open (pods are often multiplayer); each invited player reads
    // "invited", a member "member"; Back closes it
    PlayerPicker(lobby) { account ->
        val status = if (detail.members.any { it.account.accountId == account.accountId }) "member"
            else if (detail.pendingInvitations.any { it.accountId == account.accountId }) "invited" else null
        if (status != null) Text(status, Modifier.testTag("pod-invite-status-${account.accountId}"),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else ScreenIconButton("Invite player", "send", { controller.invite(account) }, Modifier.testTag("pod-invite-${account.accountId}"),
            enabled = !controller.state.uncertain && detail.members.size + detail.pendingInvitations.size < 8)
    }
}

@Composable
private fun PodDraftScreen(controller: PodController, detail: PodDetail, accountId: String, lobby: LobbyController?,
    navigation: (() -> Unit)?, mainMenu: (() -> Unit)?) {
    val state = controller.state
    val tabs = podTabs(detail)
    val selected = state.tab.takeIf { it in tabs } ?: podDefaultTab(detail)
    val build = detail.build ?: PodDeckBuild()
    val copies = (detail.grid?.mine?.pool ?: detail.limited?.pool ?: detail.draft?.pool).orEmpty().associateBy { it.id }
    val definitions = detail.definitions.associate { it.digest to it.definition }
    val pickColumns = rememberPodPickColumns()
    val buildColumns = rememberPodBuildColumns()
    val buildSideBySide = rememberPodBuildSideBySide()
    val historyColumns = rememberPodHistoryColumns(podHistoryPackSize(detail))
    val waiting = podWaitingText(detail, accountId)
    // DRF-293: this draft's Auto toggle beside Confirm, kept on the device per draft attempt
    val autoconfirm = rememberPodAutoconfirm(detail.draftAttemptId ?: detail.id)
    // WEB-031 (decision 29): Tab / Shift+Tab move between the pod's tabs on the desktop layout
    val bindings = currentKeyBindings()
    DesktopKeyboard.Listen(LocalAppLayout.current == AppLayout.Desktop) { key ->
        val step = when (hotkeyOf(key, bindings)) {
            HotkeyAction.NextTab -> 1
            HotkeyAction.PreviousTab -> -1
            else -> return@Listen false
        }
        if (key.repeat) return@Listen true
        val next = tabs[(tabs.indexOf(selected) + step).mod(tabs.size)]
        AppLog.info("keys", "Hotkey ${key.key}${if (key.shift) " with Shift" else ""}: pod tab ${selected.name.lowercase()} -> ${next.name.lowercase()}")
        controller.tab(next)
        true
    }
    val icons: @Composable () -> Unit = {
        // DRF-165 (owner, 2026-11-11): History is up here on every tab, the Draft tab included; DRF-160 (owner, 2026-11-19): in
        // every draft mode, in the same place: the others' picks where there is no pack passing
        if (detail.settings.mode.draftState) PodHistoryHeaderButton(controller, detail, accountId, definitions, historyColumns)
        else if (podHasPicksView(detail.settings.mode)) PodPicksHeaderButton(detail, accountId, definitions, controller.filters)
        PodChatButton(controller, detail.id, accountId)
        PodViewSettingsButton(pickColumns.takeIf { detail.settings.mode != DraftMode.GRID }, buildColumns, buildSideBySide,
            historyColumns.takeIf { detail.settings.mode.draftState })
    }
    val tabRow: @Composable (Modifier) -> Unit = { tabsModifier ->
        PodDraftTabs(tabs, selected, controller::tab, tabsModifier) {
            PodOverflow(controller, detail.creator.accountId == accountId, detail.phase, compact = true, info = detail)
        }
    }
    Column(Modifier.fillMaxSize()) {
        // WEB-062 (owner playtest 2026-11-16): on the desktop layout the tabs share the header's row (tabs left, avatars in the
        // middle, the icons right) where they fit; elsewhere, and on the phone, they have their own row under it (DRF-076)
        val desktop = desktopLayout()
        val iconCount = if (podHasHistoryIcon(detail.settings.mode)) 3 else 2
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val oneRow = desktop && podHeaderOneRow(maxWidth, tabs.size, detail.members.size, iconCount, navigation != null)
            LaunchedEffect(desktop, oneRow) {
                if (desktop) AppLog.info("pod", "Pod header on the desktop layout: ${if (oneRow) "the tabs in the header's row"
                    else "the tabs on their own row"} at ${maxWidth.value.toInt()} wide, ${detail.members.size} members")
            }
            if (oneRow) PodPlayHeader(detail, navigation, tabs = { tabRow(Modifier.width(podHeaderTabsWidth(tabs.size))) }, trailing = icons)
            else Column(Modifier.fillMaxWidth()) {
                PodPlayHeader(detail, navigation, trailing = icons)
                tabRow(Modifier.fillMaxWidth())
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (selected) {
                // Section 3.6: pod picks wait for the card records
                // DRF-292: with "Show bot picks" on (test builds) the draft screens show the bot's scores and pick
                PodTab.DRAFT -> NeedsCardRecords(Modifier.fillMaxSize()) { PodDraftBotScope(controller.filters, detail.source) { if (detail.settings.mode.limited) PodLimitedDraftView(detail, accountId, definitions,
                    state.picking || state.uncertain, controller::turn, Modifier.fillMaxSize(), pickColumns, waiting, mainMenu, controller::queue,
                    filter = controller.filters.of(detail.id, PodFilterPlace.Pool), filters = controller.filters,
                    choice = controller.draftChoice(), onChoice = controller::choose)
                else if (detail.settings.mode == DraftMode.GRID) PodGridView(detail.grid, detail.settings.grids,
                    definitions, detail.members.map { it.account }, state.picking || state.uncertain,
                    controller::gridSelect, Modifier.fillMaxSize(), waitingText = waiting, onMainMenu = mainMenu,
                    autoconfirm = autoconfirm.first, onAutoconfirm = autoconfirm.second,
                    choice = controller.draftChoice(), onChoice = controller::choose)
                else PodPickView(detail.draft?.head, detail.settings, definitions,
                    state.uncertain, { keep, burn -> controller.pick(keep, burn) }, Modifier.fillMaxSize(),
                    librarians = detail.draft?.pool.orEmpty().filter { it.librarian }, onConfirmLibrarians = controller::pick,
                    nextPack = detail.draft?.queuedPacks?.firstOrNull(), columns = pickColumns,
                    waitingText = waiting, onMainMenu = mainMenu,
                    savedMarks = controller.marks(detail.draft?.head), onMarks = { controller.mark(detail.draft?.head, it) },
                    orientation = podPickOrientationText(detail), pool = detail.draft?.pool.orEmpty(),
                    autoconfirm = autoconfirm.first, onAutoconfirm = autoconfirm.second) } }
                PodTab.BUILD -> PodBuildView(build, copies, definitions, detail.settings.sideboardLimit,
                    !detail.submitted && !state.uncertain, podOwnDraftDone(detail) && !detail.submitted,
                    controller::move, { index, delta -> controller.adjustBasic(index, delta) }, controller::submit, Modifier.fillMaxSize(),
                    detail.deckName, controller::deckName, detail.submitted, buildColumns, buildSideBySide,
                    controller.canUndoBuild, controller::undoBuild, controller::revertMove,
                    onAdjustSideBasic = { index, delta -> controller.adjustBasic(index, delta, side = true) },
                    deckCover = detail.deckCover, onCover = controller::deckCover,
                    filter = controller.filters.of(detail.id, PodFilterPlace.Build), filters = controller.filters,
                    draftWait = detail.draftWait.takeIf { !detail.submitted })
                PodTab.STATS -> PodStatsView(build, copies, definitions, Modifier.fillMaxSize(), controller.notes(), controller::editNotes)
                PodTab.GAMES -> PodGamesTab(detail, accountId, lobby)
            }
        }
    }
    // DRF-239: what happened in a Rotisserie draft since you last looked, over whichever tab the pod opened on
    controller.away?.let { PodAwayDialog(it, accountId, detail.members.map { member -> member.account }, definitions, controller::dismissAway) }
}

@Composable
fun PodDraftTabs(tabs: List<PodTab>, selected: PodTab, select: (PodTab) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(),
    overflow: @Composable () -> Unit) {
    Surface {
        Row(modifier.testTag("pod-tabs"), verticalAlignment = Alignment.CenterVertically) {
            TabRow(tabs.indexOf(selected), Modifier.weight(1f)) {
                tabs.forEach { tab -> Tab(selected == tab, { select(tab) },
                    // DRF-309: four tabs on a narrow screen: a label is drawn smaller, never on two lines
                    text = { OneLineLabel(tab.name.lowercase().replaceFirstChar(Char::uppercase)) }) }
            }
            Box(Modifier.width(40.dp).height(48.dp), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) { overflow() }
                HorizontalDivider(Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

val PodPlayHeaderHeight = 48.dp

/** WEB-062: the width of the desktop header's [tabs] tabs (the pod ⋮ beside them included). */
fun podHeaderTabsWidth(tabs: Int): Dp = PodHeaderTabWidth * tabs + PodHeaderOverflowWidth

/**
 * WEB-062 (owner playtest 2026-11-16): whether a started pod's desktop header of [width] holds its [tabs] tabs on its own row
 * between the hamburger ([navigation]) and the [members]' avatars, with the [icons] header icons at the end; otherwise the tabs
 * fall back to their own row under it.
 */
fun podHeaderOneRow(width: Dp, tabs: Int, members: Int, icons: Int, navigation: Boolean): Boolean {
    val avatars = maxOf(PodHeaderAvatarStep * members, PodHeaderMiddleMinWidth) + PodHeaderMiddleGap * 2
    return (if (navigation) 48.dp else 8.dp) + podHeaderTabsWidth(tabs) + avatars + PodHeaderIconWidth * icons <= width
}

private val PodHeaderTabWidth = 104.dp
private val PodHeaderOverflowWidth = 40.dp
private val PodHeaderAvatarStep = 36.dp
private val PodHeaderMiddleMinWidth = 120.dp
private val PodHeaderMiddleGap = 16.dp
private val PodHeaderIconWidth = 48.dp

/** Hamburger (modal drawer), a very small pod title, the readiness avatars under it and a trailing view settings cog. With
 * [tabs] (the desktop layout's one-row header, WEB-062) the tabs follow the hamburger and the title and avatars are centred
 * between them and the icons. */
@Composable
fun PodPlayHeader(detail: PodDetail, navigation: (() -> Unit)?, tabs: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit = {}) {
    Surface {
        Row(Modifier.fillMaxWidth().height(PodPlayHeaderHeight).testTag("pod-play-header"),
            verticalAlignment = Alignment.CenterVertically) {
            // DRF-306, LOB-268: the dot of what waits for you elsewhere
            if (navigation != null) WithNavigationDot(LocalNavigationDot.current) {
                HoldTip("Open navigation") { IconButton(navigation, Modifier.size(48.dp)) { EntryIcon("Open navigation", "menu") } }
            }
            else Spacer(Modifier.width(8.dp))
            if (tabs != null) {
                tabs()
                Box(Modifier.weight(1f).padding(horizontal = PodHeaderMiddleGap), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(detail.name, Modifier.height(16.dp).testTag("pod-play-title"), style = MaterialTheme.typography.labelSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        PodDraftMemberRow(detail, Modifier)
                    }
                }
            } else Column(Modifier.weight(1f)) {
                Text(detail.name, Modifier.height(16.dp).testTag("pod-play-title"), style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                PodDraftMemberRow(detail)
            }
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) { trailing() }
        }
    }
}

/** Readiness badges only while drafting; afterwards the avatars just show who is in the pod. */
@Composable
fun PodDraftMemberRow(detail: PodDetail, modifier: Modifier = Modifier.fillMaxWidth()) {
    val drafting = detail.phase == PodPhase.DRAFTING
    Row(modifier.height(28.dp).horizontalScroll(rememberScrollState()).testTag("pod-draft-members"),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        detail.members.forEach { member ->
            // Picks the member can make in a row if nobody else acts, next-round packs (Grid: grids) they open included.
            val waiting = member.packsWaiting
            // DRF-314: a bot that picks without card ratings carries a warning
            val warning = if (member.bot) podBotWarning(detail.source) else null
            Box(Modifier.size(28.dp).semantics {
                if (drafting) stateDescription = if (waiting == 0) "Ready" else "$waiting packs waiting"
            }) {
                if (warning != null) PodBotAvatarWarning(warning, 28.dp) { Avatar(member.account, size = 28.dp) }
                else Avatar(member.account, size = 28.dp)
                // A circle for one character, a pill for "9+".
                if (drafting) Box(Modifier.align(Alignment.BottomEnd).testTag("pod-member-badge").height(12.dp).widthIn(min = 12.dp)
                    .background(if (waiting == 0) Color(0xFF237A38) else MaterialTheme.colorScheme.primary, CircleShape)
                    .padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center) {
                    Text(podBadgeText(waiting), color = Color.White, fontSize = 9.sp, lineHeight = 10.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

fun podBadgeText(waiting: Int) = when { waiting <= 0 -> "✓"; waiting > 9 -> "9+"; else -> "$waiting" }

/** Who still holds packs (or grid turns), plus the caller's round. */
fun podWaitingText(detail: PodDetail, accountId: String): String {
    detail.limited?.let { return podLimitedWaitingText(detail, it, accountId) }
    val grid = detail.grid?.publicView?.takeIf { detail.settings.mode == DraftMode.GRID }
    val busy = detail.members.filter { it.packsWaiting > 0 }.map { it.account.accountId }.toSet()
    val names = detail.members.map { it.account }.filter { it.accountId != accountId && it.accountId in busy }.map { it.username }
    val who = if (names.isEmpty()) "Waiting for other players" else "Waiting for ${names.joinToString(", ")}"
    val round = grid?.takeIf { !it.finished }?.let { open -> detail.grid?.let { it.mine.round to open.rounds } }
        ?: detail.draft?.takeIf { it.rounds > 0 && it.round in 1..it.rounds }?.let { it.round to it.rounds }
    val draft = detail.draft
    if (grid != null || draft == null) return who + (round?.let { " · Round ${it.first} of ${it.second}" } ?: "")
    // Booster and Glimpse say whether packs still come back to this player; each part goes on its own line.
    val status = when {
        draft.incoming > 0 -> "$who\n${draft.incoming} ${if (draft.incoming == 1) "pack will" else "packs will"} come back to you"
        names.isEmpty() -> "All your picks are done\nOther players are finishing"
        else -> "All your picks are done\n${names.joinToString(", ")} ${if (names.size == 1) "is" else "are"} finishing"
    }
    // Arena's picks are no rounds of the pod's (DRF-280)
    if (detail.settings.mode == DraftMode.ARENA) return status
    return status + (round?.let { "\nRound ${it.first} of ${it.second}" } ?: "")
}

/** The pick screen's orientation line: "Round 2/6 · Pick 2 · from Matti", or "… · your pack" before its first pick; a Custom
 * booster's names the pack's pass instead of its pick, "Round 2/3 · Pass 2/7 · from Matti" (DRF-057, DRF-263). */
fun podPickOrientationText(detail: PodDetail): String? {
    val draft = detail.draft ?: return null
    val head = draft.head ?: return null
    // DRF-288: Arena's pick and its rarity; the offer is the player's own
    if (detail.settings.mode == DraftMode.ARENA) return podArenaPickLine(detail.settings, draft.round, detail.source.kind, head.cards.size)
    val from = head.passedBy?.let { id ->
        "from " + (detail.members.firstOrNull { it.account.accountId == id }?.account?.username ?: "another player")
    } ?: "your pack"
    val round = if (draft.rounds > 0 && draft.round in 1..draft.rounds) "Round ${draft.round}/${draft.rounds} · " else ""
    val step = if (detail.settings.mode == DraftMode.CUSTOM_BOOSTER) "Pass ${head.pick}/${detail.settings.passes.size}" else "Pick ${head.pick}"
    return "$round$step · $from"
}

/** DRF-121: pod [podId]'s games among [games], once each; DRF-039 (owner, 2026-11-23): not those a cancelled draft orphaned. */
fun podTabGames(games: List<GameSummary>, podId: String): List<GameSummary> =
    games.filter { it.podId == podId && !it.podOrphaned }.distinctBy { it.id }

/** Members with a submitted deck can challenge each other; the new game opens in the normal lobby. */
@Composable
fun PodGamesTab(detail: PodDetail, accountId: String, lobby: LobbyController?) {
    val mine = detail.members.firstOrNull { it.account.accountId == accountId }
    val games = lobby?.state?.let { podTabGames(it.games + it.invitations, detail.id) }.orEmpty()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Members", style = MaterialTheme.typography.titleMedium)
        // DRF-297, DRF-301: bots play no games, so the Games tab lists only people
        detail.members.filterNot { it.bot }.forEach { member ->
            MemberLine(member.account, podGamesMemberStatus(member, detail.phase)) {
                if (podChallengeOffered(detail, member, accountId) && lobby != null)
                    PodChallengeButtons(detail, member, accountId, lobby, games, submitted = detail.submitted || mine?.submitted == true,
                        enabled = mine?.submitted == true && !lobby.state.mutating)
            }
        }
        // DRF-121 (game history §3.2): the pod's standings and every match of it, played or being played, no decks
        if (lobby != null) {
            // Read on opening, and again when one of the pod's games starts or ends (its match record is written as it
            // ends): a read made just before the server took an ending would otherwise keep showing the match in play
            val stages = games.map { "${it.id.take(8)} ${it.lifecycle.name.lowercase()}${if (it.resultNotice != null) " ended" else ""}" }.sorted()
            val opened = remember(detail.id) { stages }
            LaunchedEffect(detail.id, stages) {
                lobby.history.loadPod(detail.id, if (stages == opened) "opened" else "a game changed: ${stages.joinToString()}")
            }
            PodMatchesSection(detail, lobby.history.pods[detail.id])
        }
        if (games.isNotEmpty()) {
            Text("Games", style = MaterialTheme.typography.titleMedium)
            games.forEach { game ->
                val opponent = if (game.inviter.accountId == accountId) game.recipient else game.inviter
                // An invitation to answer is answered in place, like the Menu list; it is not opened as a lobby yet.
                val incoming = incomingInvitation(game, accountId)
                Row(Modifier.fillMaxWidth().testTag("pod-game-${game.id}")
                    .then(if (incoming) Modifier else Modifier.clickable { lobby?.open(game.id) }).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Avatar(opponent)
                    Column(Modifier.weight(1f)) {
                        // Owner, 2026-11-30: the chat bubble of its unread messages right after the name
                        RowNameWithChat(game.gameName, lobby?.state?.chatUnread?.get(game.id) ?: 0, game.id)
                        if (game.invitationHeld || incoming) Text(gameStatus(game, accountId), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("vs ${opponent.username}", style = MaterialTheme.typography.bodySmall)
                    if (incoming && lobby != null) MenuInvitationActions(game.id in lobby.state.connectedGames && game.id !in lobby.state.pendingGames,
                        acceptEnabled = !game.invitationHeld) { lobby.respond(game, it) }
                }
            }
        }
    }
}

/** DRF-181: the Challenge button beside a member. While they have an open challenge to you in this pod, it accepts that one
 * (the oldest) instead of making a new game, and a choices button beside it offers "New challenge", which challenges them
 * again as before. */
@Composable
private fun RowScope.PodChallengeButtons(detail: PodDetail, member: PodMember, accountId: String, lobby: LobbyController,
    games: List<GameSummary>, submitted: Boolean, enabled: Boolean) {
    // DRF-181 (owner 2026-11-22): once your deck is submitted (also while the submit is on its way), their challenge still
    // waiting for it is theirs to accept too: the button accepts it, never making a second game meanwhile. A press before it
    // can be accepted (the submit not confirmed, the game not connected or something of it on its way) waits and is sent
    // once it can (full run 2026-11-23: a press as the submit landed did nothing)
    val acceptable = podOpenChallengeFrom(games, detail.id, member.account.accountId, accountId)
    val open = acceptable ?: if (submitted) podHeldChallengeFrom(games, detail.id, member.account.accountId, accountId) else null
    LaunchedEffect(open?.id, open?.invitationHeld) {
        if (open != null) AppLog.info("lobby", "Pod ${detail.id.take(8)}: Challenge beside ${member.account.username} accepts their " +
            "challenge ${open.id.take(8)}" + if (open.invitationHeld) " once your submit is confirmed (it waits for your deck)" else "")
    }
    fun challenge(why: String) {
        AppLog.info("lobby", "Pod ${detail.id.take(8)}: new challenge to ${member.account.username} ($why)")
        lobby.challengeFromPod(detail.id, member.account.accountId)
    }
    if (open == null) {
        HoldTip("Challenge") {
            FilledIconButton({ challenge("Challenge button") }, enabled = enabled) {
                Icon(AppPlatform.current.swordsOutlined(), contentDescription = "Challenge")
            }
        }
        return
    }
    val accept = "Challenge: accept ${member.account.username}'s challenge"
    HoldTip(accept) {
        FilledIconButton({
            AppLog.info("lobby", "Pod ${detail.id.take(8)}: Challenge accepts ${member.account.username}'s open challenge " +
                "${open.id.take(8)} \"${open.gameName}\"")
            lobby.acceptPodChallenge(open)
        // Greyed while something of its game is on its way or waits to go (its accept, once pressed)
        }, Modifier.testTag("pod-challenge-accept-${member.account.accountId}"), enabled = submitted && !lobby.state.mutating &&
            open.id !in lobby.state.pendingGames && open.id !in lobby.state.queuedGames) {
            Icon(AppPlatform.current.swordsOutlined(), contentDescription = accept)
        }
    }
    var choices by remember { mutableStateOf(false) }
    Box {
        HoldTip("Challenge choices") {
            IconButton({ choices = true }, Modifier.testTag("pod-challenge-choices-${member.account.accountId}")) {
                EntryIcon("Challenge choices", "more")
            }
        }
        DropdownMenu(choices, { choices = false }) {
            DropdownMenuItem(text = { Text("New challenge") }, enabled = enabled, onClick = { choices = false; challenge("New challenge") })
        }
    }
}

/** DRF-181: [opponentId]'s oldest open challenge to [accountId] in pod [podId], acceptable now (not waiting for a deck). */
fun podOpenChallengeFrom(games: List<GameSummary>, podId: String, opponentId: String, accountId: String): GameSummary? =
    games.filter { it.podId == podId && it.inviter.accountId == opponentId && incomingInvitation(it, accountId) && !it.invitationHeld }
        .minByOrNull { it.createdAt }

/** DRF-181: [opponentId]'s oldest challenge to [accountId] in pod [podId] still waiting for [accountId]'s deck. */
fun podHeldChallengeFrom(games: List<GameSummary>, podId: String, opponentId: String, accountId: String): GameSummary? =
    games.filter { it.podId == podId && it.inviter.accountId == opponentId && incomingInvitation(it, accountId) && it.invitationHeld }
        .minByOrNull { it.createdAt }

/** DRF-121, DRF-122: once the draft has started any other member can be challenged (by a member who has submitted); one still
 * drafting or building gets the invitation at once and can accept it on submitting. */
fun podChallengeOffered(detail: PodDetail, member: PodMember, accountId: String) =
    detail.phase != PodPhase.SETUP && member.account.accountId != accountId && !member.bot

/** DRF-121: a member in the Games tab: "deck submitted", "building", or "drafting" while their own draft runs (DRF-119). */
fun podGamesMemberStatus(member: PodMember, phase: PodPhase): String = when {
    member.submitted -> "deck submitted"
    member.building || phase != PodPhase.DRAFTING -> "building"
    else -> "drafting"
}

/** DRF-297: a pod's bot seats in setup, "Bot 1"…, from its settings (a started draft lists them among its members). */
fun podSetupBots(settings: DraftSettings): List<AccountIdentity> = (1..settings.bots).map(PodBots::identity)

/** DRF-297: the pod's people, its members without the bot seats (the Games tab's members and standings). */
fun podPeople(detail: PodDetail): List<AccountIdentity> = detail.members.filterNot { it.bot }.map { it.account }

@Composable
fun MemberLine(account: AccountIdentity, status: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Avatar(account)
        Column(Modifier.weight(1f)) { Text(account.username); Text(status, style = MaterialTheme.typography.bodySmall) }
        trailing()
    }
}
