package com.programmersbox.animeworldtv.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.programmersbox.animeworldtv.settings.sections.AboutSection
import com.programmersbox.animeworldtv.settings.sections.AccountSection
import com.programmersbox.animeworldtv.settings.sections.AiSection
import com.programmersbox.animeworldtv.settings.sections.AppearanceSection
import com.programmersbox.animeworldtv.settings.sections.DataSection
import com.programmersbox.animeworldtv.settings.sections.PlayerSection
import com.programmersbox.animeworldtv.settings.sections.PrivacySection
import com.programmersbox.animeworldtv.settings.sections.SourcesSection
import com.programmersbox.animeworldtv.settings.sections.UpdatesSection

/** The left pane of Settings, in its order. */
enum class SettingsSection(val title: String, val icon: ImageVector) {
    Account("Account and sync", Icons.Default.AccountCircle),
    Sources("Sources and extensions", Icons.Default.Extension),
    Player("Player", Icons.Default.PlayCircle),
    Appearance("Appearance", Icons.Default.Palette),
    Updates("Updates", Icons.Default.Notifications),
    Ai("AI and translation", Icons.Default.AutoAwesome),
    Privacy("Privacy", Icons.Default.Shield),
    Data("Data", Icons.Default.Storage),
    About("About", Icons.Default.Info),
}

/** What a [SettingsSection] shows. */
internal interface SectionContent {
    /**
     * One short line below the title in the left pane. Null while it isn't known. It is there as long as the page, for
     * every section at once, so it may only follow something small that is stored.
     */
    @Composable
    fun state(): String?

    /**
     * The rows, as [SettingsRows] with this [modifier], and after them the panels they open. It is only there while the
     * section shows, so that is where to collect what the rows need.
     */
    @Composable
    fun Content(modifier: Modifier)
}

/** A section that isn't here isn't shown. */
internal val SettingsSections: Map<SettingsSection, SectionContent> = mapOf(
    SettingsSection.Account to AccountSection,
    SettingsSection.Sources to SourcesSection,
    SettingsSection.Player to PlayerSection,
    SettingsSection.Appearance to AppearanceSection,
    SettingsSection.Updates to UpdatesSection,
    SettingsSection.Ai to AiSection,
    SettingsSection.Privacy to PrivacySection,
    SettingsSection.Data to DataSection,
    SettingsSection.About to AboutSection,
)
