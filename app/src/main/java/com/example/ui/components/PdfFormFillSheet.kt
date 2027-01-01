package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.form.PdfFormFieldItem
import com.example.pdf.form.PdfFormFieldType
import com.example.pdf.form.PdfFormHelper
import com.example.pdf.form.PdfFormInspectResult
import com.example.ui.theme.BrandPrimary
import kotlinx.coroutines.launch
import java.io.File

/**
 * Interactive PDF AcroForm Filler modal.
 * When a PDF has fillable fields (Text, Multiline, Checkbox, Radio, Dropdown), users can fill
 * in Hindi or English, optionally flatten/lock the form, and save a new verified copy.
 * When a PDF is a flat/scanned form without AcroForm fields, offers a 1-tap jump into
 * inline Text/Word editing so the user can always complete any form!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfFormFillDialog(
    file: File,
    onFormSaved: (File) -> Unit,
    onOpenManualEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isLoading by remember(file.absolutePath) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var flattenForm by remember { mutableStateOf(true) }
    var inspectResult by remember(file.absolutePath) { mutableStateOf<PdfFormInspectResult?>(null) }

    val textValues = remember(file.absolutePath) { mutableStateMapOf<String, String>() }
    val checkValues = remember(file.absolutePath) { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(file.absolutePath) {
        isLoading = true
        val res = PdfFormHelper.inspectFormFields(context, file)
        inspectResult = res
        textValues.clear()
        checkValues.clear()
        res.fields.forEach { field ->
            if (field.type == PdfFormFieldType.CHECKBOX) {
                checkValues[field.fullyQualifiedName] = field.isChecked
            } else {
                textValues[field.fullyQualifiedName] = field.currentValue
            }
        }
        isLoading = false
    }

    val fields = inspectResult?.fields.orEmpty()

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Assignment,
                    contentDescription = null,
                    tint = BrandPrimary,
                    modifier = Modifier.size(21.dp)
                )
                Column {
                    Text(
                        text = "Fill PDF Form",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!isLoading && fields.isNotEmpty()) {
                        Text(
                            text = "${fields.size} fillable fields detected",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        text = {
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = BrandPrimary, modifier = Modifier.size(28.dp))
                            Text(
                                text = "Scanning PDF form fields…",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                fields.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = inspectResult?.errorMessage ?: "Flat Form (No Interactive Fields)",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "This PDF doesn't contain embedded AcroForm boxes (common for printed/scanned forms). Use Inline Edit & Text Placement to type directly onto blank lines without overlap.",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                        Button(
                            onClick = {
                                onDismiss()
                                onOpenManualEdit()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("form_open_manual_edit_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Fill Using Word / Text Editor")
                        }
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(fields, key = { it.fullyQualifiedName }) { field ->
                                FormFieldRow(
                                    field = field,
                                    textValue = textValues[field.fullyQualifiedName].orEmpty(),
                                    checkedValue = checkValues[field.fullyQualifiedName] == true,
                                    onTextChange = { textValues[field.fullyQualifiedName] = it },
                                    onCheckChange = { checkValues[field.fullyQualifiedName] = it }
                                )
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = BrandPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(
                                        text = "Flatten (Lock Form)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Makes entries permanent for printing/sharing",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = flattenForm,
                                onCheckedChange = { flattenForm = it }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!isLoading && fields.isNotEmpty()) {
                Button(
                    enabled = !isSaving,
                    onClick = {
                        isSaving = true
                        scope.launch {
                            val outDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
                            val outFile = File(outDir, "${file.nameWithoutExtension}_filled.pdf")
                            val res = PdfFormHelper.fillAndSaveForm(
                                context = context,
                                sourceFile = file,
                                outputFile = outFile,
                                textValues = textValues.toMap(),
                                checkboxValues = checkValues.toMap(),
                                flattenForm = flattenForm
                            )
                            isSaving = false
                            if (res.success) {
                                Toast.makeText(
                                    context,
                                    "Saved filled form (${res.updatedFieldCount} fields): ${outFile.name}",
                                    Toast.LENGTH_LONG
                                ).show()
                                onFormSaved(outFile)
                            } else {
                                Toast.makeText(
                                    context,
                                    res.errorMessage ?: "Failed to save filled form.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                    modifier = Modifier.testTag("form_save_filled_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Filled PDF")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormFieldRow(
    field: PdfFormFieldItem,
    textValue: String,
    checkedValue: Boolean,
    onTextChange: (String) -> Unit,
    onCheckChange: (Boolean) -> Unit
) {
    val labelWithPage = buildString {
        append(field.label)
        if (field.isRequired) append(" *")
        append(" (P${field.pageNumber})")
    }

    when (field.type) {
        PdfFormFieldType.CHECKBOX -> {
            Surface(
                onClick = { if (!field.isReadOnly) onCheckChange(!checkedValue) },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checkedValue,
                        enabled = !field.isReadOnly,
                        onCheckedChange = { onCheckChange(it) }
                    )
                    Text(
                        text = labelWithPage,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        PdfFormFieldType.RADIO, PdfFormFieldType.CHOICE -> {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = labelWithPage,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (field.options.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        field.options.forEach { option ->
                            FilterChip(
                                selected = textValue == option,
                                enabled = !field.isReadOnly,
                                onClick = { onTextChange(option) },
                                label = { Text(option, fontSize = 11.5.sp) }
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = textValue,
                        enabled = !field.isReadOnly,
                        onValueChange = onTextChange,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        PdfFormFieldType.TEXT, PdfFormFieldType.MULTILINE_TEXT -> {
            OutlinedTextField(
                value = textValue,
                enabled = !field.isReadOnly,
                onValueChange = { next ->
                    if (field.maxLength <= 0 || next.length <= field.maxLength) onTextChange(next)
                },
                label = {
                    Text(
                        text = labelWithPage,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = field.type == PdfFormFieldType.TEXT,
                minLines = if (field.type == PdfFormFieldType.MULTILINE_TEXT) 2 else 1,
                maxLines = if (field.type == PdfFormFieldType.MULTILINE_TEXT) 4 else 1,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
