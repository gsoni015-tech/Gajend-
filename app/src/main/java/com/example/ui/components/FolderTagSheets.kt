package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.unit.sp
import com.example.data.local.CustomFolderEntity
import com.example.data.local.CustomTagEntity

val FOLDER_TAG_COLORS: List<Long> = listOf(
    0xFF1E3A8AL, // Royal Blue
    0xFF0F766EL, // Teal
    0xFFD97706L, // Amber
    0xFF7C3AEDL, // Purple
    0xFFDC2626L, // Crimson
    0xFF059669L  // Emerald
)

@Composable
fun FolderAndTagFilterStrip(
    folders: List<CustomFolderEntity>,
    tags: List<CustomTagEntity>,
    activeFolderId: String?,
    activeTagId: String?,
    folderCounts: Map<String, Int>,
    tagCounts: Map<String, Int>,
    onSelectFolder: (String?) -> Unit,
    onSelectTag: (String?) -> Unit,
    onOpenManage: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Quick Manage / Create Folder & Tag chip
        Surface(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenManage)
                .testTag("manage_folders_tags_chip"),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (folders.isEmpty() && tags.isEmpty()) Icons.Default.CreateNewFolder else Icons.Default.Settings,
                    contentDescription = "Manage Folders and Tags",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (folders.isEmpty() && tags.isEmpty()) "New Folder" else "Folders",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }

        // Active Clear chip
        if (activeFolderId != null || activeTagId != null) {
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        onSelectFolder(null)
                        onSelectTag(null)
                    }
                    .testTag("clear_folder_tag_filter_chip"),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear filter",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Clear",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Custom Folders
        folders.forEach { folder ->
            val selected = folder.id == activeFolderId
            val accent = Color(folder.colorHex)
            val count = folderCounts[folder.id] ?: 0
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectFolder(folder.id) }
                    .testTag("folder_filter_chip_${folder.id}"),
                shape = RoundedCornerShape(10.dp),
                color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) accent else MaterialTheme.colorScheme.outline
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (selected) Icons.Default.FolderOpen else Icons.Default.Folder,
                        contentDescription = folder.name,
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (count > 0) "${folder.name} ($count)" else folder.name,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Custom Tags
        tags.forEach { tag ->
            val selected = tag.id == activeTagId
            val accent = Color(tag.colorHex)
            val count = tagCounts[tag.id] ?: 0
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onSelectTag(tag.id) }
                    .testTag("tag_filter_chip_${tag.id}"),
                shape = RoundedCornerShape(18.dp),
                color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) accent else MaterialTheme.colorScheme.outline
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (count > 0) "#${tag.name} ($count)" else "#${tag.name}",
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssignFolderAndTagsSheet(
    title: String,
    folders: List<CustomFolderEntity>,
    tags: List<CustomTagEntity>,
    initialFolderId: String?,
    initialTagIds: Set<String>,
    isBulkMode: Boolean = false,
    onCreateFolder: (String, Long) -> Unit,
    onCreateTag: (String, Long) -> Unit,
    onSave: (folderId: String?, tagIds: Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFolderId by remember(initialFolderId) { mutableStateOf(initialFolderId) }
    var selectedTagIds by remember(initialTagIds) { mutableStateOf(initialTagIds) }
    var newFolderName by remember { mutableStateOf("") }
    var newTagName by remember { mutableStateOf("") }
    var showAddFolder by remember { mutableStateOf(false) }
    var showAddTag by remember { mutableStateOf(false) }
    var pickedColor by remember { mutableLongStateOf(FOLDER_TAG_COLORS.first()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp)
        ) {
            Text(
                text = if (isBulkMode) "Organize Selected Files" else "Folder & Tags",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = title,
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Folder section header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Folder",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = { showAddFolder = !showAddFolder },
                    modifier = Modifier.testTag("sheet_new_folder_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Folder", fontSize = 12.sp)
                }
            }

            if (showAddFolder) {
                InlineCreateRow(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = "Folder name (e.g. Bills)",
                    pickedColor = pickedColor,
                    onPickColor = { pickedColor = it },
                    onConfirm = {
                        if (newFolderName.isNotBlank()) {
                            onCreateFolder(newFolderName.trim(), pickedColor)
                            newFolderName = ""
                            showAddFolder = false
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            // None / Remove from folder option
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { selectedFolderId = null }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = selectedFolderId == null, onClick = { selectedFolderId = null })
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBulkMode) "No folder change / Unfiled" else "Unfiled (No folder)",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            folders.forEach { folder ->
                val accent = Color(folder.colorHex)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { selectedFolderId = folder.id }
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selectedFolderId == folder.id,
                        onClick = { selectedFolderId = folder.id }
                    )
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = folder.name,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            // Tags section header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tags",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = { showAddTag = !showAddTag },
                    modifier = Modifier.testTag("sheet_new_tag_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Tag", fontSize = 12.sp)
                }
            }

            if (showAddTag) {
                InlineCreateRow(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    placeholder = "Tag name (e.g. Urgent)",
                    pickedColor = pickedColor,
                    onPickColor = { pickedColor = it },
                    onConfirm = {
                        if (newTagName.isNotBlank()) {
                            onCreateTag(newTagName.trim(), pickedColor)
                            newTagName = ""
                            showAddTag = false
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (tags.isEmpty()) {
                Text(
                    text = "No tags yet. Create one above to label files across folders.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            } else {
                tags.forEach { tag ->
                    val checked = tag.id in selectedTagIds
                    val accent = Color(tag.colorHex)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                selectedTagIds = if (checked) selectedTagIds - tag.id else selectedTagIds + tag.id
                            }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedTagIds = if (isChecked) selectedTagIds + tag.id else selectedTagIds - tag.id
                            }
                        )
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "#${tag.name}",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSave(selectedFolderId, selectedTagIds) },
                    modifier = Modifier.testTag("save_folder_tags_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save")
                }
            }
        }
    }
}

