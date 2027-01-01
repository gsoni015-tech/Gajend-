package com.example.pdf.form

import android.content.Context
import com.example.R
import com.example.pdf.PdfCoordinateMapper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDVariableText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class PdfFormFieldType {
    TEXT,
    MULTILINE_TEXT,
    CHECKBOX,
    RADIO,
    CHOICE
}

data class PdfFormFieldItem(
    val fullyQualifiedName: String,
    val label: String,
    val type: PdfFormFieldType,
    val pageNumber: Int,
    val currentValue: String,
    val isChecked: Boolean = false,
    val options: List<String> = emptyList(),
    val isReadOnly: Boolean = false,
    val isRequired: Boolean = false,
    val maxLength: Int = 0
)

data class PdfFormInspectResult(
    val hasAcroForm: Boolean,
    val fields: List<PdfFormFieldItem>,
    val isEncrypted: Boolean = false,
    val errorMessage: String? = null
)

data class PdfFormSaveResult(
    val success: Boolean,
    val updatedFieldCount: Int = 0,
    val errorMessage: String? = null
)

/**
 * ISO 32000 AcroForm PDF Form Inspection & Filling Engine powered by PDFBox-Android.
 *
 * Key compatibility safeguards:
 * - Embeds Noto Sans Devanagari Type0 TTF automatically when Hindi/Unicode text is entered.
 * - Sets NeedAppearances = false so PDFBox compiles explicit /AP /N appearance streams
 *   readable on Android PdfRenderer, Chrome, and Adobe Acrobat alike.
 * - Supports optional Flatten mode to lock filled forms for official submission/printing.
 */
object PdfFormHelper {

    @Volatile
    private var pdfBoxReady = false
    private val initLock = Any()

    private fun ensurePdfBox(context: Context) {
        if (pdfBoxReady) return
        synchronized(initLock) {
            if (!pdfBoxReady) {
                PDFBoxResourceLoader.init(context.applicationContext)
                pdfBoxReady = true
            }
        }
    }

    suspend fun inspectFormFields(context: Context, file: File): PdfFormInspectResult =
        withContext(Dispatchers.IO) {
            if (!file.exists() || !file.canRead() || file.length() <= 0L) {
                return@withContext PdfFormInspectResult(
                    hasAcroForm = false,
                    fields = emptyList(),
                    errorMessage = "PDF file is missing or unreadable."
                )
            }
            ensurePdfBox(context)
            var doc: PDDocument? = null
            try {
                val mem = MemoryUsageSetting.setupMixed(8L * 1024L * 1024L)
                doc = PDDocument.load(file, mem)
                if (doc.isEncrypted) {
                    return@withContext PdfFormInspectResult(
                        hasAcroForm = false,
                        fields = emptyList(),
                        isEncrypted = true,
                        errorMessage = "Encrypted PDF: unlock before filling form fields."
                    )
                }
                val acroForm = doc.documentCatalog?.acroForm
                if (acroForm == null) {
                    return@withContext PdfFormInspectResult(hasAcroForm = false, fields = emptyList())
                }

                // Map widget annotation COS objects -> 1-based page number
                val pageByAnnotObj = HashMap<Any, Int>()
                for (pIdx in 0 until doc.numberOfPages) {
                    val page = doc.getPage(pIdx)
                    page.annotations?.forEach { annot ->
                        pageByAnnotObj[annot.cosObject] = pIdx + 1
                    }
                }

                val items = mutableListOf<PdfFormFieldItem>()
                for (field in acroForm.fieldTree) {
                    val item = mapField(field, pageByAnnotObj) ?: continue
                    items.add(item)
                }
                val sorted = items.sortedWith(compareBy({ it.pageNumber }, { it.label.lowercase() }))
                PdfFormInspectResult(hasAcroForm = sorted.isNotEmpty(), fields = sorted)
            } catch (e: Exception) {
                PdfFormInspectResult(
                    hasAcroForm = false,
                    fields = emptyList(),
                    errorMessage = e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Could not read form fields from this PDF."
                )
            } finally {
                runCatching { doc?.close() }
            }
        }

    private fun mapField(field: PDField, pageByAnnotObj: Map<Any, Int>): PdfFormFieldItem? {
        val fqn = field.fullyQualifiedName?.takeIf { it.isNotBlank() } ?: return null
        val label = field.alternateFieldName?.takeIf { it.isNotBlank() }
            ?: field.partialName?.takeIf { it.isNotBlank() }
            ?: fqn
        val pageNum = field.widgets.firstOrNull()?.let { w -> pageByAnnotObj[w.cosObject] } ?: 1
        val readOnly = field.isReadOnly
        val required = field.isRequired

        return when (field) {
            is PDTextField -> PdfFormFieldItem(
                fullyQualifiedName = fqn,
                label = label,
                type = if (field.isMultiline) PdfFormFieldType.MULTILINE_TEXT else PdfFormFieldType.TEXT,
                pageNumber = pageNum,
                currentValue = field.value.orEmpty(),
                isReadOnly = readOnly,
                isRequired = required,
                maxLength = field.maxLen.coerceAtLeast(0)
            )
            is PDCheckBox -> PdfFormFieldItem(
                fullyQualifiedName = fqn,
                label = label,
                type = PdfFormFieldType.CHECKBOX,
                pageNumber = pageNum,
                currentValue = field.value.orEmpty(),
                isChecked = field.isChecked,
                isReadOnly = readOnly,
                isRequired = required
            )
            is PDRadioButton -> {
                val options = runCatching {
                    field.exportValues?.filter { it.isNotBlank() }
                        ?.ifEmpty { field.onValues.toList() }
                        ?: field.onValues.toList()
                }.getOrDefault(emptyList())
                PdfFormFieldItem(
                    fullyQualifiedName = fqn,
                    label = label,
                    type = PdfFormFieldType.RADIO,
                    pageNumber = pageNum,
                    currentValue = field.value.orEmpty(),
                    options = options,
                    isReadOnly = readOnly,
                    isRequired = required
                )
            }
            is PDChoice -> {
                val options = runCatching {
                    field.optionsDisplayValues?.ifEmpty { field.options } ?: field.options
                }.getOrDefault(emptyList()).filterNotNull()
                PdfFormFieldItem(
                    fullyQualifiedName = fqn,
                    label = label,
                    type = PdfFormFieldType.CHOICE,
                    pageNumber = pageNum,
                    currentValue = field.value.firstOrNull().orEmpty(),
                    options = options,
                    isReadOnly = readOnly,
                    isRequired = required
                )
            }
            else -> null
        }
    }

