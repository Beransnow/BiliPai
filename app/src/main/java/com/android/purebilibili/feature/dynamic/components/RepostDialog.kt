package com.android.purebilibili.feature.dynamic.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.purebilibili.R
import com.android.purebilibili.core.network.DynamicRepostContentItem
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.AppModalBottomSheet
import com.android.purebilibili.core.ui.AppModalPresentation
import com.android.purebilibili.core.ui.components.*
import com.android.purebilibili.core.ui.components.appVerticalScroll as verticalScroll
import com.android.purebilibili.core.ui.motion.AppMotionTokens
import com.android.purebilibili.data.model.response.DynamicCreateTopic
import com.android.purebilibili.feature.share.ShareRichTextTools
import com.android.purebilibili.feature.share.buildShareRichContents
import com.android.purebilibili.feature.video.viewmodel.CommentMention
import com.android.purebilibili.feature.video.viewmodel.editCommentMentions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepostDialog(
    onDismiss: () -> Unit,
    contentKey: String = "repost",
    modifier: Modifier = Modifier,
    previewAuthor: String? = null,
    previewSummary: String? = null,
    onRepost: (String, Boolean, List<DynamicRepostContentItem>, DynamicCreateTopic?, (Boolean) -> Unit) -> Unit,
) {
    var text by remember(contentKey) { mutableStateOf("") }
    var mentions by remember(contentKey) { mutableStateOf<List<CommentMention>>(emptyList()) }
    var topic by remember(contentKey) { mutableStateOf<DynamicCreateTopic?>(null) }
    var alsoComment by remember(contentKey) { mutableStateOf(false) }
    var posting by remember(contentKey) { mutableStateOf(false) }
    val config = LocalConfiguration.current
    val isSideSheet = config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.screenWidthDp >= 600
    val counterColor by animateColorAsState(
        targetValue = if (text.length >= 1800) MaterialTheme.colorScheme.error else AppContentColors.secondaryText(),
        animationSpec = AppMotionTokens.effectsSpec(),
        label = "repostCharCounterColor",
    )
    val effectsSpec = AppMotionTokens.effectsSpec<Float>()

    AppModalBottomSheet(
        modifier = modifier,
        presentationOverride = if (isSideSheet) AppModalPresentation.SideSheet else null,
        dragHandle = if (isSideSheet) null else ({ BottomSheetDefaults.DragHandle() }),
        onDismissRequest = { if (!posting) onDismiss() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(
                    if (isSideSheet) {
                        Modifier.fillMaxHeight()
                    } else {
                        Modifier.heightIn(max = (config.screenHeightDp * 0.85f).dp)
                    },
                )
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = if (isSideSheet) 12.dp else 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppText(
                    text = stringResource(R.string.w11_repost_dynamic),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                AppText(
                    text = "${text.length}/2000",
                    style = MaterialTheme.typography.labelSmall,
                    color = counterColor,
                )
            }
            Column(
                Modifier
                    .weight(1f, fill = isSideSheet)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!previewAuthor.isNullOrBlank() || !previewSummary.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!previewAuthor.isNullOrBlank()) {
                            AppText(
                                text = "@$previewAuthor",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!previewSummary.isNullOrBlank()) {
                            AppText(
                                text = previewSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = AppContentColors.secondaryText(),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                AppTextField(
                    value = text,
                    onValueChange = {
                        if (!posting) {
                            val next = it.take(2000)
                            mentions = editCommentMentions(mentions, text, next, next.length)
                            text = next
                        }
                    },
                    placeholder = stringResource(R.string.w11_repost_hint),
                    singleLine = false,
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                ShareRichTextTools(
                    contentKey = contentKey,
                    enabled = !posting,
                    onAppend = { text = (text + it).take(2000) },
                    onMentions = { selected ->
                        val nextText = text + selected.joinToString(separator = "") { "@${it.name} " }
                        if (nextText.length <= 2000) {
                            mentions = editCommentMentions(mentions, text, nextText, nextText.length, selected)
                            text = nextText
                            true
                        } else false
                    },
                    onTopic = { selected ->
                        text = (text + "#${selected.name}# ").take(2000)
                        topic = DynamicCreateTopic(selected.id, selected.name)
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .toggleable(
                            value = alsoComment,
                            enabled = !posting,
                            role = Role.Checkbox,
                            onValueChange = { alsoComment = it },
                        )
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppCheckbox(
                        checked = alsoComment,
                        onCheckedChange = null,
                        enabled = !posting,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                    AppText(
                        text = stringResource(R.string.w11_also_comment),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppContentColors.primaryText(),
                    )
                }
                Spacer(Modifier.height(4.dp))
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
                    onClick = onDismiss,
                    enabled = !posting,
                    modifier = Modifier.weight(1f),
                ) {
                    AppText(stringResource(R.string.w11_cancel))
                }
                AppButton(
                    onClick = {
                        if (!posting) {
                            posting = true
                            onRepost(
                                text,
                                alsoComment,
                                buildShareRichContents(text, mentions),
                                topic?.takeIf { "#${it.name}#" in text },
                            ) { success -> if (!success) posting = false }
                        }
                    },
                    enabled = !posting,
                    modifier = Modifier.weight(1f),
                ) {
                    AnimatedContent(
                        targetState = posting,
                        contentKey = { it },
                        transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
                        label = "repostSubmitButtonState",
                    ) { isPosting ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isPosting) {
                                AppCircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            }
                            AppText(stringResource(if (isPosting) R.string.w11_reposting_dots else R.string.w11_forward))
                        }
                    }
                }
            }
        }
    }
}
