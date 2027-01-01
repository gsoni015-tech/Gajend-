package com.example.pdf.verify

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PdfSignatureStatus {
    INTACT_SIGNED,
    EXPIRED_CERTIFICATE,
    APPENDED_AFTER_SIGN,
    INVALID_BYTERANGE
}

data class PdfSignatureInfo(
    val signerName: String,
    val reason: String,
    val location: String,
    val subFilter: String,
    val signDateText: String,
    val byteRangeCoversWholeFile: Boolean,
    val appendedUnsignedBytes: Long,
    val signedRangeSha256: String,
    val certificateSubject: String,
    val certificateIssuer: String,
    val certificateSerial: String,
    val validFromText: String,
    val validToText: String,
    val isCertificateExpired: Boolean,
    val isSelfSigned: Boolean,
    val status: PdfSignatureStatus
)

data class PdfVerificationReport(
    val fileName: String,
    val fileSizeBytes: Long,
    val pdfVersion: String,
    val pageCount: Int,
    val isEncrypted: Boolean,
    val hasInteractiveForm: Boolean,
    val formFieldCount: Int,
    val fileSha256: String,
    val fileSha1: String,
    val title: String,
    val author: String,
    val creator: String,
    val producer: String,
    val createdDateText: String,
    val modifiedDateText: String,
    val signatures: List<PdfSignatureInfo>,
    val errorMessage: String? = null
) {
    val isDigitallySigned: Boolean get() = signatures.isNotEmpty()
    val hasTamperWarning: Boolean
        get() = signatures.any {
            it.status == PdfSignatureStatus.APPENDED_AFTER_SIGN ||
                it.status == PdfSignatureStatus.INVALID_BYTERANGE
        }
}

/**
 * Lightweight zero-bloat PDF Document Verification Engine.
 *
 * Uses only existing PDFBox-Android + standard Android `java.security` (0 MB added to APK):
 * - Computes real SHA-256 & SHA-1 integrity checksums for matching against official portals.
 * - Inspects ISO 32000 PDSignature dictionaries & verifies ByteRange coverage (detects appended changes).
 * - Parses embedded X.509 certificates from PKCS#7/CMS SignedData blobs (Subject, Issuer, Serial, Expiry).
 * - Reports honest status (does not fake full CA root-chain trust when offline).
 */
object PdfVerificationHelper {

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

    suspend fun verifyDocument(context: Context, file: File): PdfVerificationReport =
        withContext(Dispatchers.IO) {
            if (!file.exists() || !file.canRead()) {
                return@withContext emptyErrorReport(file.name, "File is missing or unreadable.")
            }

            ensurePdfBox(context)
            val fileLen = file.length()
            val sha256 = computeFileDigest(file, "SHA-256")
            val sha1 = computeFileDigest(file, "SHA-1")
            val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())

