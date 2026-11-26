package com.example.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CatalogTheme
import com.example.ui.room.RoomThemeBackdrop
import com.example.ui.theme.ResolvedRoomTheme

private data class ThemeTemplateSeed(
    val label: String,
    val name: String,
    val subtitle: String,
    val seasonTag: String,
    val ambientEffect: String,
    val isDark: Boolean,
    val bgHex: String,
    val bgGlowHex: String,
    val primaryHex: String,
    val secondaryHex: String,
    val myBubbleHex: String,
    val myTextHex: String,
    val partnerBubbleHex: String,
    val partnerTextHex: String,
    val inputBarHex: String,
)

private val FESTIVAL_TEMPLATES = listOf(
    ThemeTemplateSeed(
        label = "Tihar Gold",
        name = "Tihar Sparkle Night",
        subtitle = "Warm marigold lamps & golden jhilimili",
        seasonTag = "Festival",
        ambientEffect = "FESTIVAL_LIGHTS",
        isDark = true,
        bgHex = "#140B08",
        bgGlowHex = "#3A1C10",
        primaryHex = "#FFBE3B",
        secondaryHex = "#FF6B6B",
        myBubbleHex = "#6B2D0F",
        myTextHex = "#FFF8E7",
        partnerBubbleHex = "#241612",
        partnerTextHex = "#FFEEDB",
        inputBarHex = "#1B100C",
    ),
    ThemeTemplateSeed(
        label = "Winter Snow",
        name = "Himalayan Winter",
        subtitle = "Crisp midnight sapphire & gentle snow",
        seasonTag = "Winter",
        ambientEffect = "SNOW",
        isDark = true,
        bgHex = "#09111F",
        bgGlowHex = "#172E4E",
        primaryHex = "#7DD3FC",
        secondaryHex = "#A5F3FC",
        myBubbleHex = "#0E4A6F",
        myTextHex = "#F0F9FF",
        partnerBubbleHex = "#16243A",
        partnerTextHex = "#E2E8F0",
        inputBarHex = "#0E182A",
    ),
    ThemeTemplateSeed(
        label = "Sakura Hearts",
        name = "Spring Love Petals",
        subtitle = "Soft rose dusk & floating hearts",
        seasonTag = "Romantic",
        ambientEffect = "HEARTS",
        isDark = true,
        bgHex = "#180B14",
        bgGlowHex = "#3F1731",
        primaryHex = "#F472B6",
        secondaryHex = "#FDBA74",
        myBubbleHex = "#6D1D4A",
        myTextHex = "#FFF1F7",
        partnerBubbleHex = "#281523",
        partnerTextHex = "#FCE7F3",
        inputBarHex = "#1E0F1A",
    ),
    ThemeTemplateSeed(
        label = "Daylight Blossom",
        name = "Crisp Floral Day",
        subtitle = "Bright airy linen & readable contrast",
        seasonTag = "Daylight",
        ambientEffect = "SPARKLES",
        isDark = false,
        bgHex = "#F4F7FB",
        bgGlowHex = "#DDEAFE",
        primaryHex = "#2563EB",
        secondaryHex = "#DB2777",
        myBubbleHex = "#1D4ED8",
        myTextHex = "#FFFFFF",
        partnerBubbleHex = "#FFFFFF",
        partnerTextHex = "#0F172A",
        inputBarHex = "#E8EEF7",
    ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminThemesTab(
    themes: List<CatalogTheme>,
    isBusy: Boolean,
    onAddTheme: (
        name: String,
        subtitle: String,
        seasonTag: String,
        wallpaperUrl: String,
        ambientEffect: String,
        audienceScope: String,
        isDark: Boolean,
        bgHex: String,
        bgGlowHex: String,
        primaryHex: String,
        secondaryHex: String,
        myBubbleHex: String,
        myTextHex: String,
        partnerBubbleHex: String,
        partnerTextHex: String,
        inputBarHex: String,
    ) -> Unit,
    onToggleActive: (CatalogTheme) -> Unit,
    onDeleteTheme: (String) -> Unit,
) {
    val defaultSeed = FESTIVAL_TEMPLATES.first()
    var name by remember { mutableStateOf(defaultSeed.name) }
    var subtitle by remember { mutableStateOf(defaultSeed.subtitle) }
    var seasonTag by remember { mutableStateOf(defaultSeed.seasonTag) }
    var wallpaperUrl by remember { mutableStateOf("") }
    var ambientEffect by remember { mutableStateOf(defaultSeed.ambientEffect) }
    var audienceScope by remember { mutableStateOf("BOTH") }
    var isDark by remember { mutableStateOf(defaultSeed.isDark) }
    var bgHex by remember { mutableStateOf(defaultSeed.bgHex) }
    var bgGlowHex by remember { mutableStateOf(defaultSeed.bgGlowHex) }
    var primaryHex by remember { mutableStateOf(defaultSeed.primaryHex) }
    var secondaryHex by remember { mutableStateOf(defaultSeed.secondaryHex) }
    var myBubbleHex by remember { mutableStateOf(defaultSeed.myBubbleHex) }
    var myTextHex by remember { mutableStateOf(defaultSeed.myTextHex) }
    var partnerBubbleHex by remember { mutableStateOf(defaultSeed.partnerBubbleHex) }
    var partnerTextHex by remember { mutableStateOf(defaultSeed.partnerTextHex) }
    var inputBarHex by remember { mutableStateOf(defaultSeed.inputBarHex) }

    val previewTheme = remember(
        name, subtitle, seasonTag, wallpaperUrl, ambientEffect, isDark,
        bgHex, bgGlowHex, primaryHex, secondaryHex, myBubbleHex, myTextHex,
        partnerBubbleHex, partnerTextHex, inputBarHex
    ) {
        ResolvedRoomTheme.fromCatalogTheme(
            CatalogTheme(
                themeId = "preview",
                name = name.ifBlank { "Theme Preview" },
                subtitle = subtitle,
                seasonTag = seasonTag,
                wallpaperUrl = wallpaperUrl,
                ambientEffect = ambientEffect,
                isDark = isDark,
                bgHex = bgHex,
                bgGlowHex = bgGlowHex,
                primaryHex = primaryHex,
                secondaryHex = secondaryHex,
                myBubbleHex = myBubbleHex,
                myTextHex = myTextHex,
                partnerBubbleHex = partnerBubbleHex,
                partnerTextHex = partnerTextHex,
                inputBarHex = inputBarHex,
            )
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Seasonal, Festival & Wallpaper Theme Studio", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Pick a seasonal starter palette or customize crisp HTTPS wallpaper, jhilimili/sparkles, and matching chat bubble + text colors.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Text("Quick Starter Palettes", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FESTIVAL_TEMPLATES.forEach { seed ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        name = seed.name
                                        subtitle = seed.subtitle
                                        seasonTag = seed.seasonTag
                                        ambientEffect = seed.ambientEffect
                                        isDark = seed.isDark
                                        bgHex = seed.bgHex
                                        bgGlowHex = seed.bgGlowHex
                                        primaryHex = seed.primaryHex
                                        secondaryHex = seed.secondaryHex
                                        myBubbleHex = seed.myBubbleHex
                                        myTextHex = seed.myTextHex
                                        partnerBubbleHex = seed.partnerBubbleHex
                                        partnerTextHex = seed.partnerTextHex
                                        inputBarHex = seed.inputBarHex
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .background(ResolvedRoomTheme.parseHexColor(seed.primaryHex, Color.Yellow), CircleShape)
                                    )
                                    Text(seed.label, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    // Live Chat Bubble & Sparkle Wallpaper Preview
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(155.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, previewTheme.primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
                    ) {
                        RoomThemeBackdrop(theme = previewTheme)
                        Column(
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${previewTheme.displayName} • ${previewTheme.seasonTag}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = previewTheme.onBackground,
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = previewTheme.partnerBubbleColor,
                                modifier = Modifier.align(Alignment.Start),
                            ) {
                                Text(
                                    text = "Partner message preview",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = previewTheme.partnerTextColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = previewTheme.myBubbleColor,
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text(
                                    text = "My message with readable text ✨",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = previewTheme.myTextColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = previewTheme.inputBarColor,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "Input bar tone",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = previewTheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Theme Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f).testTag("admin_theme_name"),
                        )
                        OutlinedTextField(
                            value = seasonTag,
                            onValueChange = { seasonTag = it },
                            label = { Text("Season Tag") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    OutlinedTextField(
                        value = subtitle,
                        onValueChange = { subtitle = it },
                        label = { Text("Short Subtitle") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = wallpaperUrl,
                        onValueChange = { wallpaperUrl = it },
                        label = { Text("Custom Wallpaper Image URL (optional https://...)") },
                        placeholder = { Text("https://.../wallpaper.jpg (displayed crisp, no blur)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_theme_wallpaper_url"),
                    )

                    Text("Jhilimili / Ambient Sparkle Effect", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            "NONE" to "None",
                            "SPARKLES" to "Sparkles ✨",
                            "FESTIVAL_LIGHTS" to "Festival Jhilimili 🪔",
                            "HEARTS" to "Hearts 💕",
                            "SNOW" to "Snow ❄️",
                        ).forEach { (key, lbl) ->
                            FilterChip(
                                selected = ambientEffect == key,
                                onClick = { ambientEffect = key },
                                label = { Text(lbl) },
                            )
                        }
                    }

                    Text("Room Availability (Audience Scope)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            "BOTH" to "All Rooms",
                            "FAMILY_ONLY" to "Family Safe Only",
                            "PRIVATE_ADULT" to "18+ Private Only",
                        ).forEach { (scopeKey, lbl) ->
                            FilterChip(
                                selected = audienceScope == scopeKey,
                                onClick = { audienceScope = scopeKey },
                                label = { Text(lbl) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Dark Text Contrast Base", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = isDark, onCheckedChange = { isDark = it })
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HexField(label = "Background", value = bgHex, onChange = { bgHex = it }, modifier = Modifier.weight(1f))
                        HexField(label = "Top Glow", value = bgGlowHex, onChange = { bgGlowHex = it }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HexField(label = "Accent Primary", value = primaryHex, onChange = { primaryHex = it }, modifier = Modifier.weight(1f))
                        HexField(label = "Accent Second", value = secondaryHex, onChange = { secondaryHex = it }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HexField(label = "My Bubble", value = myBubbleHex, onChange = { myBubbleHex = it }, modifier = Modifier.weight(1f))
                        HexField(label = "My Text", value = myTextHex, onChange = { myTextHex = it }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HexField(label = "Partner Bubble", value = partnerBubbleHex, onChange = { partnerBubbleHex = it }, modifier = Modifier.weight(1f))
                        HexField(label = "Partner Text", value = partnerTextHex, onChange = { partnerTextHex = it }, modifier = Modifier.weight(1f))
                    }
                    HexField(label = "Chat Input Bar Color", value = inputBarHex, onChange = { inputBarHex = it }, modifier = Modifier.fillMaxWidth())

                    Button(
                        onClick = {
                            onAddTheme(
                                name, subtitle, seasonTag, wallpaperUrl, ambientEffect, audienceScope, isDark,
                                bgHex, bgGlowHex, primaryHex, secondaryHex,
                                myBubbleHex, myTextHex, partnerBubbleHex, partnerTextHex, inputBarHex
                            )
                        },
                        enabled = !isBusy && name.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_publish_theme_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("Publish Theme to Rooms")
                    }
                }
            }
        }

        item {
            Text("Published Custom Themes (${themes.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(themes, key = { it.themeId }) { theme ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(
                                    ResolvedRoomTheme.parseHexColor(theme.bgHex, Color.Black),
                                    CircleShape,
                                )
                                .border(
                                    2.5.dp,
                                    ResolvedRoomTheme.parseHexColor(theme.primaryHex, Color.Yellow),
                                    CircleShape,
                                )
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(theme.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val scopeLabel = when (theme.audienceScope) {
                                "FAMILY_ONLY" -> "Family Safe"
                                "PRIVATE_ADULT" -> "18+ Private"
                                else -> "All Rooms"
                            }
                            Text(
                                text = "${theme.seasonTag} • $scopeLabel • ${theme.ambientEffect}" +
                                    if (theme.wallpaperUrl.isNotBlank()) " • Wallpaper" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = theme.active, onCheckedChange = { onToggleActive(theme) })
                        IconButton(onClick = { onDeleteTheme(theme.themeId) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete theme", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HexField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val swatchColor = remember(value) { ResolvedRoomTheme.parseHexColor(value, Color.Gray) }
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(7)) },
        label = { Text(label) },
        singleLine = true,
        leadingIcon = {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .background(swatchColor, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
        },
        modifier = modifier,
    )
}
