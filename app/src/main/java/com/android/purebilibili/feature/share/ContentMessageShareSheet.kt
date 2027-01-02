package com.android.purebilibili.feature.share

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.android.purebilibili.R
import com.android.purebilibili.app.rememberStatusBarLazyListState
import com.android.purebilibili.core.network.NetworkModule
import com.android.purebilibili.core.store.TokenManager
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.AppModalBottomSheet
import com.android.purebilibili.core.ui.AppModalPresentation
import com.android.purebilibili.core.ui.LocalComponentMotionEnabled
import com.android.purebilibili.core.ui.LocalSystemReduceMotion
import com.android.purebilibili.core.ui.components.*
import com.android.purebilibili.core.ui.components.AppLazyRow as LazyRow
import com.android.purebilibili.core.ui.motion.AppMotionTokens
import com.android.purebilibili.core.ui.skeleton.rememberSkeletonSweepState
import com.android.purebilibili.core.ui.skeleton.skeletonBackground
import com.android.purebilibili.core.ui.skeleton.skeletonFill
import com.android.purebilibili.core.util.localizedString
import com.android.purebilibili.data.repository.MessageRepository
import com.android.purebilibili.data.repository.MessageShareGrpcRepository
import com.android.purebilibili.feature.message.MessageUserInfoLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class ShareContact(val mid: Long, val name: String, val avatar: String)

/** 每次打开分享独立持有发送进度；附言失败只重发附言，避免重复投递卡片。 */
private class MessageShareState(val payload: ContentSharePayload, private val senderMid: Long?) {
    var contacts by mutableStateOf<List<ShareContact>>(emptyList())
    var selected by mutableStateOf<Set<Long>>(emptySet())
    var completedMids by mutableStateOf<Set<Long>>(emptySet())
    var query by mutableStateOf("")
    var note by mutableStateOf("")
    var loading by mutableStateOf(false)
    var sending by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var status by mutableStateOf<String?>(null)
    var more by mutableStateOf(false)
    var page by mutableIntStateOf(1)
    var hasMore by mutableStateOf(true)
    private val cardSent = mutableSetOf<Long>()
    private var card: String? = null

    suspend fun load(recent: Boolean) {
        if (loading) return
        loading = true
        error = null
        try {
            check(TokenManager.midCache == senderMid) { localizedString(R.string.w15_shr_acc_switched, "账号已切换，请重新打开分享") }
            val self = senderMid?.takeIf { it > 0 } ?: kotlin.error(localizedString(R.string.w15_shr_login_bili, "请先登录 B 站账号"))
            val users = if (recent) {
                val suggested = MessageShareGrpcRepository.getShareTargets(5).getOrNull().orEmpty()
                if (suggested.isNotEmpty()) suggested.map { ShareContact(it.mid, it.name, it.avatarUrl) }
                else MessageRepository.getSessions(size = 30).getOrThrow().session_list.orEmpty()
                    .filter { it.session_type == 1 && it.talker_id > 0 }
                    .map { session ->
                        val info = session.account_info
                        val resolved = if (info?.name.isNullOrBlank()) MessageUserInfoLoader.fetch(session.talker_id) else null
                        ShareContact(
                            session.talker_id,
                            info?.name.orEmpty().ifBlank { resolved?.name.orEmpty().ifBlank { localizedString(R.string.w15_user_id_fmt, "用户${session.talker_id}", session.talker_id) } },
                            info?.avatarUrl.orEmpty().ifBlank { resolved?.face.orEmpty() },
                        )
                    }
            } else {
                val result = NetworkModule.api.getFollowings(self, pn = page, ps = 50)
                check(result.code == 0) { result.message.ifBlank { localizedString(R.string.w15_shr_load_following_err, "加载关注列表失败") } }
                val data = result.data ?: kotlin.error(localizedString(R.string.w15_shr_following_unavail, "关注列表不可用"))
                val list = data.list.orEmpty()
                hasMore = list.isNotEmpty() && page * 50 < data.total
                page++
                list.map { ShareContact(it.mid, it.uname, it.face) }
            }
            contacts = (contacts + users).filter { it.mid > 0 && it.mid != self }.distinctBy { it.mid }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: localizedString(R.string.w15_shr_load_contacts_err, "加载联系人失败")
        } finally {
            loading = false
        }
    }

