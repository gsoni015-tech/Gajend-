package com.example

import com.example.ads.AdMobManager
import com.example.ui.theme.AppFonts
import com.example.util.KrutiDevConverter
import org.junit.Assert.*
import org.junit.Test

/**
 * Local unit tests for document font resolution, Kruti Dev detection, and AdMobManager safeguards.
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun adMobManager_usesExactAdUnitIdsAnd60SecondCooldown() {
    assertEquals("ca-app-pub-9152382053485083~6422928689", AdMobManager.ADMOB_APP_ID)
    assertEquals("ca-app-pub-9152382053485083/1469984904", AdMobManager.INTERSTITIAL_AD_UNIT_ID)
    assertEquals("ca-app-pub-9152382053485083/8342515019", AdMobManager.REWARDED_INTERSTITIAL_AD_UNIT_ID)
    assertEquals("ca-app-pub-9152382053485083/7221005039", AdMobManager.BANNER_AD_UNIT_ID)
    assertEquals(60_000L, AdMobManager.INTERSTITIAL_COOLDOWN_MS)

    AdMobManager.resetForTesting()
    assertTrue(AdMobManager.canShowInterstitial(100_000L))
    assertEquals(0L, AdMobManager.remainingInterstitialCooldownMs(100_000L))

    AdMobManager.setLastInterstitialShownTimestampForTesting(100_000L)
    assertFalse(AdMobManager.canShowInterstitial(110_000L))
    assertEquals(50_000L, AdMobManager.remainingInterstitialCooldownMs(110_000L))
    assertFalse(AdMobManager.canShowInterstitial(159_999L))
    assertEquals(1L, AdMobManager.remainingInterstitialCooldownMs(159_999L))
    assertTrue(AdMobManager.canShowInterstitial(160_000L))
    assertEquals(0L, AdMobManager.remainingInterstitialCooldownMs(160_000L))
    AdMobManager.resetForTesting()
  }

  @Test
  fun adMobManager_retryBackoffAndDefaultReadyState() {
    AdMobManager.resetForTesting()
    assertEquals(3, AdMobManager.MAX_LOAD_RETRIES)
    assertEquals(5_000L, AdMobManager.retryDelayForAttempt(0))
    assertEquals(15_000L, AdMobManager.retryDelayForAttempt(1))
    assertEquals(30_000L, AdMobManager.retryDelayForAttempt(2))
    assertEquals(30_000L, AdMobManager.retryDelayForAttempt(99))
    assertFalse(AdMobManager.isRewardedAdReady())
    assertFalse(AdMobManager.isInterstitialReadyFlow.value)
  }

  @Test
  fun resolveFromWordFontName_mapsCommonWordAndHindiFonts() {
    assertEquals(AppFonts.SupportedFont.KRUTI_DEV, AppFonts.resolveFromWordFontName("Kruti Dev 010"))
    assertEquals(AppFonts.SupportedFont.KRUTI_DEV, AppFonts.resolveFromWordFontName("DevLys 010"))
    assertEquals(AppFonts.SupportedFont.HINDI_NOTO, AppFonts.resolveFromWordFontName("Mangal"))
    assertEquals(AppFonts.SupportedFont.HINDI_TIRO, AppFonts.resolveFromWordFontName("Kokila"))
    assertEquals(AppFonts.SupportedFont.ENGLISH_OPEN_SANS, AppFonts.resolveFromWordFontName("Calibri"))
    assertEquals(AppFonts.SupportedFont.ENGLISH_NOTO_SERIF, AppFonts.resolveFromWordFontName("Times New Roman"))
    assertEquals(AppFonts.SupportedFont.ENGLISH_MONO, AppFonts.resolveFromWordFontName("Courier New"))
  }

  @Test
  fun isLikelyKrutiDev_detectsLegacyKrutiAndRejectsUnicodeAndEnglish() {
    assertTrue(KrutiDevConverter.isLikelyKrutiDev("lsok esa çfrfyfi fnukad"))
    assertTrue(KrutiDevConverter.isLikelyKrutiDev("dk;kZy; vkns'k fnukad 12/11/2026"))
    assertFalse(KrutiDevConverter.isLikelyKrutiDev("नमस्ते भारत कार्यालय आदेश"))
    assertFalse(KrutiDevConverter.isLikelyKrutiDev("This is a regular English office document."))
  }

  @Test
  fun detectFontForText_prioritizesScriptAndKrutiDetectionOverGenericDefaults() {
    assertEquals(
      AppFonts.SupportedFont.HINDI_NOTO,
      AppFonts.detectFontForText("कार्यालय आदेश", declaredFontName = "Calibri", isKrutiLikely = false)
    )
    assertEquals(
      AppFonts.SupportedFont.KRUTI_DEV,
      AppFonts.detectFontForText("dk;kZy; vkns'k", declaredFontName = "Calibri", isKrutiLikely = true)
    )
    assertEquals(
      AppFonts.SupportedFont.KRUTI_DEV,
      AppFonts.detectFontForText("jkT; ljdkj", declaredFontName = "Kruti Dev 010", isKrutiLikely = true)
    )
  }

  @Test
  fun sortEntities_sortsByNameDateAndSizeInBothDirectionsWithTieBreakers() {
    val alphaSmallOld = com.example.data.local.PdfEntity(
      path = "/docs/alpha.pdf",
      title = "alpha.pdf",
      uriString = "file:///docs/alpha.pdf",
      sizeBytes = 100L,
      lastModifiedTimestamp = 1_000L,
      lastOpenedTimestamp = 5_000L
    )
    val betaLargeNew = com.example.data.local.PdfEntity(
      path = "/docs/Beta.pdf",
      title = "Beta.pdf",
      uriString = "file:///docs/Beta.pdf",
      sizeBytes = 5_000L,
      lastModifiedTimestamp = 3_000L,
      lastOpenedTimestamp = 2_000L
    )
    val gammaMediumMid = com.example.data.local.PdfEntity(
      path = "/docs/gamma.pdf",
      title = "gamma.pdf",
      uriString = "file:///docs/gamma.pdf",
      sizeBytes = 1_000L,
      lastModifiedTimestamp = 2_000L,
      lastOpenedTimestamp = 9_000L
    )
    val input = listOf(gammaMediumMid, alphaSmallOld, betaLargeNew)

    assertEquals(
      listOf("alpha.pdf", "Beta.pdf", "gamma.pdf"),
      com.example.ui.viewmodel.SortMode.sortEntities(input, com.example.ui.viewmodel.SortMode.NAME_ASC).map { it.title }
    )
    assertEquals(
      listOf("gamma.pdf", "Beta.pdf", "alpha.pdf"),
      com.example.ui.viewmodel.SortMode.sortEntities(input, com.example.ui.viewmodel.SortMode.NAME_DESC).map { it.title }
    )
    assertEquals(
      listOf("Beta.pdf", "gamma.pdf", "alpha.pdf"),
      com.example.ui.viewmodel.SortMode.sortEntities(input, com.example.ui.viewmodel.SortMode.DATE_DESC).map { it.title }
    )
    assertEquals(
      listOf("alpha.pdf", "gamma.pdf", "Beta.pdf"),
      com.example.ui.viewmodel.SortMode.sortEntities(input, com.example.ui.viewmodel.SortMode.DATE_ASC).map { it.title }
    )
    assertEquals(
      listOf("Beta.pdf", "gamma.pdf", "alpha.pdf"),
      com.example.ui.viewmodel.SortMode.sortEntities(input, com.example.ui.viewmodel.SortMode.SIZE_DESC).map { it.title }
    )
    assertEquals(
      listOf("alpha.pdf", "gamma.pdf", "Beta.pdf"),
      com.example.ui.viewmodel.SortMode.sortEntities(input, com.example.ui.viewmodel.SortMode.SIZE_ASC).map { it.title }
    )
    // Recent tab uses lastOpenedTimestamp for DATE_DESC
    assertEquals(
      listOf("gamma.pdf", "alpha.pdf", "Beta.pdf"),
      com.example.ui.viewmodel.SortMode.sortEntities(input, com.example.ui.viewmodel.SortMode.DATE_DESC, isRecentTab = true).map { it.title }
    )
  }

  @Test
  fun filterRecentEntities_excludesUnopenedOrdersDescendingAndFiltersPdfs() {
    val neverOpenedPdf = com.example.data.local.PdfEntity(
      path = "/docs/unopened.pdf",
      title = "unopened.pdf",
      uriString = "file:///docs/unopened.pdf",
      sizeBytes = 100L,
      lastModifiedTimestamp = 10_000L,
      lastOpenedTimestamp = 0L
    )
    val olderPdf = com.example.data.local.PdfEntity(
      path = "/docs/invoice.pdf",
      title = "invoice.pdf",
      uriString = "file:///docs/invoice.pdf",
      sizeBytes = 200L,
      lastModifiedTimestamp = 2_000L,
      lastOpenedTimestamp = 4_000L
    )
    val recentWord = com.example.data.local.PdfEntity(
      path = "/docs/notes.docx",
      title = "notes.docx",
      uriString = "file:///docs/notes.docx",
      sizeBytes = 300L,
      lastModifiedTimestamp = 3_000L,
      lastOpenedTimestamp = 7_000L
    )
    val newestPdf = com.example.data.local.PdfEntity(
      path = "/docs/manual.pdf",
      title = "manual.pdf",
      uriString = "file:///docs/manual.pdf",
      sizeBytes = 400L,
      lastModifiedTimestamp = 1_000L,
      lastOpenedTimestamp = 9_000L
    )
    val items = listOf(neverOpenedPdf, olderPdf, recentWord, newestPdf)

    assertEquals(
      listOf("manual.pdf", "notes.docx", "invoice.pdf"),
      com.example.ui.viewmodel.PdfViewModel.filterRecentEntities(
        items = items,
        filterMode = com.example.ui.viewmodel.RecentFilterMode.ALL
      ).map { it.title }
    )

    assertEquals(
      listOf("manual.pdf", "invoice.pdf"),
      com.example.ui.viewmodel.PdfViewModel.filterRecentEntities(
        items = items,
        filterMode = com.example.ui.viewmodel.RecentFilterMode.PDF
      ).map { it.title }
    )

    assertEquals(
      listOf("invoice.pdf"),
      com.example.ui.viewmodel.PdfViewModel.filterRecentEntities(
        items = items,
        filterMode = com.example.ui.viewmodel.RecentFilterMode.PDF,
        query = "inv"
      ).map { it.title }
    )
  }

  @Test
  fun pdfZoomMath_preventsExcessiveZoomOutAndSplitsVerticalPanForPageScrolling() {
    // Minimum resting zoom must never shrink below 1.0f (fit-to-width)
    assertEquals(1.0f, com.example.ui.components.PdfZoomMath.clampScaleResting(0.35f), 0.0001f)
    assertEquals(1.0f, com.example.ui.components.PdfZoomMath.clampScaleResting(0.99f), 0.0001f)
    assertEquals(2.5f, com.example.ui.components.PdfZoomMath.clampScaleResting(2.5f), 0.0001f)
    assertEquals(4.0f, com.example.ui.components.PdfZoomMath.clampScaleResting(5.5f), 0.0001f)

    // Elastic pinch only allows slight temporary rubber-band down to 0.90f before snapping back to 1.0f
    assertEquals(0.90f, com.example.ui.components.PdfZoomMath.clampScaleDuringPinch(0.35f), 0.0001f)
    assertEquals(4.32f, com.example.ui.components.PdfZoomMath.clampScaleDuringPinch(6.0f), 0.001f)

    // Offsets at scale <= 1.0f remain strictly centered (0, 0)
    val unzoomed = com.example.ui.components.PdfZoomMath.clampOffsets(
      scale = 0.92f,
      viewWidth = 1000f,
      viewHeight = 2000f,
      rawX = 350f,
      rawY = -420f
    )
    assertEquals(0f, unzoomed.first, 0.0001f)
    assertEquals(0f, unzoomed.second, 0.0001f)

    // Double-tap near top-left corner at 2.5x clamps cleanly to +maxX, +maxY
    val dtCorner = com.example.ui.components.PdfZoomMath.computeDoubleTapTargetOffsets(
      targetScale = 2.5f,
      tapX = 0f,
      tapY = 0f,
      viewWidth = 1000f,
      viewHeight = 2000f
    )
    assertEquals(750f, dtCorner.first, 0.01f)
    assertEquals(1500f, dtCorner.second, 0.01f)

    // Vertical pan + page scroll delegation at 2.0x (maxY = 1000f):
    // When at -900f and dragging UP by -300f, offsetY absorbs -100f (to -1000f) and delegates -200f to LazyColumn!
    val splitForward = com.example.ui.components.PdfZoomMath.splitVerticalPanAndScroll(
      currentOffsetY = -900f,
      panDeltaY = -300f,
      maxY = 1000f
    )
    assertEquals(-1000f, splitForward.newOffsetY, 0.01f)
    assertEquals(-200f, splitForward.leftoverPanDeltaY, 0.01f)

    // When already at -1000f bottom overhang and continuing UP, 100% of drag goes straight to next pages
    val splitContinuousNext = com.example.ui.components.PdfZoomMath.splitVerticalPanAndScroll(
      currentOffsetY = -1000f,
      panDeltaY = -250f,
      maxY = 1000f
    )
    assertEquals(-1000f, splitContinuousNext.newOffsetY, 0.01f)
    assertEquals(-250f, splitContinuousNext.leftoverPanDeltaY, 0.01f)

    // Dragging DOWN from -1000f by +2200f pans overhang to +1000f (2000px) and sends +200px to previous pages
    val splitBackward = com.example.ui.components.PdfZoomMath.splitVerticalPanAndScroll(
      currentOffsetY = -1000f,
      panDeltaY = 2200f,
      maxY = 1000f
    )
    assertEquals(1000f, splitBackward.newOffsetY, 0.01f)
    assertEquals(200f, splitBackward.leftoverPanDeltaY, 0.01f)

    // Double-tap-and-drag quick zoom: drag down zooms in, drag up zooms out symmetrically
    val zoomedIn = com.example.ui.components.PdfZoomMath.computeQuickZoomScale(
      currentScale = 1.0f,
      verticalDeltaPx = 300f,
      densityPxPerDp = 3.0f
    )
    assertTrue(zoomedIn > 2.0f && zoomedIn < 2.2f)

    val zoomedBackOut = com.example.ui.components.PdfZoomMath.computeQuickZoomScale(
      currentScale = zoomedIn,
      verticalDeltaPx = -300f,
      densityPxPerDp = 3.0f
    )
    assertEquals(1.0f, zoomedBackOut, 0.001f)

    // Elastic upper/lower bounds respected during quick zoom
    assertEquals(
      4.32f,
      com.example.ui.components.PdfZoomMath.computeQuickZoomScale(4.0f, 900f, 3.0f),
      0.001f
    )
    assertEquals(
      0.90f,
      com.example.ui.components.PdfZoomMath.computeQuickZoomScale(1.0f, -900f, 3.0f),
      0.001f
    )
  }

  @Test
  fun appUpdateManager_validatesVersionComparisonHttpsUrlsAndApkHeader() {
    assertTrue(com.example.update.AppUpdateManager.isUpdateAvailable(1L, 2L))
    assertFalse(com.example.update.AppUpdateManager.isUpdateAvailable(2L, 2L))
    assertFalse(com.example.update.AppUpdateManager.isUpdateAvailable(3L, 2L))

    assertTrue(com.example.update.AppUpdateManager.isValidHttpsApkUrl("https://github.com/user/repo/releases/download/v2/app.apk"))
    assertFalse(com.example.update.AppUpdateManager.isValidHttpsApkUrl("http://example.com/app.apk"))
    assertFalse(com.example.update.AppUpdateManager.isValidHttpsApkUrl("https://127.0.0.1/app.apk"))
    assertFalse(com.example.update.AppUpdateManager.isValidHttpsApkUrl("https://192.168.1.10/app.apk"))
    assertFalse(com.example.update.AppUpdateManager.isValidHttpsApkUrl("https://localhost/app.apk"))
    assertFalse(com.example.update.AppUpdateManager.isValidHttpsApkUrl("file:///sdcard/app.apk"))

    assertTrue(com.example.update.AppUpdateManager.isValidApkHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00), 5))
    assertFalse(com.example.update.AppUpdateManager.isValidApkHeader("<!DOCTYPE html>".toByteArray(), 15))
    assertFalse(com.example.update.AppUpdateManager.isValidApkHeader(byteArrayOf(0x50, 0x4B), 2))

    val parsed = com.example.update.AppUpdateManager.parseReleaseMap(
      mapOf(
        "latestVersionCode" to 2,
        "latestVersionName" to "1.1",
        "apkUrl" to "https://example.com/narayani-v1.1.apk",
        "releaseNotes" to "Zoom & Cloud Sync improvements",
        "forceUpdate" to false
      )
    )
    assertNotNull(parsed)
    assertEquals(2L, parsed!!.latestVersionCode)
    assertEquals("1.1", parsed.latestVersionName)

    assertNull(
      com.example.update.AppUpdateManager.parseReleaseMap(
        mapOf(
          "latestVersionCode" to 2,
          "latestVersionName" to "1.1",
          "apkUrl" to "http://insecure.example/app.apk"
        )
      )
    )

    val snakeCaseParsed = com.example.update.AppUpdateManager.parseReleaseMap(
      mapOf(
        "latest_version_code" to "3",
        "latest_version_name" to "1.2",
        "apk_url" to "https://example.com/narayani-v1.2.apk",
        "release_notes" to "Bug fixes",
        "force_update" to "true"
      )
    )
    assertNotNull(snakeCaseParsed)
    assertEquals(3L, snakeCaseParsed!!.latestVersionCode)
    assertEquals("1.2", snakeCaseParsed.latestVersionName)
    assertEquals(true, snakeCaseParsed.forceUpdate)

    assertFalse(com.example.update.AppUpdateManager.isDirectApkUpdateEnabled())
    assertEquals(
      "https://play.google.com/store/apps/details?id=com.narayani.pdfreader",
      com.example.update.AppUpdateManager.buildPlayStoreWebUrl("com.narayani.pdfreader")
    )
    assertTrue(
      com.example.update.AppUpdateManager.formatUpdateErrorMessage(RuntimeException("offline"))
        .contains("internet connection", ignoreCase = true)
    )

    // Google Drive URL & ID extraction
    assertEquals(
      "1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R",
      com.example.update.AppUpdateManager.GOOGLE_DRIVE_UPDATE_FILE_ID
    )
    assertEquals(
      "1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R",
      com.example.update.AppUpdateManager.extractGoogleDriveFileId(
        com.example.update.AppUpdateManager.GOOGLE_DRIVE_UPDATE_SHARE_URL
      )
    )
    assertEquals(
      "https://drive.google.com/uc?export=download&id=1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R",
      com.example.update.AppUpdateManager.buildGoogleDriveDirectDownloadUrl()
    )
    assertEquals(
      "https://drive.usercontent.google.com/download?id=1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R&export=download&confirm=t",
      com.example.update.AppUpdateManager.buildGoogleDriveUserContentUrl()
    )

    // Version comparison (versionCode & semantic versionName)
    assertTrue(com.example.update.AppUpdateManager.compareVersionNames("1.2.0", "1.1.9") > 0)
    assertTrue(com.example.update.AppUpdateManager.compareVersionNames("v2.0", "1.9.5") > 0)
    assertEquals(0, com.example.update.AppUpdateManager.compareVersionNames("1.0.0", "1.0"))
    assertTrue(
      com.example.update.AppUpdateManager.isReleaseNewerThanCurrent(
        currentVersionCode = 1L,
        currentVersionName = "1.0",
        release = com.example.update.AppReleaseConfig(latestVersionCode = 2L, latestVersionName = "1.1")
      )
    )
    assertTrue(
      com.example.update.AppUpdateManager.isReleaseNewerThanCurrent(
        currentVersionCode = 1L,
        currentVersionName = "1.0",
        release = com.example.update.AppReleaseConfig(latestVersionCode = 0L, latestVersionName = "1.2.0")
      )
    )
    assertTrue(
      com.example.update.AppUpdateManager.isReleaseNewerThanCurrent(
        currentVersionCode = 1L,
        currentVersionName = "1.0",
        release = com.example.update.AppReleaseConfig(latestVersionCode = 1L, latestVersionName = "1.1")
      )
    )
    assertFalse(
      com.example.update.AppUpdateManager.isReleaseNewerThanCurrent(
        currentVersionCode = 2L,
        currentVersionName = "1.1",
        release = com.example.update.AppReleaseConfig(latestVersionCode = 2L, latestVersionName = "1.1")
      )
    )
    assertFalse(
      com.example.update.AppUpdateManager.isReleaseNewerThanCurrent(
        currentVersionCode = 3L,
        currentVersionName = "1.1",
        release = com.example.update.AppReleaseConfig(latestVersionCode = 2L, latestVersionName = "1.2")
      )
    )

    // Plain-text key=value / multi-line release notes parsing
    val kvRelease = com.example.update.AppUpdateManager.parseDriveUpdateText(
      rawBody = """
        # Narayani PDF Reader Update
        versionCode=2
        versionName=1.1
        downloadUrl=https://example.com/narayani-v1.1.apk
        forceUpdate=false
        releaseNotes=- Faster PDF rendering
        - Bug fixes and stability improvements
      """.trimIndent()
    )
    assertNotNull(kvRelease)
    assertEquals(2L, kvRelease!!.latestVersionCode)
    assertEquals("1.1", kvRelease.latestVersionName)
    assertEquals("https://example.com/narayani-v1.1.apk", kvRelease.apkUrl)
    assertTrue(kvRelease.releaseNotes.contains("Faster PDF rendering"))
    assertTrue(kvRelease.releaseNotes.contains("Bug fixes and stability improvements"))

    // Fallback download URL + single-line version support + HTML rejection
    val singleLineRelease = com.example.update.AppUpdateManager.parseDriveUpdateText(
      rawBody = "1.2.0",
      fallbackDownloadUrl = "https://play.google.com/store/apps/details?id=com.narayani.pdfreader"
    )
    assertNotNull(singleLineRelease)
    assertEquals("1.2.0", singleLineRelease!!.latestVersionName)
    assertEquals(
      "https://play.google.com/store/apps/details?id=com.narayani.pdfreader",
      singleLineRelease.apkUrl
    )
    assertNull(
      com.example.update.AppUpdateManager.parseDriveUpdateText("<!DOCTYPE html><html><body>Login</body></html>")
    )
  }

  @Test
  fun appAnalytics_sanitizesParamsAndNormalizesDocumentTypes() {
    assertEquals(
      "pdf_to_jpg",
      com.example.analytics.AppAnalytics.sanitizeParamValue("  PDF to JPG! ")
    )
    assertEquals(
      "unknown",
      com.example.analytics.AppAnalytics.sanitizeParamValue("   ///  ")
    )
    assertEquals(
      40,
      com.example.analytics.AppAnalytics.sanitizeParamValue("a".repeat(60)).length
    )

    assertEquals(
      "lock_unlock",
      com.example.analytics.AppAnalytics.normalizeToolName("lock_pdf")
    )
    assertEquals(
      "lock_unlock",
      com.example.analytics.AppAnalytics.normalizeToolName("unlock_pdf")
    )
    assertEquals(
      "image_to_pdf",
      com.example.analytics.AppAnalytics.normalizeToolName("image_to_pdf")
    )
    assertEquals(
      "compress_pdf",
      com.example.analytics.AppAnalytics.normalizeToolName("compress_pdf")
    )
    assertEquals(
      "split_pdf",
      com.example.analytics.AppAnalytics.normalizeToolName("split_pdf")
    )

    assertEquals(
      "pdf",
      com.example.analytics.AppAnalytics.normalizeDocTypeLabel(com.example.data.local.DocumentType.PDF)
    )
    assertEquals(
      "word",
      com.example.analytics.AppAnalytics.normalizeDocTypeLabel(com.example.data.local.DocumentType.WORD)
    )
    assertEquals(
      "excel",
      com.example.analytics.AppAnalytics.normalizeDocTypeLabel(com.example.data.local.DocumentType.EXCEL)
    )
    assertEquals(
      "other",
      com.example.analytics.AppAnalytics.normalizeDocTypeLabel(com.example.data.local.DocumentType.OTHER)
    )
  }

  @Test
  fun pushNotificationManager_parsesNotificationTargetsAndTopics() {
    assertEquals(
      com.example.notifications.NotificationTarget.UPDATE_CHECK,
      com.example.notifications.PushNotificationManager.parseNotificationTarget("update_check", null)
    )
    assertEquals(
      com.example.notifications.NotificationTarget.UPDATE_CHECK,
      com.example.notifications.PushNotificationManager.parseNotificationTarget(null, "app_update")
    )
    assertEquals(
      com.example.notifications.NotificationTarget.TOOLS,
      com.example.notifications.PushNotificationManager.parseNotificationTarget("TOOLS", null)
    )
    assertEquals(
      com.example.notifications.NotificationTarget.RECENT,
      com.example.notifications.PushNotificationManager.parseNotificationTarget("recent", null)
    )
    assertEquals(
      com.example.notifications.NotificationTarget.DOCUMENTS,
      com.example.notifications.PushNotificationManager.parseNotificationTarget(null, null)
    )
    assertEquals("app_updates", com.example.notifications.PushNotificationManager.TOPIC_APP_UPDATES)
    assertEquals("feature_tips", com.example.notifications.PushNotificationManager.TOPIC_FEATURE_TIPS)
  }

  @Test
  fun textToSpeechHelper_detectsMultilingualLocalesAndChunksLongText() {
    assertEquals(
      "hi",
      com.example.reader.TextToSpeechHelper.detectLocaleForText("भारत एक महान देश है और हिंदी भाषा सुंदर है।").language
    )
    assertEquals(
      "en",
      com.example.reader.TextToSpeechHelper.detectLocaleForText("Quarterly PDF analytics report overview.").language
    )
    assertEquals(
      "bn",
      com.example.reader.TextToSpeechHelper.detectLocaleForText("বাংলা লেখা সুন্দর").language
    )
    assertEquals("hi", com.example.reader.TextToSpeechHelper.localeForLanguageCode("hi").language)
    assertEquals("mr", com.example.reader.TextToSpeechHelper.localeForLanguageCode("mr").language)
    assertEquals("en", com.example.reader.TextToSpeechHelper.localeForLanguageCode("en").language)

    val longDoc = buildString {
      repeat(20) { idx ->
        append("Sentence number $idx in English and हिन्दी भाषा। ")
      }
    }
    val chunks = com.example.reader.TextToSpeechHelper.splitTextIntoChunks(longDoc, maxChunkLength = 150)
    assertTrue(chunks.size >= 4)
    assertTrue(chunks.all { it.isNotBlank() && it.length <= 150 })
    assertTrue(chunks.joinToString(" ").contains("Sentence number 19"))
  }

  @Test
  fun documentTranslator_detectsHeuristicsAndSplitsChunksSafely() {
    assertEquals(
      com.google.mlkit.nl.translate.TranslateLanguage.HINDI,
      com.example.reader.DocumentTranslator.detectLanguageHeuristic("यह एक हिन्दी दस्तावेज़ है।")
    )
    assertEquals(
      com.google.mlkit.nl.translate.TranslateLanguage.ENGLISH,
      com.example.reader.DocumentTranslator.detectLanguageHeuristic("Welcome to Narayani PDF Reader.")
    )
    assertEquals(
      "Auto Detect",
      com.example.reader.DocumentTranslator.displayNameForCode(com.example.reader.DocumentTranslator.AUTO_DETECT_CODE)
    )
    assertEquals(
      "Hindi",
      com.example.reader.DocumentTranslator.displayNameForCode(com.google.mlkit.nl.translate.TranslateLanguage.HINDI)
    )

    val longBody = "First paragraph.\n\nSecond paragraph.\n\n" + "Word ".repeat(300)
    val batches = com.example.reader.DocumentTranslator.splitForTranslation(longBody, maxChars = 400)
    assertTrue(batches.size >= 3)
    assertTrue(batches.all { it.isNotBlank() && it.length <= 400 })
  }

  @Test
  fun documentSearchUtils_matchesHindiEnglishNfcAndDiacritics() {
    // Query length rules: single Devanagari char searchable, single ASCII skipped
    assertTrue(com.example.pdf.text.DocumentSearchUtils.isSearchableQuery("अ"))
    assertFalse(com.example.pdf.text.DocumentSearchUtils.isSearchableQuery("a"))
    assertTrue(com.example.pdf.text.DocumentSearchUtils.isSearchableQuery("ab"))

    // Hindi Devanagari + zero-width char tolerance + strict matra preservation
    assertTrue(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("भारत\u200B एक देश है", "भारत"))
    assertTrue(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("हिन्दी दस्तावेज़", "दस्तावेज़"))
    assertFalse(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("भारत देश", "भरत"))

    // English case-insensitive & multi-line whitespace-collapsed search
    assertTrue(
      com.example.pdf.text.DocumentSearchUtils.containsMultilingual(
        "Quarterly\n   Revenue   Report",
        "revenue report"
      )
    )

    // Latin diacritics
    assertTrue(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("Café résumé", "cafe resume"))
  }

  @Test
  fun pdfTextExtractor_extractsHindiUtf16AndToUnicodeCMapAndSearchesPages() {
    val cmapContent = """
      /CIDInit /ProcSet findresource begin
      begincmap
      3 beginbfchar
      <0001> <0928>
      <0002> <092E>
      <0003> <0938>
      endbfchar
      endcmap
    """.trimIndent()

    val page1Stream = "BT /F1 12 Tf (Hello World Page One) Tj <FEFF092D093E09300924> Tj ET"
    val page2Stream = "BT /F1 12 Tf <000100020003> Tj ET"

    val syntheticPdf = buildString {
      append("%PDF-1.4\n")
      append("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
      append("2 0 obj << /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >> endobj\n")
      append("3 0 obj << /Type /Page /Parent 2 0 R /Contents 5 0 R >> endobj\n")
      append("4 0 obj << /Type /Page /Parent 2 0 R /Resources << /Font << /F1 7 0 R >> >> /Contents 6 0 R >> endobj\n")
      append("5 0 obj << /Length ${page1Stream.length} >>\nstream\n$page1Stream\nendstream\nendobj\n")
      append("6 0 obj << /Length ${page2Stream.length} >>\nstream\n$page2Stream\nendstream\nendobj\n")
      append("7 0 obj << /Type /Font /Subtype /Type0 /ToUnicode 8 0 R >> endobj\n")
      append("8 0 obj << /Length ${cmapContent.length} >>\nstream\n$cmapContent\nendstream\nendobj\n")
      append("%%EOF")
    }.toByteArray(Charsets.ISO_8859_1)

    val pages = com.example.pdf.text.PdfTextExtractor.extractAllTextFromBytes(syntheticPdf)
    assertEquals(2, pages.size)
    assertTrue(pages[0].orEmpty().contains("Hello World Page One"))
    assertTrue(pages[0].orEmpty().contains("भारत"))
    assertTrue(pages[1].orEmpty().contains("नमस"))

    val hindiMatchesPage1 = com.example.pdf.text.PdfTextExtractor.search(pages, "भारत", totalPages = 2)
    assertEquals(1, hindiMatchesPage1.size)
    assertEquals(1, hindiMatchesPage1.first().pageNumber)

    val hindiMatchesPage2 = com.example.pdf.text.PdfTextExtractor.search(pages, "नमस", totalPages = 2)
    assertEquals(1, hindiMatchesPage2.size)
    assertEquals(2, hindiMatchesPage2.first().pageNumber)

    val englishMatches = com.example.pdf.text.PdfTextExtractor.search(pages, "page one", totalPages = 2)
    assertEquals(1, englishMatches.size)
    assertEquals(1, englishMatches.first().pageNumber)
  }

  @Test
  fun documentType_resolvesPdfWordExcelPowerPointAndTextExtensions() {
    assertEquals(
      com.example.data.local.DocumentType.PDF,
      com.example.data.local.DocumentType.resolve("/storage/emulated/0/Download/bill.PDF", "bill.PDF")
    )
    assertEquals(
      com.example.data.local.DocumentType.WORD,
      com.example.data.local.DocumentType.resolve("/docs/letter.docx", "letter.docx")
    )
    assertEquals(
      com.example.data.local.DocumentType.WORD,
      com.example.data.local.DocumentType.resolve("/docs/memo.rtf", "memo.rtf")
    )
    assertEquals(
      com.example.data.local.DocumentType.EXCEL,
      com.example.data.local.DocumentType.resolve("/docs/budget.xlsx", "budget.xlsx")
    )
    assertEquals(
      com.example.data.local.DocumentType.EXCEL,
      com.example.data.local.DocumentType.resolve("/docs/data.csv", "data.csv")
    )
    assertEquals(
      com.example.data.local.DocumentType.PPT,
      com.example.data.local.DocumentType.resolve("/docs/deck.pptx", "deck.pptx")
    )
    assertEquals(
      com.example.data.local.DocumentType.PPT,
      com.example.data.local.DocumentType.resolve("/docs/slides.ppsx", "slides.ppsx")
    )
    assertEquals(
      com.example.data.local.DocumentType.TEXT,
      com.example.data.local.DocumentType.resolve("/docs/notes.txt", "notes.txt")
    )
    assertEquals(
      com.example.data.local.DocumentType.TEXT,
      com.example.data.local.DocumentType.resolve("/docs/readme.md", "readme.md")
    )
    assertEquals("ppt", com.example.analytics.AppAnalytics.normalizeDocTypeLabel(com.example.data.local.DocumentType.PPT))
    assertEquals("text", com.example.analytics.AppAnalytics.normalizeDocTypeLabel(com.example.data.local.DocumentType.TEXT))

    val recentPpt = com.example.data.local.PdfEntity(
      path = "/docs/pitch.pptx",
      title = "pitch.pptx",
      uriString = "file:///docs/pitch.pptx",
      sizeBytes = 500L,
      lastModifiedTimestamp = 1_000L,
      lastOpenedTimestamp = 6_000L
    )
    val recentTxt = com.example.data.local.PdfEntity(
      path = "/docs/todo.txt",
      title = "todo.txt",
      uriString = "file:///docs/todo.txt",
      sizeBytes = 120L,
      lastModifiedTimestamp = 1_000L,
      lastOpenedTimestamp = 8_000L
    )
    assertEquals(
      listOf("pitch.pptx"),
      com.example.ui.viewmodel.PdfViewModel.filterRecentEntities(
        listOf(recentPpt, recentTxt),
        com.example.ui.viewmodel.RecentFilterMode.PPT
      ).map { it.title }
    )
    assertEquals(
      listOf("todo.txt"),
      com.example.ui.viewmodel.PdfViewModel.filterRecentEntities(
        listOf(recentPpt, recentTxt),
        com.example.ui.viewmodel.RecentFilterMode.TEXT
      ).map { it.title }
    )
  }

  @Test
  fun permissionUtils_excludesMediaRuntimePermissions() {
    val perms = com.example.util.PermissionUtils.getStandardPermissions().toList()
    assertTrue(perms.isEmpty())
    assertFalse(perms.contains("android.permission.READ_EXTERNAL_STORAGE"))
    assertFalse(perms.contains("android.permission.WRITE_EXTERNAL_STORAGE"))
    assertFalse(perms.contains("android.permission.READ_MEDIA_IMAGES"))
    assertFalse(perms.contains("android.permission.READ_MEDIA_VIDEO"))
  }
}
