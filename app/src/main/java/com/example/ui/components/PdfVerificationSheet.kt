package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.verify.PdfSignatureInfo
import com.example.pdf.verify.PdfSignatureStatus
import com.example.pdf.verify.PdfVerificationHelper
import com.example.pdf.verify.PdfVerificationReport
import com.example.ui.theme.BrandPrimary
import java.io.File

/**
 * Document Verification modal showing digital signature inspection, ByteRange tamper status,
 * X.509 certificate metadata, and real SHA-256 / SHA-1 file checksums with 1-tap copy.
 */
@Composable
fun PdfVerificationDialog(
    file: File,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var report by remember(file.absolutePath) { mutableStateOf<PdfVerificationReport?>(null) }

    LaunchedEffect(file.absolutePath) {
        report = PdfVerificationHelper.verifyDocument(context, file)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = BrandPrimary,
                    modifier = Modifier.size(21.dp)
                )
                Text(
                    text = "Document Verification",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            val r = report
            if (r == null) {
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
                            text = "Verifying checksum & signatures…",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VerificationStatusBanner(r)

                    if (!r.errorMessage.isNullOrBlank()) {
                        Text(
                            text = r.errorMessage,
                            fontSize = 11.5.sp,
                            color = Color(0xFFB45309)
                        )
                    }

                    // Digital Signatures section
                    if (r.signatures.isNotEmpty()) {
                        Text(
                            text = "DIGITAL SIGNATURES (${r.signatures.size})",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            letterSpacing = 0.6.sp
                        )
                        r.signatures.forEach { sig ->
                            SignatureCard(sig)
                        }
                    }

                    // File Integrity Checksums
                    Text(
                        text = "INTEGRITY CHECKSUMS",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 0.6.sp
                    )
                    ChecksumRow(
                        label = "SHA-256",
                        value = r.fileSha256,
                        onCopy = { copyToClipboard(context, "SHA-256", r.fileSha256) },
                        testTag = "verify_copy_sha256_button"
                    )
                    ChecksumRow(
                        label = "SHA-1",
                        value = r.fileSha1,
                        onCopy = { copyToClipboard(context, "SHA-1", r.fileSha1) },
                        testTag = "verify_copy_sha1_button"
                    )

                    HorizontalDivider()

                    // Document Metadata Summary
                    Text(
                        text = "SECURITY & METADATA",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 0.6.sp
                    )
                    MetaRow("File Size", Formatter.formatFileSize(context, r.fileSizeBytes))
                    MetaRow("Format", r.pdfVersion)
                    if (r.pageCount > 0) MetaRow("Pages", "${r.pageCount}")
                    MetaRow("Encrypted", if (r.isEncrypted) "Yes (Password Protected)" else "No")
                    MetaRow("Form Fields", if (r.hasInteractiveForm) "${r.formFieldCount} interactive" else "None")
                    if (r.author.isNotBlank()) MetaRow("Author", r.author)
                    if (r.creator.isNotBlank()) MetaRow("Creator", r.creator)
                    if (r.producer.isNotBlank()) MetaRow("Producer", r.producer)
                    if (r.createdDateText.isNotBlank()) MetaRow("Created", r.createdDateText)
                    if (r.modifiedDateText.isNotBlank()) MetaRow("Modified", r.modifiedDateText)

                    Text(
                        text = "Note: Signature checks verify PDF ByteRange integrity and embedded certificate expiry offline. For government/legal acceptance, confirm root CA trust on an official verifier portal.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 14.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("verify_close_button")
            ) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun VerificationStatusBanner(report: PdfVerificationReport) {
    val (bg, fg, icon, title, subtitle) = when {
        report.hasTamperWarning -> BannerStyle(
            Color(0xFFFEF2F2),
            Color(0xFFB91C1C),
            Icons.Default.Warning,
            "Modified After Signing",
            "Extra bytes or invalid ByteRange detected beyond the signed region."
        )
        report.isDigitallySigned && report.signatures.any { it.status == PdfSignatureStatus.EXPIRED_CERTIFICATE } -> BannerStyle(
            Color(0xFFFFFBEB),
            Color(0xFFB45309),
            Icons.Default.Warning,
            "Signed (Expired Certificate)",
            "ByteRange is intact, but the signer certificate is outside its validity window."
        )
        report.isDigitallySigned -> BannerStyle(
            Color(0xFFECFDF5),
            Color(0xFF047857),
            Icons.Default.VerifiedUser,
            "Digitally Signed • Intact",
            "${report.signatures.size} signature(s) cover the full PDF ByteRange with no appended edits."
        )
        else -> BannerStyle(
            Color(0xFFEFF6FF),
            Color(0xFF1D4ED8),
            Icons.Default.Info,
            "No Digital Signature Found",
            "Compare the SHA-256 checksum below against the official source to verify authenticity."
        )
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(0.8.dp, fg.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = fg)
                Text(text = subtitle, fontSize = 11.sp, color = fg.copy(alpha = 0.9f), lineHeight = 15.sp)
            }
        }
    }
}

private data class BannerStyle(
    val bg: Color,
    val fg: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val subtitle: String
)

@Composable
private fun SignatureCard(sig: PdfSignatureInfo) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(text = sig.signerName, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (sig.certificateIssuer.isNotBlank()) {
                MetaRow("Issuer", sig.certificateIssuer + if (sig.isSelfSigned) " (Self-Signed)" else "")
            }
            if (sig.reason.isNotBlank()) MetaRow("Reason", sig.reason)
            if (sig.location.isNotBlank()) MetaRow("Location", sig.location)
            if (sig.signDateText.isNotBlank()) MetaRow("Signed On", sig.signDateText)
            if (sig.validFromText.isNotBlank() && sig.validToText.isNotBlank()) {
                MetaRow("Cert Valid", "${sig.validFromText} → ${sig.validToText}")
            }
            if (sig.certificateSerial.isNotBlank()) MetaRow("Serial", sig.certificateSerial)
            MetaRow("Format", sig.subFilter)
            MetaRow(
                "ByteRange",
                if (sig.byteRangeCoversWholeFile) "Full file covered" else "+${sig.appendedUnsignedBytes} bytes appended"
            )
        }
    }
}

@Composable
private fun ChecksumRow(label: String, value: String, onCopy: () -> Unit, testTag: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = BrandPrimary)
                Text(
                    text = value.ifBlank { "Unavailable" },
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onCopy, modifier = Modifier.testTag(testTag)) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy $label checksum",
                    tint = BrandPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun MetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(86.dp)
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied to clipboard", Toast.LENGTH_SHORT).show()
}