@Composable
fun ManageFoldersAndTagsDialog(
    folders: List<CustomFolderEntity>,
    tags: List<CustomTagEntity>,
    onCreateFolder: (String, Long) -> Unit,
    onUpdateFolder: (String, String, Long) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onCreateTag: (String, Long) -> Unit,
    onUpdateTag: (String, String, Long) -> Unit,
    onDeleteTag: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    var nameInput by remember { mutableStateOf("") }
    var pickedColor by remember { mutableLongStateOf(FOLDER_TAG_COLORS.first()) }
    var editingId by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Manage Folders & Tags", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TabRow(selectedTabIndex = activeTab) {
                    Tab(
                        selected = activeTab == 0,
                        onClick = {
                            activeTab = 0
                            editingId = null
                            nameInput = ""
                        },
                        text = { Text("Folders (${folders.size})") }
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = {
                            activeTab = 1
                            editingId = null
                            nameInput = ""
                        },
                        text = { Text("Tags (${tags.size})") }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Deleting a label never deletes your real files.",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(8.dp))

                InlineCreateRow(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    placeholder = if (activeTab == 0) "Folder name..." else "Tag name...",
                    pickedColor = pickedColor,
                    onPickColor = { pickedColor = it },
                    confirmLabel = if (editingId != null) "Update" else "Add",
                    onConfirm = {
                        val trimmed = nameInput.trim()
                        if (trimmed.isEmpty()) return@InlineCreateRow
                        if (activeTab == 0) {
                            val id = editingId
                            if (id != null) onUpdateFolder(id, trimmed, pickedColor)
                            else onCreateFolder(trimmed, pickedColor)
                        } else {
                            val id = editingId
                            if (id != null) onUpdateTag(id, trimmed, pickedColor)
                            else onCreateTag(trimmed, pickedColor)
                        }
                        nameInput = ""
                        editingId = null
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (activeTab == 0) {
                        if (folders.isEmpty()) {
                            item {
                                Text(
                                    "No custom folders yet.",
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        } else {
                            items(folders, key = { it.id }) { folder ->
                                LabelManageRow(
                                    name = folder.name,
                                    color = Color(folder.colorHex),
                                    isFolder = true,
                                    onEdit = {
                                        editingId = folder.id
                                        nameInput = folder.name
                                        pickedColor = folder.colorHex
                                    },
                                    onDelete = { onDeleteFolder(folder.id) }
                                )
                            }
                        }
                    } else {
                        if (tags.isEmpty()) {
                            item {
                                Text(
                                    "No custom tags yet.",
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        } else {
                            items(tags, key = { it.id }) { tag ->
                                LabelManageRow(
                                    name = "#${tag.name}",
                                    color = Color(tag.colorHex),
                                    isFolder = false,
                                    onEdit = {
                                        editingId = tag.id
                                        nameInput = tag.name
                                        pickedColor = tag.colorHex
                                    },
                                    onDelete = { onDeleteTag(tag.id) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun InlineCreateRow(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    pickedColor: Long,
    onPickColor: (Long) -> Unit,
    confirmLabel: String = "Add",
    onConfirm: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = { Text(placeholder, fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onConfirm,
                enabled = value.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(confirmLabel, fontSize = 12.5.sp)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FOLDER_TAG_COLORS.forEach { colorLong ->
                val selected = colorLong == pickedColor
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(colorLong))
                        .then(
                            if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            else Modifier
                        )
                        .clickable { onPickColor(colorLong) },
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected color",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LabelManageRow(
    name: String,
    color: Color,
    isFolder: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isFolder) Icons.Default.Folder else Icons.AutoMirrored.Filled.Label,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = name,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Rename $name",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete $name",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

enum class FolderTransferMode {
    MOVE,
    COPY
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveOrCopyFolderSheet(
    mode: FolderTransferMode,
    selectedCount: Int,
    folders: List<CustomFolderEntity>,
    folderCounts: Map<String, Int>,
    onCreateFolder: (String, Long) -> Unit,
    onConfirm: (targetFolderId: String?, targetFolderName: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var showAddFolder by remember { mutableStateOf(folders.isEmpty()) }
    var newFolderName by remember { mutableStateOf("") }
    var pickedColor by remember { mutableLongStateOf(FOLDER_TAG_COLORS.first()) }
    val isCopy = mode == FolderTransferMode.COPY
    val itemLabel = if (selectedCount == 1) "1 file" else "$selectedCount files"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp)
        ) {
            Text(
                text = if (isCopy) "Copy $itemLabel to Folder" else "Move $itemLabel to Folder",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (isCopy) {
                    "Creates a duplicate copy and places it in the chosen folder. Originals stay untouched."
                } else {
                    "Assigns selected files to the chosen folder and updates their folder filter."
                },
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 17.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Choose Destination Folder",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = { showAddFolder = !showAddFolder },
                    modifier = Modifier.testTag("transfer_sheet_new_folder_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Folder", fontSize = 12.sp)
                }
            }

            if (showAddFolder) {
                InlineCreateRow(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = "Folder name (e.g. Bills, Office)",
                    pickedColor = pickedColor,
                    onPickColor = { pickedColor = it },
                    onConfirm = {
                        if (newFolderName.isNotBlank()) {
                            onCreateFolder(newFolderName.trim(), pickedColor)
                            newFolderName = ""
                            showAddFolder = false
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Unfiled option (only relevant for Move, or creates ungrouped copy for Copy)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { selectedFolderId = null }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = selectedFolderId == null,
                    onClick = { selectedFolderId = null }
                )
                Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isCopy) "Unfiled (Duplicate without folder)" else "Unfiled (Remove from folder)",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            folders.forEach { folder ->
                val accent = Color(folder.colorHex)
                val count = folderCounts[folder.id] ?: 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { selectedFolderId = folder.id }
                        .padding(horizontal = 6.dp)
                        .testTag("transfer_folder_option_${folder.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selectedFolderId == folder.id,
                        onClick = { selectedFolderId = folder.id }
                    )
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = folder.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "$count",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(0.8f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val chosenName = folders.firstOrNull { it.id == selectedFolderId }?.name
                        onConfirm(selectedFolderId, chosenName)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .testTag("confirm_folder_transfer_button")
                ) {
                    Text(
                        text = if (isCopy) "Copy Here" else "Move Here",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