            var doc: PDDocument? = null
            try {
                val mem = MemoryUsageSetting.setupMixed(8L * 1024L * 1024L)
                doc = PDDocument.load(file, mem)
                val info = doc.documentInformation
                val acroForm = doc.documentCatalog?.acroForm
                val formCount = runCatching {
                    acroForm?.fieldTree?.count() ?: 0
                }.getOrDefault(0)

                val signatures = mutableListOf<PdfSignatureInfo>()
                val sigDicts = runCatching { doc.signatureDictionaries }.getOrDefault(emptyList())
                for (sig in sigDicts) {
                    val range = runCatching { sig.byteRange }.getOrNull()
                    val validRange = range != null && range.size == 4 &&
                        range[0] >= 0 && range[1] >= 0 && range[2] >= 0 && range[3] >= 0 &&
                        (range[2].toLong() + range[3].toLong()) <= fileLen
                    val coversEnd = validRange && range != null &&
                        range[0] == 0 &&
                        (range[2].toLong() + range[3].toLong()) == fileLen
                    val appendedBytes = if (validRange && range != null) {
                        (fileLen - (range[2].toLong() + range[3].toLong())).coerceAtLeast(0L)
                    } else 0L

                    val rangeDigest = if (validRange && range != null) {
                        computeByteRangeSha256(file, range)
                    } else {
                        "Unavailable"
                    }

                    val cert = runCatching {
                        FileInputStream(file).use { fis ->
                            val rawContents = sig.getContents(fis)
                            extractFirstX509Certificate(rawContents)
                        }
                    }.getOrNull()

                    val now = Date()
                    val isExpired = cert != null && (now.after(cert.notAfter) || now.before(cert.notBefore))
                    val status = when {
                        !validRange -> PdfSignatureStatus.INVALID_BYTERANGE
                        !coversEnd && appendedBytes > 0L -> PdfSignatureStatus.APPENDED_AFTER_SIGN
                        isExpired -> PdfSignatureStatus.EXPIRED_CERTIFICATE
                        else -> PdfSignatureStatus.INTACT_SIGNED
                    }

                    val subjectDn = cert?.subjectX500Principal?.name.orEmpty()
                    val issuerDn = cert?.issuerX500Principal?.name.orEmpty()
                    val certSelfSigned = subjectDn.isNotBlank() && subjectDn == issuerDn

                    signatures.add(
                        PdfSignatureInfo(
                            signerName = sig.name?.takeIf { it.isNotBlank() }
                                ?: extractCn(subjectDn).ifBlank { "Unknown Signer" },
                            reason = sig.reason.orEmpty(),
                            location = sig.location.orEmpty(),
                            subFilter = sig.subFilter.orEmpty().ifBlank { "Standard PDF" },
                            signDateText = sig.signDate?.time?.let { fmt.format(it) }.orEmpty(),
                            byteRangeCoversWholeFile = coversEnd,
                            appendedUnsignedBytes = appendedBytes,
                            signedRangeSha256 = rangeDigest,
                            certificateSubject = extractCn(subjectDn).ifBlank { subjectDn },
                            certificateIssuer = extractCn(issuerDn).ifBlank { issuerDn },
                            certificateSerial = cert?.serialNumber?.toString(16)?.uppercase(Locale.ROOT).orEmpty(),
                            validFromText = cert?.notBefore?.let { fmt.format(it) }.orEmpty(),
                            validToText = cert?.notAfter?.let { fmt.format(it) }.orEmpty(),
                            isCertificateExpired = isExpired,
                            isSelfSigned = certSelfSigned,
                            status = status
                        )
                    )
                }

                PdfVerificationReport(
                    fileName = file.name,
                    fileSizeBytes = fileLen,
                    pdfVersion = "PDF ${doc.version}",
                    pageCount = doc.numberOfPages,
                    isEncrypted = doc.isEncrypted,
                    hasInteractiveForm = formCount > 0,
                    formFieldCount = formCount,
                    fileSha256 = sha256,
                    fileSha1 = sha1,
                    title = info?.title.orEmpty(),
                    author = info?.author.orEmpty(),
                    creator = info?.creator.orEmpty(),
                    producer = info?.producer.orEmpty(),
                    createdDateText = info?.creationDate?.time?.let { fmt.format(it) }.orEmpty(),
                    modifiedDateText = info?.modificationDate?.time?.let { fmt.format(it) }.orEmpty(),
                    signatures = signatures
                )
            } catch (e: Exception) {
                val encryptedLike = e.javaClass.simpleName.contains("Password", ignoreCase = true) ||
                    e.message.orEmpty().contains("encrypted", ignoreCase = true)
                PdfVerificationReport(
                    fileName = file.name,
                    fileSizeBytes = fileLen,
                    pdfVersion = readHeaderPdfVersion(file),
                    pageCount = 0,
                    isEncrypted = encryptedLike,
                    hasInteractiveForm = false,
                    formFieldCount = 0,
                    fileSha256 = sha256,
                    fileSha1 = sha1,
                    title = "",
                    author = "",
                    creator = "",
                    producer = "",
                    createdDateText = "",
                    modifiedDateText = "",
                    signatures = emptyList(),
                    errorMessage = if (encryptedLike) {
                        "Password-protected PDF: unlock to inspect signatures & metadata."
                    } else {
                        e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Could not fully verify PDF structure."
                    }
                )
            } finally {
                runCatching { doc?.close() }
            }
        }

    /**
     * Parses embedded X.509 certificate(s) from a PDF PKCS#7 / CMS DER signature blob using
     * Android's built-in CertificateFactory (no heavy BouncyCastle PKIX dependency needed).
     */
    internal fun extractFirstX509Certificate(rawSignatureBytes: ByteArray): X509Certificate? {
        if (rawSignatureBytes.isEmpty()) return null
        val trimmed = trimTrailingZeroPadding(rawSignatureBytes)
        val cf = CertificateFactory.getInstance("X.509")
        runCatching {
            val certs = cf.generateCertificates(ByteArrayInputStream(trimmed))
            certs.filterIsInstance<X509Certificate>().firstOrNull()?.let { return it }
        }
        // Fallback: scan for DER certificate header sequence (0x30 0x82) inside CMS wrapper
        var i = 0
        while (i < trimmed.size - 16) {
            if (trimmed[i] == 0x30.toByte() && trimmed[i + 1] == 0x82.toByte()) {
                val len = ((trimmed[i + 2].toInt() and 0xFF) shl 8) or (trimmed[i + 3].toInt() and 0xFF)
                val end = i + 4 + len
                if (len in 200..8192 && end <= trimmed.size) {
                    val slice = trimmed.copyOfRange(i, end)
                    val cert = runCatching {
                        cf.generateCertificate(ByteArrayInputStream(slice)) as? X509Certificate
                    }.getOrNull()
                    if (cert != null) return cert
                }
            }
            i++
        }
        return null
    }

    internal fun extractCn(dn: String): String {
        if (dn.isBlank()) return ""
        val m = Regex("""CN=([^,]+)""", RegexOption.IGNORE_CASE).find(dn)
        return m?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    private fun trimTrailingZeroPadding(bytes: ByteArray): ByteArray {
        var end = bytes.size
        while (end > 0 && bytes[end - 1] == 0.toByte()) end--
        return if (end == bytes.size) bytes else bytes.copyOf(end)
    }

    private fun computeFileDigest(file: File, algorithm: String): String {
        return runCatching {
            val md = MessageDigest.getInstance(algorithm)
            val buf = ByteArray(16 * 1024)
            FileInputStream(file).use { fis ->
                while (true) {
                    val read = fis.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("Unavailable")
    }

    private fun computeByteRangeSha256(file: File, byteRange: IntArray): String {
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(16 * 1024)
            RandomAccessFile(file, "r").use { raf ->
                for (pairIdx in 0..1) {
                    val offset = byteRange[pairIdx * 2].toLong()
                    var remaining = byteRange[pairIdx * 2 + 1].toLong()
                    raf.seek(offset)
                    while (remaining > 0) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val read = raf.read(buf, 0, toRead)
                        if (read <= 0) break
                        md.update(buf, 0, read)
                        remaining -= read
                    }
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("Unavailable")
    }

    private fun readHeaderPdfVersion(file: File): String {
        return runCatching {
            val head = ByteArray(16)
            FileInputStream(file).use { it.read(head) }
            val s = String(head, Charsets.US_ASCII)
            Regex("""%PDF-\d\.\d""").find(s)?.value?.replace("%", "") ?: "PDF"
        }.getOrDefault("PDF")
    }

    private fun emptyErrorReport(name: String, err: String) = PdfVerificationReport(
        fileName = name,
        fileSizeBytes = 0L,
        pdfVersion = "Unknown",
        pageCount = 0,
        isEncrypted = false,
        hasInteractiveForm = false,
        formFieldCount = 0,
        fileSha256 = "",
        fileSha1 = "",
        title = "",
        author = "",
        creator = "",
        producer = "",
        createdDateText = "",
        modifiedDateText = "",
        signatures = emptyList(),
        errorMessage = err
    )
}
