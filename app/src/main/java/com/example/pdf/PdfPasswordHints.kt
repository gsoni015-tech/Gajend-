package com.example.pdf

import java.util.Locale

/**
 * Represents an official/standard PDF password format hint published by an issuer
 * (government portal, bank, depository, etc.).
 */
data class PdfPasswordHint(
    val id: String,
    val issuerName: String,
    val formatSummary: String,
    val formatSummaryHindi: String,
    val example: String? = null,
    val alternateNote: String? = null,
    val priority: Int = 0
)

/**
 * Matches document filenames/titles against well-known official password formats
 * for Indian government documents and bank statements.
 *
 * Pure Kotlin (no Android dependencies) so matching logic is directly unit-testable.
 */
object PdfPasswordHints {

    private data class HintRule(
        val hint: PdfPasswordHint,
        val matcher: (normalizedText: String, tokens: Set<String>) -> Boolean
    )

    private val rules: List<HintRule> = listOf(
        // Government & Identity Documents
        HintRule(
            hint = PdfPasswordHint(
                id = "aadhaar",
                issuerName = "Aadhaar (e-Aadhaar)",
                formatSummary = "First 4 letters of your name in CAPITAL + Year of Birth (YYYY)",
                formatSummaryHindi = "नाम के पहले 4 अक्षर बड़े अक्षरों (CAPITAL) में + जन्म वर्ष (YYYY)",
                example = "Suresh Kumar, 1990 → SURE1990",
                priority = 100
            ),
            matcher = { text, _ ->
                text.contains("aadhaar") ||
                    text.contains("aadhar") ||
                    text.contains("eaadhaar") ||
                    text.contains("eaadhar") ||
                    text.contains("uidai")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "cdsl_cas",
                issuerName = "CDSL e-CAS Statement",
                formatSummary = "PAN in CAPITAL + Date of Birth (DDMMYYYY)",
                formatSummaryHindi = "PAN बड़े अक्षरों में + जन्मतिथि (DDMMYYYY)",
                example = "ABCDE1234F01011990",
                priority = 95
            ),
            matcher = { text, tokens ->
                text.contains("cdsl") || (tokens.contains("ecas") && !text.contains("nsdl"))
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "nsdl_cas",
                issuerName = "NSDL e-CAS Statement",
                formatSummary = "PAN in CAPITAL letters",
                formatSummaryHindi = "आपका PAN बड़े अक्षरों (CAPITAL) में",
                example = "ABCDE1234F",
                alternateNote = "Some NSDL e-CAS variants also append DOB; check the issuer email if needed.",
                priority = 94
            ),
            matcher = { text, _ ->
                text.contains("nsdl") && !text.contains("pan")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "epan",
                issuerName = "e-PAN Card",
                formatSummary = "Date of Birth in DDMMYYYY format (8 digits, no spaces)",
                formatSummaryHindi = "जन्मतिथि DDMMYYYY फ़ॉर्मेट में (8 अंक, बिना स्पेस)",
                example = "15 Aug 1990 → 15081990",
                alternateNote = "For companies/firms, use Date of Incorporation (DDMMYYYY).",
                priority = 92
            ),
            matcher = { text, tokens ->
                text.contains("epan") ||
                    text.contains("e_pan") ||
                    text.contains("e-pan") ||
                    text.contains("pancard") ||
                    text.contains("pan_card") ||
                    text.contains("utiitsl") ||
                    (text.contains("nsdl") && text.contains("pan")) ||
                    (tokens.contains("pan") && !text.contains("panel") && !text.contains("panchayat"))
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "form_26as",
                issuerName = "Income Tax Form 26AS",
                formatSummary = "Date of Birth in DDMMYYYY format (8 digits)",
                formatSummaryHindi = "जन्मतिथि DDMMYYYY फ़ॉर्मेट में (8 अंक)",
                example = "15 Aug 1990 → 15081990",
                priority = 90
            ),
            matcher = { text, _ ->
                text.contains("26as") || text.contains("form26")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "epfo",
                issuerName = "EPFO / PF Statement",
                formatSummary = "Date of Birth in DDMMYY format",
                formatSummaryHindi = "जन्मतिथि DDMMYY फ़ॉर्मेट में",
                example = "15 Aug 1990 → 150890",
                alternateNote = "Direct portal passbooks are usually unlocked; if locked, check the SMS/email hint.",
                priority = 80
            ),
            matcher = { text, tokens ->
                text.contains("epfo") || tokens.contains("uan") || (tokens.contains("pf") && text.contains("passbook"))
            }
        ),

        // Major Indian Banks & Credit Cards
        HintRule(
            hint = PdfPasswordHint(
                id = "sbi_card",
                issuerName = "SBI Credit Card",
                formatSummary = "First 4 letters of name in CAPITAL + Date of Birth (DDMM)",
                formatSummaryHindi = "नाम के पहले 4 अक्षर CAPITAL में + जन्मतिथि (DDMM)",
                example = "Suresh, 15 Mar → SURE1503",
                priority = 96
            ),
            matcher = { text, tokens ->
                hasSbi(text, tokens) && hasCreditCardKeyword(text, tokens)
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "sbi_bank",
                issuerName = "SBI Bank Statement",
                formatSummary = "YONO/Email: Last 5 digits of mobile + DOB (DDMMYY)",
                formatSummaryHindi = "YONO/ईमेल: मोबाइल के आखिरी 5 अंक + जन्मतिथि (DDMMYY)",
                example = "Mobile ...98765, 15 Aug 1990 → 98765150890",
                alternateNote = "NetBanking statements often use your full 11-digit Account Number.",
                priority = 85
            ),
            matcher = { text, tokens ->
                hasSbi(text, tokens)
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "hdfc_card",
                issuerName = "HDFC Credit Card",
                formatSummary = "First 4 letters of name in CAPITAL + Last 4 digits of card",
                formatSummaryHindi = "नाम के पहले 4 अक्षर CAPITAL में + कार्ड के आखिरी 4 अंक",
                example = "Rajesh, card ...4321 → RAJE4321",
                priority = 96
            ),
            matcher = { text, tokens ->
                text.contains("hdfc") && hasCreditCardKeyword(text, tokens)
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "hdfc_bank",
                issuerName = "HDFC Bank Statement",
                formatSummary = "Customer ID (NetBanking User ID)",
                formatSummaryHindi = "आपकी Customer ID (NetBanking User ID)",
                alternateNote = "Some HDFC statement variants use first 4 letters of name (CAPITAL) + DDMM.",
                priority = 85
            ),
            matcher = { text, _ ->
                text.contains("hdfc")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "icici_bank",
                issuerName = "ICICI Bank Statement",
                formatSummary = "First 4 letters of name in lowercase + Date of Birth (DDMM)",
                formatSummaryHindi = "नाम के पहले 4 अक्षर छोटे अक्षरों (lowercase) में + जन्मतिथि (DDMM)",
                example = "Rajesh, 15 Mar → raje1503",
                alternateNote = "Some channels use your 12-digit Account Number instead.",
                priority = 85
            ),
            matcher = { text, _ ->
                text.contains("icici")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "axis_bank",
                issuerName = "Axis Bank Statement",
                formatSummary = "First 4 letters of name in CAPITAL + Date of Birth (DDMM)",
                formatSummaryHindi = "नाम के पहले 4 अक्षर CAPITAL में + जन्मतिथि (DDMM)",
                example = "Rajesh, 15 Mar → RAJE1503",
                alternateNote = "Depending on channel, Customer ID or DOB (DDMMYYYY) may be used.",
                priority = 85
            ),
            matcher = { text, _ ->
                text.contains("axis")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "kotak_card",
                issuerName = "Kotak Credit Card",
                formatSummary = "First 4 letters of name + Date of Birth (DDMM)",
                formatSummaryHindi = "नाम के पहले 4 अक्षर + जन्मतिथि (DDMM)",
                example = "Anil, 05 Jan → ANIL0501",
                priority = 95
            ),
            matcher = { text, tokens ->
                text.contains("kotak") && hasCreditCardKeyword(text, tokens)
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "kotak_bank",
                issuerName = "Kotak Mahindra Bank",
                formatSummary = "CRN (Customer Relationship Number) or DOB (DDMMYYYY)",
                formatSummaryHindi = "आपका CRN नंबर या जन्मतिथि (DDMMYYYY)",
                alternateNote = "Check the bank email for the exact channel format.",
                priority = 85
            ),
            matcher = { text, _ ->
                text.contains("kotak")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "pnb_bank",
                issuerName = "Punjab National Bank (PNB)",
                formatSummary = "Date of Birth in DDMMYYYY format",
                formatSummaryHindi = "जन्मतिथि DDMMYYYY फ़ॉर्मेट में",
                example = "15 Aug 1990 → 15081990",
                alternateNote = "Some PNB statements use Account Number or Customer ID.",
                priority = 85
            ),
            matcher = { text, tokens ->
                tokens.contains("pnb") ||
                    text.contains("punjabnational") ||
                    text.contains("punjab_national") ||
                    text.contains("punjab national")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "bob_bank",
                issuerName = "Bank of Baroda (BOB)",
                formatSummary = "First 4 letters of name + Date of Birth (DDMM)",
                formatSummaryHindi = "नाम के पहले 4 अक्षर + जन्मतिथि (DDMM)",
                alternateNote = "Some channels use your 10-digit mobile number or 9-digit Customer ID.",
                priority = 85
            ),
            matcher = { text, tokens ->
                text.contains("baroda") || text.contains("bobworld") || tokens.contains("bob")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "canara_bank",
                issuerName = "Canara Bank",
                formatSummary = "Full Account Number or Customer ID / CIF",
                formatSummaryHindi = "पूरा अकाउंट नंबर या Customer ID / CIF",
                alternateNote = "Some legacy formats use Date of Birth (DDMMYYYY).",
                priority = 85
            ),
            matcher = { text, _ ->
                text.contains("canara")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "union_bank",
                issuerName = "Union Bank of India",
                formatSummary = "First 4 letters of name in CAPITAL + Date of Birth (DDMM)",
                formatSummaryHindi = "नाम के पहले 4 अक्षर CAPITAL में + जन्मतिथि (DDMM)",
                example = "Rohit, 22 Nov → ROHI2211",
                alternateNote = "NetBanking statements may use your 8–9 digit Customer ID or Account Number.",
                priority = 85
            ),
            matcher = { text, tokens ->
                text.contains("unionbank") ||
                    text.contains("union_bank") ||
                    text.contains("union bank") ||
                    tokens.contains("ubi")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "indusind_bank",
                issuerName = "IndusInd Bank",
                formatSummary = "First 4 letters of name in CAPITAL + Date of Birth (DDMM)",
                formatSummaryHindi = "नाम के पहले 4 अक्षर CAPITAL में + जन्मतिथि (DDMM)",
                example = "Rahul, 05 Mar → RAHU0503",
                alternateNote = "Alternatively, try your 8-digit Customer ID.",
                priority = 85
            ),
            matcher = { text, _ ->
                text.contains("indusind")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "yes_bank",
                issuerName = "Yes Bank",
                formatSummary = "Customer ID (9 digits) + Date of Birth (DDMMYYYY)",
                formatSummaryHindi = "Customer ID (9 अंक) + जन्मतिथि (DDMMYYYY), बिना स्पेस",
                example = "12345678901021990",
                priority = 85
            ),
            matcher = { text, _ ->
                text.contains("yesbank") || text.contains("yes_bank") || text.contains("yes bank")
            }
        ),
        HintRule(
            hint = PdfPasswordHint(
                id = "federal_bank",
                issuerName = "Federal Bank",
                formatSummary = "First 4 letters of name in CAPITAL + Date of Birth (DDMM)",
                formatSummaryHindi = "नाम के पहले 4 अक्षर CAPITAL में + जन्मतिथि (DDMM)",
                example = "Anu Thomas, 10 Sep → ANUT1009",
                priority = 85
            ),
            matcher = { text, _ ->
                text.contains("federal")
            }
        )
    )