    suspend fun fillAndSaveForm(
        context: Context,
        sourceFile: File,
        outputFile: File,
        textValues: Map<String, String>,
        checkboxValues: Map<String, Boolean>,
        flattenForm: Boolean
    ): PdfFormSaveResult = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || !sourceFile.canRead()) {
            return@withContext PdfFormSaveResult(false, errorMessage = "Source PDF not found.")
        }
        ensurePdfBox(context)
        outputFile.parentFile?.mkdirs()
        val tempFile = File(outputFile.parentFile, ".tmp_form_${System.currentTimeMillis()}_${outputFile.name}")
        var doc: PDDocument? = null
        var updatedCount = 0

        try {
            val mem = MemoryUsageSetting.setupMixed(8L * 1024L * 1024L)
            doc = PDDocument.load(sourceFile, mem)
            val acroForm = doc.documentCatalog?.acroForm
                ?: return@withContext PdfFormSaveResult(false, errorMessage = "No interactive form found in PDF.")

            val needsUnicode = textValues.values.any { PdfCoordinateMapper.requiresUnicodeFont(it) }
            var unicodeFontName: String? = null
            if (needsUnicode) {
                val resources = acroForm.defaultResources ?: PDResources().also { acroForm.defaultResources = it }
                val devFont = runCatching {
                    context.resources.openRawResource(R.font.noto_sans_devanagari).use { stream ->
                        PDType0Font.load(doc, stream, true)
                    }
                }.getOrNull()
                if (devFont != null) {
                    unicodeFontName = resources.add(devFont)?.name
                }
            }

            // Build explicit /AP streams so Android PdfRenderer & Acrobat show identical text
            acroForm.needAppearances = false

            for (field in acroForm.fieldTree) {
                if (field.isReadOnly) continue
                val fqn = field.fullyQualifiedName ?: continue
                when (field) {
                    is PDTextField -> {
                        if (textValues.containsKey(fqn)) {
                            val newVal = textValues[fqn].orEmpty()
                            if (PdfCoordinateMapper.requiresUnicodeFont(newVal) && unicodeFontName != null) {
                                applyUnicodeDefaultAppearance(field, unicodeFontName)
                            }
                            runCatching {
                                field.setValue(newVal)
                                updatedCount++
                            }
                        }
                    }
                    is PDCheckBox -> {
                        if (checkboxValues.containsKey(fqn)) {
                            runCatching {
                                if (checkboxValues[fqn] == true) field.check() else field.unCheck()
                                updatedCount++
                            }
                        }
                    }
                    is PDRadioButton -> {
                        val choice = textValues[fqn]
                        if (!choice.isNullOrBlank()) {
                            runCatching {
                                field.setValue(choice)
                                updatedCount++
                            }
                        }
                    }
                    is PDChoice -> {
                        val choice = textValues[fqn]
                        if (choice != null && choice.isNotBlank()) {
                            runCatching {
                                field.setValue(choice)
                                updatedCount++
                            }
                        }
                    }
                }
            }

            if (flattenForm) {
                runCatching { acroForm.flatten() }
            }

            FileOutputStream(tempFile).use { out -> doc.save(out) }
            doc.close()
            doc = null

            if (!tempFile.exists() || tempFile.length() == 0L) {
                return@withContext PdfFormSaveResult(false, errorMessage = "Failed to generate filled PDF.")
            }
            if (outputFile.exists()) outputFile.delete()
            if (!tempFile.renameTo(outputFile)) {
                tempFile.copyTo(outputFile, overwrite = true)
                tempFile.delete()
            }
            PdfFormSaveResult(success = true, updatedFieldCount = updatedCount)
        } catch (e: Exception) {
            runCatching { if (tempFile.exists()) tempFile.delete() }
            PdfFormSaveResult(
                success = false,
                errorMessage = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Error saving filled form."
            )
        } finally {
            runCatching { doc?.close() }
        }
    }

    private fun applyUnicodeDefaultAppearance(field: PDVariableText, fontName: String) {
        val currentDa = runCatching { field.defaultAppearance }.getOrNull().orEmpty()
        val fontSizeMatch = Regex("""(\d+(?:\.\d+)?)\s+Tf""").find(currentDa)
        val fontSize = fontSizeMatch?.groupValues?.getOrNull(1)?.toFloatOrNull()?.takeIf { it in 6f..48f } ?: 11f
        val sizeStr = if (fontSize % 1f == 0f) fontSize.toInt().toString() else fontSize.toString()
        field.defaultAppearance = "/$fontName $sizeStr Tf 0 g"
    }
}
