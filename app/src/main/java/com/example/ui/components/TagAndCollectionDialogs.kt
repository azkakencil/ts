package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.model.LutFolder
import com.example.domain.model.LutItem
import com.example.ui.theme.LabBlue
import com.example.ui.theme.LocalIsDarkMode

object CollectionPalette {
    val colors: List<Long> = listOf(
        0xFF0A84FFL, // Blue
        0xFF00A8B5L, // Teal
        0xFFF59E0BL, // Amber
        0xFFEF4444L, // Coral
        0xFF7C3AEDL, // Violet
        0xFF10B981L, // Emerald
        0xFFEC4899L, // Rose
        0xFF475569L  // Slate
    )

    val icons: List<Pair<String, ImageVector>> = listOf(
        "folder" to Icons.Rounded.Folder,
        "movie" to Icons.Rounded.Movie,
        "palette" to Icons.Rounded.Palette,
        "sunny" to Icons.Rounded.WbSunny,
        "night" to Icons.Rounded.NightsStay,
        "portrait" to Icons.Rounded.Face,
        "cafe" to Icons.Rounded.LocalCafe,
        "landscape" to Icons.Rounded.Landscape
    )

    fun iconFor(key: String): ImageVector =
        icons.firstOrNull { it.first == key }?.second ?: Icons.Rounded.Folder

    fun colorFor(hex: Long): Color = Color(hex.toInt())

    val starterTags: List<String> = listOf(
        "golden hour",
        "skin-safe",
        "vlog",
        "client",
        "reels",
        "low-light",
        "street",
        "wedding"
    )
}

@Composable
fun CollectionIconBadge(
    colorHex: Long,
    iconKey: String,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val tint = CollectionPalette.colorFor(colorHex)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(size * 0.3f))
    ) {
        Icon(
            imageVector = CollectionPalette.iconFor(iconKey),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateEditCollectionDialog(
    initialFolder: LutFolder? = null,
    isIndonesian: Boolean,
    cancelLabel: String,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, colorHex: Long, iconKey: String) -> Unit
) {
    var name by remember(initialFolder) { mutableStateOf(initialFolder?.name.orEmpty()) }
    var description by remember(initialFolder) { mutableStateOf(initialFolder?.description.orEmpty()) }
    var colorHex by remember(initialFolder) {
        mutableLongStateOf(initialFolder?.colorHex ?: CollectionPalette.colors.first())
    }
    var iconKey by remember(initialFolder) {
        mutableStateOf(initialFolder?.iconKey ?: "folder")
    }
    val isEditing = initialFolder != null
    val isDark = LocalIsDarkMode.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CollectionIconBadge(colorHex = colorHex, iconKey = iconKey, size = 38.dp)
                Text(
                    text = when {
                        isEditing && isIndonesian -> "Edit Koleksi"
                        isEditing -> "Edit Collection"
                        isIndonesian -> "Koleksi Kustom Baru"
                        else -> "New Custom Collection"
                    },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text(if (isIndonesian) "Nama koleksi" else "Collection name") },
                    placeholder = { Text(if (isIndonesian) "Mis. Vlog Bali 2026" else "e.g. Bali Vlog 2026") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("collection_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(100) },
                    label = { Text(if (isIndonesian) "Deskripsi (opsional)" else "Description (optional)") },
                    placeholder = {
                        Text(
                            if (isIndonesian) "Mood hangat untuk foto perjalanan"
                            else "Warm tones for travel stories"
                        )
                    },
                    maxLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("collection_desc_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isIndonesian) "Warna Kategori" else "Category Color",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CollectionPalette.colors.forEach { hex ->
                            val selected = colorHex == hex
                            val c = CollectionPalette.colorFor(hex)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { colorHex = hex }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(c)
                                        .border(
                                            width = if (selected) 2.5.dp else 0.dp,
                                            color = if (selected) {
                                                if (isDark) Color.White else Color(0xFF10141E)
                                            } else Color.Transparent,
                                            shape = CircleShape
                                        )
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isIndonesian) "Ikon" else "Icon",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CollectionPalette.icons.forEach { (key, icon) ->
                            val selected = iconKey == key
                            val tint = CollectionPalette.colorFor(colorHex)
                            Surface(
                                onClick = { iconKey = key },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) tint.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 0.8.dp,
                                    color = if (selected) tint else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = key,
                                        tint = if (selected) tint else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.trim().isNotEmpty()) {
                        onSave(name.trim(), description.trim(), colorHex, iconKey)
                    }
                },
                enabled = name.trim().isNotEmpty(),
                shape = CircleShape,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("collection_save_button")
            ) {
                Text(if (isEditing) (if (isIndonesian) "Simpan" else "Save") else (if (isIndonesian) "Buat" else "Create"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(cancelLabel)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagManagerDialog(
    item: LutItem,
    allLibraryTags: List<String>,
    isIndonesian: Boolean,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    val submitTag = {
        val clean = input.trim().removePrefix("#").replace(",", " ")
        if (clean.isNotEmpty()) {
            onAddTag(clean)
            input = ""
        }
    }
    val existingLower = remember(item.tags, item.userTags) {
        item.allTags.map { it.lowercase() }.toSet()
    }
    val suggestions = remember(allLibraryTags, existingLower) {
        (allLibraryTags + CollectionPalette.starterTags)
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.lowercase() !in existingLower }
            .distinctBy { it.lowercase() }
            .take(12)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isIndonesian) "Kelola Tag LUT" else "Manage LUT Tags",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(24) },
                        singleLine = true,
                        label = { Text(if (isIndonesian) "Tambah tag baru" else "Add custom tag") },
                        placeholder = { Text("golden hour") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitTag() }),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("lut_tag_input")
                    )
                    IconButton(
                        onClick = submitTag,
                        enabled = input.trim().isNotEmpty(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("lut_tag_add_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = if (isIndonesian) "Tambah tag" else "Add tag",
                            tint = if (input.trim().isNotEmpty()) LabBlue else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (item.userTags.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isIndonesian) "Tag Kustom Anda" else "Your Custom Tags",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            item.userTags.forEach { tag ->
                                InputChip(
                                    selected = true,
                                    onClick = { onRemoveTag(tag) },
                                    label = { Text("#$tag", maxLines = 1) },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = if (isIndonesian) "Hapus tag" else "Remove tag",
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    shape = CircleShape,
                                    colors = InputChipDefaults.inputChipColors(
                                        selectedContainerColor = LabBlue.copy(alpha = 0.16f),
                                        selectedLabelColor = LabBlue,
                                        selectedTrailingIconColor = LabBlue
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }

                if (item.tags.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (isIndonesian) "Tag Bawaan" else "Built-in Tags",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item.tags.forEach { tag ->
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (suggestions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (isIndonesian) "Saran Cepat" else "Quick Suggestions",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            suggestions.forEach { suggestion ->
                                SuggestionChip(
                                    onClick = { onAddTag(suggestion) },
                                    label = { Text("+ $suggestion", maxLines = 1) },
                                    shape = CircleShape,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isIndonesian) "Selesai" else "Done")
            }
        }
    )
}
