package com.android.purebilibili.feature.settings

import com.android.purebilibili.R
import com.android.purebilibili.core.store.SettingsIconGlyphs
import com.android.purebilibili.core.ui.AppSemanticIconFamily
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsSemanticIconPolicyTest {
    @Test
    fun materialPreset_usesSharedSettingsVectors() {
        assertEquals(R.drawable.ms_home_24, resolveSettingsIconResource(SettingsIconRole.HOME_FEED))
        assertEquals(R.drawable.ph_house_24, resolveSettingsIconResource(SettingsIconRole.HOME_FEED, SettingsIconGlyphs.PHOSPHOR))
        assertEquals(R.drawable.ph_archive_24, resolveSettingsIconResource(SettingsIconRole.DATA_BACKUP, SettingsIconGlyphs.PHOSPHOR))
        assertEquals(R.drawable.ph_terminal_window_24, resolveSettingsIconResource(SettingsIconRole.DIAGNOSTICS, SettingsIconGlyphs.PHOSPHOR))
    }

    @Test
    fun miuixPreset_keepsMiuixSizingAroundSemanticVectors() {
        assertEquals(19, resolveSettingsSemanticIconSizeDp(SettingsIconRole.HOME_FEED, AppSemanticIconFamily.MIUIX))
    }

    @Test
    fun batteryStatus_usesBatteryResourceInsteadOfPhoneGlyph() {
        assertEquals(
            R.drawable.ph_battery_full_24,
            resolveSettingsIconResource(SettingsIconRole.BATTERY_STATUS, SettingsIconGlyphs.PHOSPHOR),
        )
    }

    @Test
    fun commentCheckHistory_usesDedicatedIconDistinctFromTelemetryAndPermission() {
        val history = resolveSettingsIconResource(SettingsIconRole.COMMENT_CHECK_HISTORY)
        assertEquals(R.drawable.ic_settings_comment_check_history_24, history)
        assertTrue(history != resolveSettingsIconResource(SettingsIconRole.TELEMETRY_PRIVACY))
        assertTrue(history != resolveSettingsIconResource(SettingsIconRole.PERMISSION))
        assertTrue(history != resolveSettingsIconResource(SettingsIconRole.COMMENT_VISIBILITY_CHECK))
    }

    @Test
    fun homeFeedAndDynamicPage_rolesResolveToDistinctResourcesInAllGlyphSets() {
        val roles = listOf(
            SettingsIconRole.MEMBER_SHOP,
            SettingsIconRole.DYNAMIC_CONTENT_NOTICE,
            SettingsIconRole.BLOCK_GOODS_DYNAMIC,
            SettingsIconRole.BLOCK_GOODS_REPLY,
            SettingsIconRole.FEED_API,
            SettingsIconRole.REFRESH_COUNT,
            SettingsIconRole.DYNAMIC_RETURN_AUTO_REFRESH,
            SettingsIconRole.DYNAMIC_UP_LIST,
            SettingsIconRole.DYNAMIC_UP_LIST_SELF,
            SettingsIconRole.LIVE_TAB_UNIFIED_SEARCH,
            SettingsIconRole.SEARCH_HISTORY_VISIBLE_LIMIT,
            SettingsIconRole.RECOMMEND_DEDUPE_MAX_IMPRESSIONS,
            SettingsIconRole.RECOMMEND_DEDUPE_COOLDOWN_DAYS,
            SettingsIconRole.RECOMMEND_DEDUPE_COUNT_BADGE,
            SettingsIconRole.DYNAMIC_UP_UPDATE_RED_DOT,
            SettingsIconRole.DYNAMIC_UP_LIST_SORT,
            SettingsIconRole.INTERACTION_COMMENT,
            SettingsIconRole.DYNAMIC_VISIBILITY_CHECK,
            SettingsIconRole.DYNAMIC_PREVIEW_TEXT,
            SettingsIconRole.GRID_COLUMNS,
            SettingsIconRole.HEADER_COLLAPSE,
            SettingsIconRole.DYNAMIC_FEED_LAYOUT,
            SettingsIconRole.DYNAMIC_TAB_VISIBILITY,
        )
        for (glyphs in listOf(SettingsIconGlyphs.ORIGINAL, SettingsIconGlyphs.PHOSPHOR)) {
            val resolved = roles.map { resolveSettingsIconResource(it, glyphs) }
            assertEquals(
                roles.size,
                resolved.toSet().size,
                "Duplicate icon resources in HomeFeed/Dynamic settings for $glyphs",
            )
        }
    }

    @Test
    fun settingsSource_hasNoLegacyComposeMaterialIconReferences() {
        val source = File("app/src/main/java/com/android/purebilibili/feature/settings")
            .walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertTrue("androidx.compose.material.icons" !in source)
        assertTrue(Regex("""(?<!App)(?<!Miuix)Icons\.""").find(source) == null)
    }
}