    private val commonQuickReferenceIds = listOf(
        "aadhaar",
        "epan",
        "sbi_bank",
        "hdfc_bank",
        "icici_bank",
        "axis_bank",
        "kotak_bank",
        "pnb_bank",
        "bob_bank",
        "canara_bank",
        "union_bank",
        "indusind_bank",
        "yes_bank",
        "federal_bank",
        "form_26as",
        "cdsl_cas",
        "nsdl_cas"
    )

    /**
     * Returns matching official hints ordered by specificity (most specific first).
     * Returns an empty list if the filename/title does not identify a known issuer.
     */
    fun detectHints(
        documentTitle: String? = null,
        fileName: String? = null,
        uriString: String? = null
    ): List<PdfPasswordHint> {
        val combined = listOfNotNull(documentTitle, fileName, uriString)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .lowercase(Locale.ENGLISH)

        if (combined.isBlank()) return emptyList()

        val tokens = combined
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
            .toSet()

        val matched = rules
            .filter { rule -> rule.matcher(combined, tokens) }
            .map { it.hint }
            .sortedByDescending { it.priority }
            .distinctBy { it.id }

        // If a specific Credit Card rule matched, keep it first and avoid cluttering with too many entries
        return matched.take(3)
    }

    /**
     * Returns curated list of official common password formats for user reference when a PDF
     * has a generic filename (e.g., "statement.pdf" or "document.pdf").
     */
    fun getCommonHints(): List<PdfPasswordHint> {
        val byId = rules.associate { it.hint.id to it.hint }
        return commonQuickReferenceIds.mapNotNull { byId[it] }
    }

    private fun hasSbi(text: String, tokens: Set<String>): Boolean =
        tokens.contains("sbi") ||
            text.contains("sbicard") ||
            text.contains("sbi_") ||
            text.contains("sbi-") ||
            text.contains("statebank") ||
            text.contains("state_bank") ||
            text.contains("state bank") ||
            text.contains("yono")

    private fun hasCreditCardKeyword(text: String, tokens: Set<String>): Boolean =
        text.contains("creditcard") ||
            text.contains("credit_card") ||
            text.contains("credit card") ||
            text.contains("sbicard") ||
            tokens.contains("card") ||
            tokens.contains("cc")
}