    suspend fun addMid() {
        val mid = query.trim().toLongOrNull()?.takeIf { it > 0 && it != TokenManager.midCache } ?: return
        loading = true
        error = null
        try {
            val info = MessageUserInfoLoader.fetch(mid) ?: kotlin.error(localizedString(R.string.w15_shr_user_not_found, "未找到该用户"))
            contacts = (listOf(ShareContact(mid, info.name, info.face)) + contacts).distinctBy { it.mid }
            if (mid !in completedMids) {
                selected = selected + mid
            }
            query = ""
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: localizedString(R.string.w15_shr_get_user_err, "获取用户失败")
        } finally {
            loading = false
        }
    }

    suspend fun send(onSuccess: (Int) -> Unit) {
        if (sending || selected.isEmpty()) return
        sending = true
        error = null
        val pending = selected.toList()
        try {
            check(TokenManager.midCache == senderMid) { localizedString(R.string.w15_shr_acc_switched, "账号已切换，请重新打开分享") }
            val content = card ?: payload.cardContent().also { card = it }
            val failed = mutableSetOf<Long>()
            pending.forEach { mid ->
                try {
                    if (mid !in cardSent) {
                        MessageShareGrpcRepository.sendDynamicShare(mid, content, payload.messageType).getOrThrow()
                        cardSent += mid
                    }
                    if (mid !in completedMids && note.isNotBlank()) {
                        MessageRepository.sendTextMessage(mid, note.trim()).getOrThrow()
                    }
                    completedMids = completedMids + mid
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    failed += mid
                    error = failure.message ?: localizedString(R.string.w15_send_failed, "发送失败")
                }
            }
            selected = failed
            status = localizedString(R.string.w15_shr_sent_count_fmt, "已发送 ${completedMids.size} 人", completedMids.size) +
                if (failed.isEmpty()) "" else localizedString(R.string.w15_shr_failed_count_fmt, "，${failed.size} 人失败；可重试", failed.size)
            if (failed.isEmpty()) onSuccess(completedMids.size)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: localizedString(R.string.w15_shr_retry_err, "分享失败，请重试")
        } finally {
            sending = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ContentMessageShareSheet(
    payload: ContentSharePayload,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    presentationOverride: AppModalPresentation? = null,
    onSuccess: (Int) -> Unit = {},
) {
    var busy by remember(payload.key) { mutableStateOf(false) }
    val isSideSheet = presentationOverride == AppModalPresentation.SideSheet
    AppModalBottomSheet(
        modifier = modifier,
        presentationOverride = presentationOverride,
        dragHandle = if (isSideSheet) null else ({ BottomSheetDefaults.DragHandle() }),
        onDismissRequest = { if (!busy) onDismiss() },
    ) {
        ContentMessageShareContent(
            payload = payload,
            isSideSheet = isSideSheet,
            onDismiss = onDismiss,
            onBack = null,
            onBusyChange = { busy = it },
            onSuccess = onSuccess,
        )
    }
}

@Composable
internal fun ContentMessageShareContent(
    payload: ContentSharePayload,
    isSideSheet: Boolean,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    onBusyChange: (Boolean) -> Unit = {},
    onSuccess: (Int) -> Unit = {},
) {
    val senderMid = TokenManager.midCache
    val state = remember(payload.key, senderMid) { MessageShareState(payload, senderMid) }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalSystemReduceMotion.current || !LocalComponentMotionEnabled.current

    LaunchedEffect(state) { state.load(recent = true) }
    LaunchedEffect(state.sending) { onBusyChange(state.sending) }
    DisposableEffect(Unit) { onDispose { onBusyChange(false) } }

    val trimmedQuery = state.query.trim()
    val visible = remember(state.contacts, trimmedQuery) {
        state.contacts.filter {
            trimmedQuery.isBlank() ||
                it.name.contains(trimmedQuery, ignoreCase = true) ||
                it.mid.toString().contains(trimmedQuery)
        }
    }
    val selectedContacts = remember(state.contacts, state.selected) {
        state.contacts.filter { it.mid in state.selected }
    }
    val queryUid = trimmedQuery.toLongOrNull()?.takeIf { it > 0 && it != senderMid }
    val listPhase = when {
        state.loading && state.contacts.isEmpty() -> "loading"
        visible.isEmpty() -> "empty"
        else -> "content"
    }

    val spatialSizeSpec = AppMotionTokens.spatialStandardSpec<IntSize>()
    val spatialOffsetSpec = AppMotionTokens.spatialStandardSpec<IntOffset>()
    val effectsSpec = AppMotionTokens.effectsSpec<Float>()
    val noteCounterColor by animateColorAsState(
        targetValue = if (state.note.length >= 90) MaterialTheme.colorScheme.error else AppContentColors.secondaryText(),
        animationSpec = AppMotionTokens.effectsSpec(),
        label = "messageShareNoteCounterColor",
    )
    val screenHeightDp = LocalConfiguration.current.screenHeightDp

    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (isSideSheet) {
                    Modifier.fillMaxHeight()
                } else {
                    Modifier.heightIn(max = (screenHeightDp * 0.88f).dp)
                },
            )
            .imePadding(),
    ) {
        // 顶栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (onBack != null) 12.dp else 20.dp)
                .padding(top = if (isSideSheet) 12.dp else 2.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (onBack != null) {
                AppIconButton(onClick = { if (!state.sending) onBack() }, enabled = !state.sending) {
                    AppIcon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.w15_cancel),
                    )
                }
            }
            AppText(
                text = stringResource(R.string.w15_shr_to_friends),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            AnimatedVisibility(
                visible = state.selected.isNotEmpty(),
                enter = if (reducedMotion) fadeIn(effectsSpec) else scaleIn(initialScale = 0.85f) + fadeIn(effectsSpec),
                exit = if (reducedMotion) fadeOut(effectsSpec) else scaleOut(targetScale = 0.85f) + fadeOut(effectsSpec),
                label = "selectedPeopleCountBadge",
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = if (onBack != null) 8.dp else 0.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    AppText(
                        text = stringResource(R.string.w15_shr_selected_people_fmt, state.selected.size),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        // 固定头部：内容预览卡 + 搜索框 + 已选好友 Chip 条
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (payload.cover.isNotBlank()) {
                    PageAwareAsyncImage(
                        model = payload.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 68.dp, height = 42.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                }
                AppText(
                    text = payload.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = AppContentColors.primaryText(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            AppSearchField(
                query = state.query,
                onQueryChange = { state.query = it },
                placeholder = stringResource(R.string.w15_shr_search_contacts),
                modifier = Modifier.fillMaxWidth(),
            )

            AnimatedVisibility(
                visible = selectedContacts.isNotEmpty(),
                enter = if (reducedMotion) fadeIn(effectsSpec) else expandVertically(spatialSizeSpec) + fadeIn(effectsSpec),
                exit = if (reducedMotion) fadeOut(effectsSpec) else shrinkVertically(spatialSizeSpec) + fadeOut(effectsSpec),
                label = "selectedFriendsChipStrip",
            ) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(selectedContacts, key = { it.mid }) { contact ->
                        SelectedFriendChip(
                            contact = contact,
                            enabled = !state.sending,
                            modifier = if (reducedMotion) Modifier else Modifier.animateItem(),
                            onRemove = { state.selected = state.selected - contact.mid },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // 主体联系人列表（独立可滚，彻底消除外层嵌套滚动）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = isSideSheet)
                .then(if (isSideSheet) Modifier else Modifier.heightIn(min = 140.dp, max = (screenHeightDp * 0.42f).dp))
                .padding(horizontal = 20.dp),
        ) {
            AnimatedContent(
                targetState = listPhase,
                contentKey = { it },
                transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
                label = "messageShareContactListPhase",
            ) { phase ->
                when (phase) {
                    "loading" -> ContactListSkeletonPlaceholder()
                    "empty" -> ContactListEmptyState(
                        queryUid = queryUid,
                        hasError = state.error != null,
                        showMoreContacts = !state.more || state.hasMore,
                        moreLoaded = state.more,
                        busy = state.loading || state.sending,
                        onAddUid = { scope.launch { state.addMid() } },
                        onLoadMore = { state.more = true; scope.launch { state.load(recent = false) } },
                        onRetry = { scope.launch { state.load(recent = !state.more) } },
                    )
                    else -> AppLazyColumn(
                        state = rememberStatusBarLazyListState(overlay = true),
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(bottom = 8.dp),
                    ) {
                        if (queryUid != null && visible.none { it.mid == queryUid }) {
                            item(key = "add_uid_$queryUid", contentType = "add_uid_row") {
                                AddUidQuickActionRow(
                                    uid = queryUid,
                                    enabled = !state.loading && !state.sending,
                                    onClick = { scope.launch { state.addMid() } },
                                )
                            }
                        }
                        items(visible, key = { it.mid }, contentType = { "message_share_user" }) { user ->
                            val isSelected = user.mid in state.selected
                            val isCompleted = user.mid in state.completedMids
                            ShareContactRow(
                                user = user,
                                isSelected = isSelected,
                                isCompleted = isCompleted,
                                enabled = !state.sending && !isCompleted,
                                reducedMotion = reducedMotion,
                                onToggle = { checked ->
                                    state.selected = if (checked) state.selected + user.mid else state.selected - user.mid
                                },
                            )
                        }
                        if (!state.more || state.hasMore || state.error != null || state.loading) {
                            item(key = "contacts_footer_actions", contentType = "footer_actions") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (state.loading) {
                                        AppCircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        AppText(
                                            text = stringResource(R.string.w15_shr_loading_contacts),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppContentColors.secondaryText(),
                                        )
                                    } else {
                                        if (!state.more || state.hasMore) {
                                            AppTextButton(
                                                enabled = !state.sending,
                                                onClick = { state.more = true; scope.launch { state.load(recent = false) } },
                                            ) {
                                                AppText(stringResource(if (state.more) R.string.w15_shr_more_following else R.string.w15_shr_more_contacts))
                                            }
                                        }
                                        if (state.error != null) {
                                            AppTextButton(
                                                enabled = !state.sending,
                                                onClick = { scope.launch { state.load(recent = !state.more) } },
                                            ) {
                                                AppText(stringResource(R.string.w15_retry_load))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 底部固定：附言 + 错误/进度条 + 操作按钮
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AppTextField(
                value = state.note,
                onValueChange = { if (!state.sending) state.note = it.take(100) },
                placeholder = stringResource(R.string.w15_shr_note_hint),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.note.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    AppText(
                        text = "${state.note.length}/100",
                        style = MaterialTheme.typography.labelSmall,
                        color = noteCounterColor,
                    )
                }
            }
            AnimatedVisibility(
                visible = state.error != null,
                enter = if (reducedMotion) fadeIn(effectsSpec) else expandVertically(spatialSizeSpec) + fadeIn(effectsSpec),
                exit = if (reducedMotion) fadeOut(effectsSpec) else shrinkVertically(spatialSizeSpec) + fadeOut(effectsSpec),
                label = "messageShareErrorBanner",
            ) {
                state.error?.let { message ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        AppText(
                            text = message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = state.status != null,
                enter = if (reducedMotion) fadeIn(effectsSpec) else expandVertically(spatialSizeSpec) + fadeIn(effectsSpec),
                exit = if (reducedMotion) fadeOut(effectsSpec) else shrinkVertically(spatialSizeSpec) + fadeOut(effectsSpec),
                label = "messageShareStatusBanner",
            ) {
                state.status?.let { message ->
                    AppText(
                        text = message,
                        color = AppContentColors.secondaryText(),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        AppHorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppTextButton(
                onClick = { if (onBack != null) onBack() else onDismiss() },
                enabled = !state.sending,
                modifier = Modifier.weight(1f),
            ) {
                AppText(stringResource(R.string.w15_cancel))
            }
            AppButton(
                onClick = { scope.launch { state.send { onSuccess(it); onDismiss() } } },
                enabled = !state.sending && state.selected.isNotEmpty(),
                modifier = Modifier.weight(1f),
            ) {
                val buttonKey = if (state.sending) -1 else state.selected.size
                AnimatedContent(
                    targetState = buttonKey,
                    contentKey = { it },
                    transitionSpec = {
                        if (reducedMotion || targetState == -1 || initialState == -1) {
                            fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)
                        } else if (targetState > initialState) {
                            (slideInVertically(spatialOffsetSpec) { it / 2 } + fadeIn(effectsSpec)) togetherWith
                                (slideOutVertically(spatialOffsetSpec) { -it / 2 } + fadeOut(effectsSpec))
                        } else {
                            (slideInVertically(spatialOffsetSpec) { -it / 2 } + fadeIn(effectsSpec)) togetherWith
                                (slideOutVertically(spatialOffsetSpec) { it / 2 } + fadeOut(effectsSpec))
                        }
                    },
                    label = "messageShareSendButtonState",
                ) { count ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (count == -1) {
                            AppCircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            AppText(stringResource(R.string.w15_sending))
                        } else {
                            AppText(stringResource(R.string.w15_shr_send_n_fmt, count))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedFriendChip(
    contact: ShareContact,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onRemove: () -> Unit,
) {
    Row(
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onRemove)
            .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PageAwareAsyncImage(
            model = contact.avatar,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        AppText(
            text = contact.name.ifBlank { stringResource(R.string.w15_user_id_fmt, contact.mid) },
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 96.dp),
        )
        AppIcon(
            imageVector = Icons.Rounded.Close,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun ShareContactRow(
    user: ShareContact,
    isSelected: Boolean,
    isCompleted: Boolean,
    enabled: Boolean,
    reducedMotion: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val rowBgColor = animateColorAsState(
        targetValue = when {
            isCompleted -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
            else -> Color.Transparent
        },
        animationSpec = AppMotionTokens.effectsSpec(),
        label = "shareContactRowBg",
    )
    val avatarScale = animateFloatAsState(
        targetValue = if (isSelected && !reducedMotion) 1.05f else 1f,
        animationSpec = AppMotionTokens.spatialStandardSpec(),
        label = "shareContactAvatarScale",
    )
    val effectsSpec = AppMotionTokens.effectsSpec<Float>()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .drawBehind { drawRect(rowBgColor.value) }
            .toggleable(
                value = isSelected || isCompleted,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onToggle,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.size(42.dp), contentAlignment = Alignment.Center) {
            PageAwareAsyncImage(
                model = user.avatar,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        val s = avatarScale.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = isSelected && !isCompleted,
                enter = if (reducedMotion) fadeIn(effectsSpec) else scaleIn(initialScale = 0.5f) + fadeIn(effectsSpec),
                exit = if (reducedMotion) fadeOut(effectsSpec) else scaleOut(targetScale = 0.5f) + fadeOut(effectsSpec),
                modifier = Modifier.align(Alignment.BottomEnd),
                label = "shareContactCheckBadge",
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(11.dp),
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AppText(
                text = user.name.ifBlank { stringResource(R.string.w15_user_id_fmt, user.mid) },
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                ),
                color = if (isCompleted) AppContentColors.secondaryText() else AppContentColors.primaryText(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isCompleted) {
                AppText(
                    text = stringResource(R.string.w15_done),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (isCompleted) {
            AppIcon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        } else {
            AppCheckbox(
                checked = isSelected,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

@Composable
private fun AddUidQuickActionRow(
    uid: Long,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(
            imageVector = Icons.Outlined.PersonAdd,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        AppText(
            text = "${stringResource(R.string.w15_shr_add_uid)} · $uid",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ContactListSkeletonPlaceholder() {
    val sweepState = rememberSkeletonSweepState(animated = true)
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val highlight = MaterialTheme.colorScheme.surfaceContainerLow
    val fill = remember(base, highlight, sweepState) {
        skeletonFill(base = base, highlight = highlight) { sweepState.value }
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(4) { index ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .skeletonBackground(color = fill, shape = CircleShape),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (index % 2 == 0) 0.55f else 0.42f)
                        .height(16.dp)
                        .skeletonBackground(color = fill, shape = RoundedCornerShape(8.dp)),
                )
            }
        }
    }
}

@Composable
private fun ContactListEmptyState(
    queryUid: Long?,
    hasError: Boolean,
    showMoreContacts: Boolean,
    moreLoaded: Boolean,
    busy: Boolean,
    onAddUid: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (queryUid != null) {
            AddUidQuickActionRow(uid = queryUid, enabled = !busy, onClick = onAddUid)
        }
        AppText(
            text = stringResource(R.string.w15_shr_no_contacts),
            style = MaterialTheme.typography.bodySmall,
            color = AppContentColors.secondaryText(),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showMoreContacts) {
                AppTextButton(enabled = !busy, onClick = onLoadMore) {
                    AppText(stringResource(if (moreLoaded) R.string.w15_shr_more_following else R.string.w15_shr_more_contacts))
                }
            }
            if (hasError) {
                AppTextButton(enabled = !busy, onClick = onRetry) {
                    AppText(stringResource(R.string.w15_retry_load))
                }
            }
        }
    }
}
