package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.text.DocumentSearchUtils
import com.example.reader.ExcelHAlign
import com.example.reader.ExcelMergedCell
import com.example.reader.ExcelSheetVisuals
import com.example.reader.ExcelVAlign
import com.example.ui.theme.AppFonts
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WhiteMixBorder

/**
 * Renders a single Excel row preserving original column widths, row height,
 * cell background fills, font colors, bold/italic, alignments, borders, and merged cell spans.
 */
@Composable
fun ExcelRichGridRow(
    wsRowIndex: Int, // 0-based worksheet row index (0 = Excel row 1)
    cells: List<String>,
    cellFonts: List<AppFonts.SupportedFont>?,
    colCount: Int,
    visuals: ExcelSheetVisuals,
    mergedLookup: Map<Long, ExcelMergedCell>,
    coveredCells: Set<Long>,
    scale: Float,
    defaultColWidthDp: Float,
    defaultRowHeightDp: Float,
    selectedFontOverride: AppFonts.SupportedFont?,
    detectedPrimaryFont: AppFonts.SupportedFont,
    isKrutiActive: Boolean,
    trimmedQuery: String,
    activeSelectedCol: Int?,
    activeHitCol: Int?,
    modifier: Modifier = Modifier
) {
    val rowHeight = ((visuals.rowHeightsDp[wsRowIndex] ?: defaultRowHeightDp) * scale)
        .coerceAtLeast(10f).dp
    val padH = (6.dp * scale).coerceIn(1.dp, 16.dp)
    val padV = (2.dp * scale).coerceIn(0.5.dp, 10.dp)

    Row(
        modifier = modifier
            .height(rowHeight)
            .background(Color.White)
    ) {
        var colIdx = 0
        while (colIdx < colCount) {
            val key = ExcelSheetVisuals.cellKey(wsRowIndex, colIdx)
            val colWidthDp = (visuals.columnWidthsDp[colIdx] ?: defaultColWidthDp) * scale

            // Skip cells visually absorbed into a horizontal/vertical merge (reserve width for vertical merges)
            if (key in coveredCells) {
                // Only emit spacer if it's NOT covered by a merge starting in THIS same row
                val coveredBySameRow = mergedLookup.containsKey(key) ||
                    (colIdx > 0 && run {
                        var c = colIdx - 1
                        var hit = false
                        while (c >= 0) {
                            val m = mergedLookup[ExcelSheetVisuals.cellKey(wsRowIndex, c)]
                            if (m != null && colIdx in (m.startCol + 1)..m.endCol) {
                                hit = true
                                break
                            }
                            c--
                        }
                        hit
                    })
                if (!coveredBySameRow) {
                    Spacer(
                        modifier = Modifier
                            .width(colWidthDp.coerceAtLeast(6f).dp)
                            .fillMaxHeight()
                    )
                }
                colIdx++
                continue
            }

            val merge = mergedLookup[key]
            val spanCols = if (merge != null && merge.startRow == wsRowIndex && merge.startCol == colIdx) {
                (merge.endCol - merge.startCol + 1).coerceAtMost(colCount - colIdx)
            } else 1
            val cellTotalWidthDp = (0 until spanCols).fold(0f) { acc, off ->
                acc + ((visuals.columnWidthsDp[colIdx + off] ?: defaultColWidthDp) * scale)
            }.coerceAtLeast(6f)

            val cellText = cells.getOrNull(colIdx).orEmpty()
            val style = visuals.styleFor(wsRowIndex, colIdx)
            val cellFont = selectedFontOverride
                ?: cellFonts?.getOrNull(colIdx)
                ?: detectedPrimaryFont
            val cellKruti = isKrutiActive || cellFont == AppFonts.SupportedFont.KRUTI_DEV

            val isSelected = activeSelectedCol == colIdx
            val isActiveHit = activeHitCol == colIdx
            val isMatch = DocumentSearchUtils.isSearchableQuery(trimmedQuery) &&
                DocumentSearchUtils.containsMultilingual(cellText, trimmedQuery, assumeKrutiDev = cellKruti)

            val baseBg = style?.bgArgb?.let { Color(it.toInt()) } ?: Color.White
            val finalBg = when {
                isSelected -> BrandPrimary.copy(alpha = 0.22f)
                isActiveHit -> Color(0xFFFEF08A)
                isMatch -> Color(0xFFFEF9C3)
                else -> baseBg
            }

            val borderColor = style?.borderColorArgb?.let { Color(it.toInt()) } ?: Color(0xFF64748B)
            val boxAlignment = when (style?.vAlign) {
                ExcelVAlign.TOP -> when (style.hAlign) {
                    ExcelHAlign.CENTER -> Alignment.TopCenter
                    ExcelHAlign.RIGHT -> Alignment.TopEnd
                    else -> Alignment.TopStart
                }
                ExcelVAlign.BOTTOM -> when (style.hAlign) {
                    ExcelHAlign.CENTER -> Alignment.BottomCenter
                    ExcelHAlign.RIGHT -> Alignment.BottomEnd
                    else -> Alignment.BottomStart
                }
                else -> when (style?.hAlign) {
                    ExcelHAlign.CENTER -> Alignment.Center
                    ExcelHAlign.RIGHT -> Alignment.CenterEnd
                    else -> Alignment.CenterStart
                }
            }
            val textAlign = when (style?.hAlign) {
                ExcelHAlign.CENTER -> TextAlign.Center
                ExcelHAlign.RIGHT -> TextAlign.End
                else -> TextAlign.Start
            }
            val textColor = style?.textArgb?.let { Color(it.toInt()) } ?: TextPrimary
            val fontSizeSp = ((style?.fontSizePt ?: 11f) * scale).coerceIn(4f, 30f).sp
            val fontWeight = if (style?.isBold == true) FontWeight.Bold else FontWeight.Normal
            val fontStyle = if (style?.isItalic == true) FontStyle.Italic else FontStyle.Normal

            Box(
                modifier = Modifier
                    .width(cellTotalWidthDp.dp)
                    .fillMaxHeight()
                    .background(finalBg)
                    .drawBehind {
                        val hair = 0.6.dp.toPx()
                        val heavy = 1.2.dp.toPx()
                        // Subtle default Excel gridlines + bold explicit OOXML borders
                        val rightCol = if (style?.borderRight == true) borderColor else WhiteMixBorder.copy(alpha = 0.55f)
                        val bottomCol = if (style?.borderBottom == true) borderColor else WhiteMixBorder.copy(alpha = 0.55f)
                        drawLine(
                            color = rightCol,
                            start = Offset(size.width, 0f),
                            end = Offset(size.width, size.height),
                            strokeWidth = if (style?.borderRight == true) heavy else hair
                        )
                        drawLine(
                            color = bottomCol,
                            start = Offset(0f, size.height),
                            end = Offset(size.width, size.height),
                            strokeWidth = if (style?.borderBottom == true) heavy else hair
                        )
                        if (style?.borderTop == true) {
                            drawLine(borderColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = heavy)
                        }
                        if (style?.borderLeft == true) {
                            drawLine(borderColor, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = heavy)
                        }
                    }
                    .padding(horizontal = padH, vertical = padV),
                contentAlignment = boxAlignment
            ) {
                if (cellText.isNotEmpty()) {
                    Text(
                        text = cellText,
                        fontFamily = cellFont.fontFamily,
                        fontSize = fontSizeSp,
                        lineHeight = (fontSizeSp.value * 1.2f).sp,
                        fontWeight = fontWeight,
                        fontStyle = fontStyle,
                        color = textColor,
                        textAlign = textAlign,
                        maxLines = if (style?.wrapText == true) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            colIdx += spanCols
        }
    }
}
