package com.android.purebilibili.feature.share

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.android.purebilibili.R
import com.android.purebilibili.core.network.NetworkModule
import com.android.purebilibili.core.plugin.skin.LocalUiSkinState
import com.android.purebilibili.core.plugin.skin.toSkinEmotePackage
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.LocalComponentMotionEnabled
import com.android.purebilibili.core.ui.LocalSystemReduceMotion
import com.android.purebilibili.core.ui.components.*
import com.android.purebilibili.core.ui.components.AppLazyRow as LazyRow
import com.android.purebilibili.core.ui.motion.AppMotionTokens
import com.android.purebilibili.core.util.localizedString
import com.android.purebilibili.data.model.response.*
import com.android.purebilibili.feature.dynamic.components.DynamicEmoteCatalog
import com.android.purebilibili.feature.message.ChatEmotePanel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** 发布与转发共用输入工具，提及和话题同时保留展示文字与资源身份。 */
@Composable
internal fun ShareRichTextTools(
    contentKey: String,
    enabled: Boolean,
    onAppend: (String) -> Unit,
    onMentions: (List<MentionSearchUser>) -> Boolean,
    onTopic: (DynamicTopicSearchItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var panel by remember(contentKey) { mutableStateOf("") }
    var query by remember(contentKey) { mutableStateOf("") }
    var users by remember(contentKey) { mutableStateOf<List<MentionSearchUser>>(emptyList()) }
    var selectedUsers by remember(contentKey) { mutableStateOf<List<MentionSearchUser>>(emptyList()) }
    var mentionLimitError by remember(contentKey) { mutableStateOf(false) }
    var topics by remember(contentKey) { mutableStateOf<List<DynamicTopicSearchItem>>(emptyList()) }
    val uiSkinState = LocalUiSkinState.current
    val skinEmotePkg = remember(uiSkinState) { uiSkinState.toSkinEmotePackage() }
    var remotePackages by remember { mutableStateOf(DynamicEmoteCatalog.snapshotPackages()) }
    val packages = remember(skinEmotePkg, remotePackages) {
        listOfNotNull(skinEmotePkg) + remotePackages
    }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val reducedMotion = LocalSystemReduceMotion.current || !LocalComponentMotionEnabled.current

    LaunchedEffect(contentKey, panel, query, retry) {
        if (panel.isBlank()) return@LaunchedEffect
        loading = true
        loadError = null
        try {
            if (panel == "emoji") {
                DynamicEmoteCatalog.ensureLoaded()
                remotePackages = DynamicEmoteCatalog.snapshotPackages()
            } else {
                delay(250)
                if (panel == "mention") {
                    val response = NetworkModule.api.searchMentionUsers(query.ifBlank { null })
                    check(response.code == 0) { response.message.ifBlank { localizedString(R.string.w15_shr_search_user_err, "搜索用户失败") } }
                    users = response.data?.groups.orEmpty().flatMap { it.items }.distinctBy { it.uid }
                } else {
                    val response = NetworkModule.api.searchDynamicPublishTopics(query.ifBlank { null })
                    check(response.code == 0) { response.message.ifBlank { localizedString(R.string.w15_shr_search_topic_err, "搜索话题失败") } }
                    topics = response.data?.topic_items.orEmpty()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            loadError = failure.message ?: localizedString(R.string.w15_load_failed, "加载失败")
        } finally {
            loading = false
        }
    }

    val spatialSpec = AppMotionTokens.spatialStandardSpec<IntSize>()
    val effectsSpec = AppMotionTokens.effectsSpec<Float>()

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShareToolPillButton(
                label = stringResource(R.string.w15_emote),
                icon = Icons.Outlined.Mood,
                active = panel == "emoji",
                enabled = enabled,
                onClick = { panel = if (panel == "emoji") "" else "emoji"; query = "" },
            )
            ShareToolPillButton(
                label = stringResource(R.string.w15_shr_mention_btn),
                icon = Icons.Outlined.AlternateEmail,
                active = panel == "mention",
                enabled = enabled,
                onClick = { panel = if (panel == "mention") "" else "mention"; query = "" },
            )
            ShareToolPillButton(
                label = stringResource(R.string.w15_shr_topic_btn),
                icon = Icons.Outlined.Tag,
                active = panel == "topic",
                enabled = enabled,
                onClick = { panel = if (panel == "topic") "" else "topic"; query = "" },
            )
        }

        AnimatedVisibility(
            visible = panel.isNotBlank(),
            enter = if (reducedMotion) fadeIn(effectsSpec) else expandVertically(spatialSpec) + fadeIn(effectsSpec),
            exit = if (reducedMotion) fadeOut(effectsSpec) else shrinkVertically(spatialSpec) + fadeOut(effectsSpec),
            label = "shareRichTextPanelVisibility",
        ) {
            AnimatedContent(
                targetState = panel,
                contentKey = { it },
                transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
                label = "shareRichTextPanelSwitch",
            ) { activePanel ->
                when (activePanel) {
                    "emoji" -> ChatEmotePanel(
                        packages = packages,
                        panelHeight = 180.dp,
                        loading = loading,
                        error = loadError,
                        onRetry = { retry++ },
                        onChoose = { if (enabled) onAppend(it) },
                    )
                    "mention" -> ShareMentionPickerPanel(
                        query = query,
                        onQueryChange = { query = it },
                        users = users,
                        selectedUsers = selectedUsers,
                        loading = loading,
                        loadError = loadError,
                        mentionLimitError = mentionLimitError,
                        enabled = enabled,
                        reducedMotion = reducedMotion,
                        onRetry = { retry++ },
                        onToggleUser = { user, checked ->
                            selectedUsers = if (checked) selectedUsers + user else selectedUsers.filterNot { it.uid == user.uid }
                            mentionLimitError = false
                        },
                        onRemoveSelected = { uid ->
                            selectedUsers = selectedUsers.filterNot { it.uid == uid }
                            mentionLimitError = false
                        },
                        onClear = {
                            selectedUsers = emptyList()
                            mentionLimitError = false
                        },
                        onInsert = {
                            if (onMentions(selectedUsers)) {
                                selectedUsers = emptyList()
                                mentionLimitError = false
                                panel = ""
                            } else {
                                mentionLimitError = true
                            }
                        },
                    )
                    "topic" -> ShareTopicPickerPanel(
                        query = query,
                        onQueryChange = { query = it },
                        topics = topics,
                        loading = loading,
                        loadError = loadError,
                        enabled = enabled,
                        onRetry = { retry++ },
                        onSelectTopic = { topic ->
                            onTopic(topic)
                            panel = ""
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareToolPillButton(
    label: String,
    icon: ImageVector,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = AppMotionTokens.effectsSpec(),
        label = "shareToolPillBg",
    )
    val contentColor = animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimaryContainer else AppContentColors.secondaryText(),
        animationSpec = AppMotionTokens.effectsSpec(),
        label = "shareToolPillFg",
    )
    val borderColor = animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.Transparent,
        animationSpec = AppMotionTokens.effectsSpec(),
        label = "shareToolPillBorder",
    )
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .drawBehind { drawRect(containerColor.value) }
            .border(1.dp, borderColor.value, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = contentColor.value,
        )
        AppText(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = contentColor.value,
            maxLines = 1,
        )
    }
}

@Composable
private fun ShareMentionPickerPanel(
    query: String,
    onQueryChange: (String) -> Unit,
    users: List<MentionSearchUser>,
    selectedUsers: List<MentionSearchUser>,
    loading: Boolean,
    loadError: String?,
    mentionLimitError: Boolean,
    enabled: Boolean,
    reducedMotion: Boolean,
    onRetry: () -> Unit,
    onToggleUser: (MentionSearchUser, Boolean) -> Unit,
    onRemoveSelected: (Long) -> Unit,
    onClear: () -> Unit,
    onInsert: () -> Unit,
) {
    val spatialSpec = AppMotionTokens.spatialStandardSpec<IntSize>()
    val effectsSpec = AppMotionTokens.effectsSpec<Float>()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppSearchField(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.w15_shr_search_user_hint),
            modifier = Modifier.fillMaxWidth(),
        )
        ShareToolSearchStatus(
            loading = loading,
            loadError = loadError,
            isEmpty = users.isEmpty(),
            onRetry = onRetry,
        )
        if (users.isNotEmpty()) {
            AppLazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 176.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(users, key = { it.uid }, contentType = { "mention_user" }) { user ->
                    val checked = selectedUsers.any { it.uid == user.uid }
                    val rowBg = animateColorAsState(
                        targetValue = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f) else Color.Transparent,
                        animationSpec = AppMotionTokens.effectsSpec(),
                        label = "mentionRowBg",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .drawBehind { drawRect(rowBg.value) }
                            .toggleable(
                                value = checked,
                                enabled = enabled,
                                role = Role.Checkbox,
                                onValueChange = { onToggleUser(user, it) },
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PageAwareAsyncImage(
                            model = user.face,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        )
                        AppText(
                            text = user.name,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
                            ),
                            color = AppContentColors.primaryText(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        AppCheckbox(
                            checked = checked,
                            onCheckedChange = null,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = selectedUsers.isNotEmpty(),
            enter = if (reducedMotion) fadeIn(effectsSpec) else expandVertically(spatialSpec) + fadeIn(effectsSpec),
            exit = if (reducedMotion) fadeOut(effectsSpec) else shrinkVertically(spatialSpec) + fadeOut(effectsSpec),
            label = "selectedMentionsStrip",
        ) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(selectedUsers, key = { it.uid }) { user ->
                    Row(
                        modifier = Modifier
                            .then(if (reducedMotion) Modifier else Modifier.animateItem())
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                            .clickable(enabled = enabled, role = Role.Button) { onRemoveSelected(user.uid) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppText(
                            text = "@${user.name}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                        )
                        AppIcon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = mentionLimitError,
            enter = if (reducedMotion) fadeIn(effectsSpec) else expandVertically(spatialSpec) + fadeIn(effectsSpec),
            exit = if (reducedMotion) fadeOut(effectsSpec) else shrinkVertically(spatialSpec) + fadeOut(effectsSpec),
            label = "mentionLimitError",
        ) {
            AppText(
                text = stringResource(R.string.w15_shr_mention_limit_err),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppTextButton(enabled = enabled && selectedUsers.isNotEmpty(), onClick = onClear) {
                AppText(stringResource(R.string.w15_clear))
            }
            Spacer(Modifier.weight(1f))
            AppTextButton(enabled = enabled && selectedUsers.isNotEmpty(), onClick = onInsert) {
                AppText(stringResource(R.string.w15_shr_insert_mentions_fmt, selectedUsers.size))
            }
        }
    }
}

@Composable
private fun ShareTopicPickerPanel(
    query: String,
    onQueryChange: (String) -> Unit,
    topics: List<DynamicTopicSearchItem>,
    loading: Boolean,
    loadError: String?,
    enabled: Boolean,
    onRetry: () -> Unit,
    onSelectTopic: (DynamicTopicSearchItem) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppSearchField(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.w15_shr_search_topic_hint),
            modifier = Modifier.fillMaxWidth(),
        )
        ShareToolSearchStatus(
            loading = loading,
            loadError = loadError,
            isEmpty = topics.isEmpty(),
            onRetry = onRetry,
        )
        if (topics.isNotEmpty()) {
            AppLazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 176.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(topics, key = { it.id }, contentType = { "share_topic" }) { topic ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = enabled, role = Role.Button) { onSelectTopic(topic) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(
                            imageVector = Icons.Outlined.Tag,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        AppText(
                            text = topic.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppContentColors.primaryText(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareToolSearchStatus(
    loading: Boolean,
    loadError: String?,
    isEmpty: Boolean,
    onRetry: () -> Unit,
) {
    when {
        loading -> Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppCircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            AppText(
                text = stringResource(R.string.w15_searching),
                style = MaterialTheme.typography.bodySmall,
                color = AppContentColors.secondaryText(),
            )
        }
        loadError != null -> Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                text = loadError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            AppTextButton(onClick = onRetry) {
                AppText(stringResource(R.string.w15_retry))
            }
        }
        isEmpty -> AppText(
            text = stringResource(R.string.w15_no_matches),
            style = MaterialTheme.typography.bodySmall,
            color = AppContentColors.secondaryText(),
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
        )
    }
}
