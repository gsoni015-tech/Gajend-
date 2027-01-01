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

    assertEquals("ca-app-pub-3940256099942544/2247696110", AdMobManager.NATIVE_APP_INSTALL_AD_UNIT_ID)
    assertEquals(60_000L, AdMobManager.APP_INSTALL_AD_COOLDOWN_MS)
    assertTrue(AdMobManager.canShowAppInstallAd(200_000L))
    assertEquals(0L, AdMobManager.remainingAppInstallCooldownMs(200_000L))

    AdMobManager.setLastAppInstallShownTimestampForTesting(200_000L)
    assertFalse(AdMobManager.canShowAppInstallAd(210_000L))
    assertEquals(50_000L, AdMobManager.remainingAppInstallCooldownMs(210_000L))
    assertFalse(AdMobManager.canShowAppInstallAd(259_999L))
    assertEquals(1L, AdMobManager.remainingAppInstallCooldownMs(259_999L))
    assertTrue(AdMobManager.canShowAppInstallAd(260_000L))
    assertEquals(0L, AdMobManager.remainingAppInstallCooldownMs(260_000L))
    assertFalse(AdMobManager.isAppInstallAdReadyFlow.value)
    AdMobManager.resetForTesting()
  }

  @Test
  fun adMobManager_retryBackoffAndDefaultReadyState() {
    AdMobManager.resetForTesting()
    assertEquals(3, AdMobManager.MAX_LOAD_RETRIES)
    assertEquals(4_000L, AdMobManager.retryDelayForAttempt(0))
    assertEquals(10_000L, AdMobManager.retryDelayForAttempt(1))
    assertEquals(25_000L, AdMobManager.retryDelayForAttempt(2))
    assertEquals(25_000L, AdMobManager.retryDelayForAttempt(99))
    assertEquals(60_000L, AdMobManager.RETRY_EXHAUSTED_COOLDOWN_MS)
    assertFalse(AdMobManager.canAttemptRetryLoad(0, 100_000L, 0L, hasNetwork = false))
    assertTrue(AdMobManager.canAttemptRetryLoad(0, 100_000L, 0L, hasNetwork = true))
    assertFalse(AdMobManager.canAttemptRetryLoad(3, 100_000L + 59_999L, 100_000L, hasNetwork = true))
    assertTrue(AdMobManager.canAttemptRetryLoad(3, 100_000L + 60_000L, 100_000L, hasNetwork = true))
    assertFalse(AdMobManager.isRewardedAdReady())
    assertFalse(AdMobManager.isInterstitialReadyFlow.value)
  }

  @Test
  fun adMobManager_bannerLoadsOnceWithoutRetrySpam() {
    AdMobManager.resetForTesting()
    assertEquals(com.example.ads.BannerAdState.LOADING, AdMobManager.bannerStateFlow.value)

    // Allowed only on the initial online load before any attempt has been made
    assertTrue(
      AdMobManager.canAttemptBannerLoad(
        isLoaded = false,
        isLoading = false,
        hasAttempted = false,
        hasNetwork = true
      )
    )

    // Blocked when offline, already loaded, already loading, or already attempted (no manual retry)
    assertFalse(AdMobManager.canAttemptBannerLoad(false, false, false, hasNetwork = false))
    assertFalse(AdMobManager.canAttemptBannerLoad(true, false, false, hasNetwork = true))
    assertFalse(AdMobManager.canAttemptBannerLoad(false, true, false, hasNetwork = true))
    assertFalse(AdMobManager.canAttemptBannerLoad(false, false, hasAttempted = true, hasNetwork = true))
  }

  @Test
  fun pdfSafety_detectsEncryptedPdfAndRejectsNonFiniteHighlightRects() {
    val encryptedTrailer = "%PDF-1.7\n1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R /Encrypt 4 0 R >>".toByteArray()
    val plainPdf = "%PDF-1.7\n1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R >>".toByteArray()
    assertTrue(com.example.pdf.text.PdfTextExtractor.isLikelyEncryptedPdfBytes(encryptedTrailer))
    assertFalse(com.example.pdf.text.PdfTextExtractor.isLikelyEncryptedPdfBytes(plainPdf))

    assertTrue(com.example.pdf.text.NormalizedTextRect(0.1f, 0.2f, 0.5f, 0.3f).isValid())
    assertFalse(com.example.pdf.text.NormalizedTextRect(Float.NaN, 0.2f, 0.5f, 0.3f).isValid())
    assertFalse(com.example.pdf.text.NormalizedTextRect(0.1f, 0.2f, Float.POSITIVE_INFINITY, 0.3f).isValid())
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

    // 120Hz double-tap zoom scrolling & fling speed: zoomed deltas are NOT divided by full 2.5x/4.0x scale
    val dragScrollAt2_5x = com.example.ui.components.PdfZoomMath.computeScrollRequestPx(
      leftoverPanDelta = -250f,
      currentScale = 2.5f,
      isFling = false
    )
    // Legacy would be 250 / 2.5 = 100f; new damped divisor (1 + 1.5 * 0.25 = 1.375) gives ~181.8f
    assertTrue(dragScrollAt2_5x > 170f)

    val flingScrollAt2_5x = com.example.ui.components.PdfZoomMath.computeScrollRequestPx(
      leftoverPanDelta = -250f,
      currentScale = 2.5f,
      isFling = true
    )
    // Fling damping 0.12 -> divisor 1.18 -> ~211.8f (over 2x faster than legacy 100f)
    assertTrue(flingScrollAt2_5x > dragScrollAt2_5x)
    assertEquals(100f, com.example.ui.components.PdfZoomMath.computeScrollRequestPx(-100f, 1.0f, false), 0.01f)

    // Fling velocity is boosted proportionally on zoomed pages and clamped to ±28,000 px/s
    val unzoomedVel = com.example.ui.components.PdfZoomMath.computeZoomFlingVelocity(4000f, 1.0f)
    val zoomedVel = com.example.ui.components.PdfZoomMath.computeZoomFlingVelocity(4000f, 2.5f)
    assertEquals(4000f, unzoomedVel, 0.01f)
    assertTrue(zoomedVel > 6500f)
    assertEquals(28_000f, com.example.ui.components.PdfZoomMath.computeZoomFlingVelocity(25_000f, 3.0f), 0.01f)
    assertEquals(-28_000f, com.example.ui.components.PdfZoomMath.computeZoomFlingVelocity(-25_000f, 3.0f), 0.01f)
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

    assertTrue(com.example.update.AppUpdateManager.isDirectApkUpdateEnabled())
    assertTrue(
      com.example.update.AppUpdateManager.formatUpdateErrorMessage(RuntimeException("offline"))
        .contains("internet connection", ignoreCase = true)
    )
    assertFalse(
      com.example.update.AppUpdateManager.formatUpdateErrorMessage(RuntimeException("offline"))
        .contains("Play Store", ignoreCase = true)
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

    // Simple unstructured plain-text format (bare version + bare https download link + release notes)
    val plainMultiLine = com.example.update.AppUpdateManager.parseDriveUpdateText(
      rawBody = """
        v1.2
        https://drive.google.com/file/d/NEW_APK_FILE_ID/view?usp=drivesdk
        - Faster document loading
        - Improved stability
      """.trimIndent()
    )
    assertNotNull(plainMultiLine)
    assertEquals("1.2", plainMultiLine!!.latestVersionName)
    assertEquals(
      "https://drive.google.com/file/d/NEW_APK_FILE_ID/view?usp=drivesdk",
      plainMultiLine.apkUrl
    )
    assertTrue(plainMultiLine.releaseNotes.contains("Faster document loading"))

    // Single-line version support without forcing Play Store fallback + HTML rejection
    val singleLineRelease = com.example.update.AppUpdateManager.parseDriveUpdateText(rawBody = "1.2.0")
    assertNotNull(singleLineRelease)
    assertEquals("1.2.0", singleLineRelease!!.latestVersionName)
    assertEquals("", singleLineRelease.apkUrl)
    assertNull(
      com.example.update.AppUpdateManager.parseDriveUpdateText("<!DOCTYPE html><html><body>Login</body></html>")
    )

    // Google Drive HTML confirm link extraction
    val confirmHtml = """
      <html><body>
      <a href="/uc?export=download&amp;confirm=t&amp;id=1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R">Download anyway</a>
      </body></html>
    """.trimIndent()
    assertEquals(
      "https://drive.google.com/uc?export=download&confirm=t&id=1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R",
      com.example.update.AppUpdateManager.extractGoogleDriveConfirmUrl(confirmHtml)
    )

    // Comma-separated + space-separated version & Apk url format with the configured APK link
    assertEquals(
      "13tNw6PJUWFdA48G6UTEYuj1YYwO1fmmn",
      com.example.update.AppUpdateManager.GOOGLE_DRIVE_APK_FILE_ID
    )
    assertEquals(
      "https://drive.google.com/file/d/13tNw6PJUWFdA48G6UTEYuj1YYwO1fmmn/view?usp=drivesdk",
      com.example.update.AppUpdateManager.GOOGLE_DRIVE_APK_SHARE_URL
    )
    val userDriveFileParsed = com.example.update.AppUpdateManager.parseDriveUpdateText(
      rawBody = """
        Version code=2, version name 1.1
        Apk url https://drive.google.com/file/d/13tNw6PJUWFdA48G6UTEYuj1YYwO1fmmn/view?usp=drivesdk
      """.trimIndent()
    )
    assertNotNull(userDriveFileParsed)
    assertEquals(2L, userDriveFileParsed!!.latestVersionCode)
    assertEquals("1.1", userDriveFileParsed.latestVersionName)
    assertEquals(
      "https://drive.google.com/file/d/13tNw6PJUWFdA48G6UTEYuj1YYwO1fmmn/view?usp=drivesdk",
      userDriveFileParsed.apkUrl
    )
    assertTrue(
      com.example.update.AppUpdateManager.isReleaseNewerThanCurrent(
        currentVersionCode = 1L,
        currentVersionName = "1.0",
        release = userDriveFileParsed
      )
    )

    // Metadata candidate URLs use ONLY the update file ID (including Google Doc export fallback), not the APK ID
    val candidateUrls = com.example.update.AppUpdateManager.buildUpdateMetadataCandidateUrls()
    assertTrue(candidateUrls.all { it.contains("1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R") })
    assertTrue(candidateUrls.none { it.contains("13tNw6PJUWFdA48G6UTEYuj1YYwO1fmmn") })
    assertTrue(
      candidateUrls.contains("https://docs.google.com/document/d/1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R/export?format=txt")
    )

    // Error diagnostics distinguish Drive permission/HTML issues from real network failures
    val accessMsg = com.example.update.AppUpdateManager.formatUpdateErrorMessage(
      com.example.update.AppUpdateManager.DriveAccessException(
        "Google Drive denied access (HTTP 403). Make sure the update file is shared as 'Anyone with the link'."
      )
    )
    assertTrue(accessMsg.contains("Anyone with the link"))
    assertFalse(accessMsg.contains("check your internet connection", ignoreCase = true))

    val htmlMsg = com.example.update.AppUpdateManager.formatUpdateErrorMessage(
      com.example.update.AppUpdateManager.DriveResponseException(
        "Google Drive returned a webpage preview instead of version text."
      )
    )
    assertTrue(htmlMsg.contains("webpage preview"))
    assertFalse(htmlMsg.contains("check your internet connection", ignoreCase = true))

    assertTrue(
      com.example.update.AppUpdateManager.formatUpdateErrorMessage(
        java.net.UnknownHostException("drive.google.com")
      ).contains("internet connection", ignoreCase = true)
    )

    // Form action + meta refresh + JSON downloadUrl confirm extraction & Google Sign-In detection
    val formConfirmHtml = """
      <html><body>
      <form id="download-form" action="https://drive.usercontent.google.com/download" method="get">
        <input type="hidden" name="id" value="13tNw6PJUWFdA48G6UTEYuj1YYwO1fmmn">
        <input type="hidden" name="export" value="download">
        <input type="hidden" name="confirm" value="t">
        <input type="hidden" name="uuid" value="abc-123">
      </form>
      </body></html>
    """.trimIndent()
    assertEquals(
      "https://drive.usercontent.google.com/download?id=13tNw6PJUWFdA48G6UTEYuj1YYwO1fmmn&export=download&confirm=t&uuid=abc-123",
      com.example.update.AppUpdateManager.extractGoogleDriveConfirmUrl(formConfirmHtml)
    )

    val jsonConfirmHtml = """
      <script>var cfg = {"downloadUrl":"https:\/\/drive.usercontent.google.com\/download?id=1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R\u0026confirm\u003dt"};</script>
    """.trimIndent()
    assertEquals(
      "https://drive.usercontent.google.com/download?id=1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R&confirm=t",
      com.example.update.AppUpdateManager.extractGoogleDriveConfirmUrl(jsonConfirmHtml)
    )

    assertTrue(
      com.example.update.AppUpdateManager.isGoogleSignInResponse(
        finalUrl = "https://accounts.google.com/v3/signin/identifier?continue=https://drive.google.com",
        htmlBody = "<html><title>Sign in - Google Accounts</title></html>"
      )
    )
    assertFalse(
      com.example.update.AppUpdateManager.isGoogleSignInResponse(
        finalUrl = "https://drive.usercontent.google.com/download?id=123",
        htmlBody = "versionCode=2\nversionName=1.1"
      )
    )

    // GitHub Releases latest API URL & error formatting
    assertEquals(
      "https://api.github.com/repos/gsoni015-tech/gajend-/releases/latest",
      com.example.update.AppUpdateManager.GITHUB_RELEASES_LATEST_API_URL
    )
    assertEquals(
      "https://github.com/gsoni015-tech/gajend-/releases/latest",
      com.example.update.AppUpdateManager.GITHUB_RELEASES_LATEST_WEB_URL
    )
    val githubMsg = com.example.update.AppUpdateManager.formatUpdateErrorMessage(
      com.example.update.AppUpdateManager.GithubApiException(
        "GitHub API rate limit reached. You can open the releases page in your browser."
      )
    )
    assertTrue(githubMsg.contains("GitHub"))
    assertFalse(githubMsg.contains("check your internet connection", ignoreCase = true))

    val formattedChangelog = com.example.update.AppUpdateManager.formatGithubChangelog(
      """
        ## What's Changed
        - **PDF Editor**: Smoother zoom and drag controls
        * Fixed [document lock](https://example.com) dialog
        **Full Changelog**: https://github.com/gsoni015-tech/gajend-/compare/v1.4...v1.5
      """.trimIndent()
    )
    assertTrue(formattedChangelog.contains("What's Changed"))
    assertTrue(formattedChangelog.contains("• PDF Editor: Smoother zoom and drag controls"))
    assertTrue(formattedChangelog.contains("• Fixed document lock dialog"))
    assertFalse(formattedChangelog.contains("**"))
    assertFalse(formattedChangelog.contains("Full Changelog"))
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
  fun documentSearchUtils_matchesHindiEnglishNfcAndDiacritics() {
    // Query length rules: any non-blank char (Hindi, English, digits) is searchable
    assertTrue(com.example.pdf.text.DocumentSearchUtils.isSearchableQuery("अ"))
    assertTrue(com.example.pdf.text.DocumentSearchUtils.isSearchableQuery("a"))
    assertTrue(com.example.pdf.text.DocumentSearchUtils.isSearchableQuery("1"))
    assertTrue(com.example.pdf.text.DocumentSearchUtils.isSearchableQuery("ab"))
    assertFalse(com.example.pdf.text.DocumentSearchUtils.isSearchableQuery("   "))

    // Hindi Devanagari + zero-width char tolerance + strict matra preservation
    assertTrue(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("भारत\u200B एक देश है", "भारत"))
    assertTrue(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("हिन्दी दस्तावेज़", "दस्तावेज़"))
    assertFalse(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("भारत देश", "भरत"))

    // Spaced-kerning & ligature NFKC & digit normalization
    assertTrue(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("भा र त सरकार", "भारत"))
    assertTrue(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("ﬁnal report", "final"))
    assertTrue(com.example.pdf.text.DocumentSearchUtils.containsMultilingual("२०२५ रिपोर्ट", "2025"))

    // Cross-font Kruti Dev -> Unicode Devanagari matching & conversion
    assertEquals("भारत", com.example.util.KrutiDevConverter.krutiDevToUnicode("Hkkjr"))
    assertEquals("दिनांक", com.example.util.KrutiDevConverter.krutiDevToUnicode("fnukad"))
    assertEquals("कार्य", com.example.util.KrutiDevConverter.krutiDevToUnicode("dk;Z"))
    assertTrue(
      com.example.pdf.text.DocumentSearchUtils.containsMultilingual(
        "Hkkjr ljdkj fnukad",
        "भारत",
        assumeKrutiDev = true
      )
    )
    assertTrue(
      com.example.pdf.text.DocumentSearchUtils.containsMultilingual(
        "lsok esa egksn; dk;kZy;",
        "कार्यालय"
      )
    )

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
  fun pdfTextExtractor_handlesInlineFontsInheritedParentResourcesAndKrutiSearch() {
    val pageStream = "BT /F1 12 Tf (Hkkjr ljdkj fnukad) Tj ET"
    val syntheticPdf = buildString {
      append("%PDF-1.4\n")
      append("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
      append("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 /Resources << /Font << /F1 << /Subtype /Type1 /BaseFont /KrutiDev010 >> >> >> >> endobj\n")
      append("3 0 obj << /Type /Page /Parent 2 0 R /Resources << /ProcSet [/PDF /Text] >> /Contents 4 0 R >> endobj\n")
      append("4 0 obj << /Length ${pageStream.length} >>\nstream\n$pageStream\nendstream\nendobj\n")
      append("%%EOF")
    }.toByteArray(Charsets.ISO_8859_1)

    val pages = com.example.pdf.text.PdfTextExtractor.extractAllTextFromBytes(syntheticPdf)
    assertEquals(1, pages.size)
    val krutiMatches = com.example.pdf.text.PdfTextExtractor.search(pages, "दिनांक", totalPages = 1)
    assertEquals(1, krutiMatches.size)
    assertTrue(krutiMatches.first().matchSnippet.contains("दिनांक"))
  }

  @Test
  fun pdfTextBoundsExtractor_returnsAccurateWordBoxesAndHandlesRotation() {
    val cmapContent = """
      begincmap
      beginbfchar
      <0001> <092D>
      <0002> <093E>
      <0003> <0930>
      <0004> <0924>
      endbfchar
      endcmap
    """.trimIndent()

    val page1Stream = """
      BT
      /F1 12 Tf
      1 0 0 1 50 700 Tm
      (Total invoice amount due) Tj
      1 0 0 1 50 120 Tm
      <0001000200030004> Tj
      ET
    """.trimIndent()

    val page2Stream = "BT /F1 12 Tf 1 0 0 1 100 650 Tm (TargetWord) Tj ET"

    val syntheticPdf = buildString {
      append("%PDF-1.4\n")
      append("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
      append("2 0 obj << /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 /MediaBox [0 0 600 800] >> endobj\n")
      append("3 0 obj << /Type /Page /Parent 2 0 R /Resources << /Font << /F1 7 0 R >> >> /Contents 5 0 R >> endobj\n")
      append("4 0 obj << /Type /Page /Parent 2 0 R /Rotate 90 /Resources << /Font << /F1 7 0 R >> >> /Contents 6 0 R >> endobj\n")
      append("5 0 obj << /Length ${page1Stream.length} >>\nstream\n$page1Stream\nendstream\nendobj\n")
      append("6 0 obj << /Length ${page2Stream.length} >>\nstream\n$page2Stream\nendstream\nendobj\n")
      append("7 0 obj << /Type /Font /Subtype /Type0 /ToUnicode 8 0 R >> endobj\n")
      append("8 0 obj << /Length ${cmapContent.length} >>\nstream\n$cmapContent\nendstream\nendobj\n")
      append("%%EOF")
    }.toByteArray(Charsets.ISO_8859_1)

    val (texts, layouts) = com.example.pdf.text.PdfTextExtractor.extractAllTextWithLayoutsFromBytes(syntheticPdf)
    assertEquals(2, texts.size)
    assertEquals(2, layouts.size)

    val invoiceMatch = com.example.pdf.text.PdfTextExtractor.searchWithBounds(texts, layouts, "invoice", 2)
    assertEquals(1, invoiceMatch.size)
    val invoiceRect = invoiceMatch.first().highlightRects.single()
    assertTrue("invoice box should be near top of page 1", invoiceRect.top in 0.05f..0.2f)
    assertTrue("invoice box should start right of line margin", invoiceRect.left > 0.1f)
    assertTrue("invoice box should be valid width", invoiceRect.width in 0.03f..0.2f)

    val fullLineMatch = com.example.pdf.text.PdfTextExtractor.searchWithBounds(texts, layouts, "Total invoice amount due", 2)
    val fullLineRect = fullLineMatch.first().highlightRects.single()
    assertTrue("word highlight box should be narrower than entire line", invoiceRect.width < fullLineRect.width)

    val hindiMatch = com.example.pdf.text.PdfTextExtractor.searchWithBounds(texts, layouts, "भारत", 2)
    assertEquals(1, hindiMatch.size)
    val hindiRect = hindiMatch.first().highlightRects.single()
    assertTrue("Hindi match near bottom should have larger top than invoice", hindiRect.top > invoiceRect.top + 0.5f)

    val rotatedMatch = com.example.pdf.text.PdfTextExtractor.searchWithBounds(texts, layouts, "TargetWord", 2)
    assertEquals(1, rotatedMatch.size)
    assertEquals(2, rotatedMatch.first().pageNumber)
    val rotatedRect = rotatedMatch.first().highlightRects.single()
    assertTrue("Rotate 90 moves top (y=650/800) to right side of page", rotatedRect.left > 0.7f)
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

  @Test
  fun documentLockUtils_requiresCurrentVerificationAndValidatesNewPin() {
    assertTrue(com.example.ui.components.DocumentLockUtils.isLockActive(true, "1234"))
    assertFalse(com.example.ui.components.DocumentLockUtils.isLockActive(false, "1234"))
    assertFalse(com.example.ui.components.DocumentLockUtils.isLockActive(true, ""))

    assertEquals(
      com.example.ui.components.DocumentLockUtils.CurrentPasswordError.EMPTY,
      com.example.ui.components.DocumentLockUtils.verifyCurrentPassword("", "1234")
    )
    assertEquals(
      com.example.ui.components.DocumentLockUtils.CurrentPasswordError.INCORRECT,
      com.example.ui.components.DocumentLockUtils.verifyCurrentPassword("9999", "1234")
    )
    assertNull(
      com.example.ui.components.DocumentLockUtils.verifyCurrentPassword("1234", "1234")
    )

    assertEquals(
      com.example.ui.components.DocumentLockUtils.NewPinError.TOO_SHORT,
      com.example.ui.components.DocumentLockUtils.validateNewPin("123", "123")
    )
    assertEquals(
      com.example.ui.components.DocumentLockUtils.NewPinError.NON_DIGIT,
      com.example.ui.components.DocumentLockUtils.validateNewPin("12ab", "12ab")
    )
    assertEquals(
      com.example.ui.components.DocumentLockUtils.NewPinError.MISMATCH,
      com.example.ui.components.DocumentLockUtils.validateNewPin("5678", "5679")
    )
    assertNull(
      com.example.ui.components.DocumentLockUtils.validateNewPin("5678", "5678")
    )
    assertNull(
      com.example.ui.components.DocumentLockUtils.validateNewPin("567890", "567890")
    )
  }

  @Test
  fun pdfDecryptHelper_classifiesErrorsProperly() {
    assertEquals(
      com.example.pdf.PdfDecryptResult.InvalidPassword,
      com.example.pdf.PdfDecryptHelper.classifyDecryptError(
        IllegalStateException("Cannot decrypt PDF, incorrect user password")
      )
    )
    val oomResult = com.example.pdf.PdfDecryptHelper.classifyDecryptError(OutOfMemoryError("heap full"))
    assertTrue(oomResult is com.example.pdf.PdfDecryptResult.Error)
    assertTrue((oomResult as com.example.pdf.PdfDecryptResult.Error).message.contains("memory", ignoreCase = true))

    val otherResult = com.example.pdf.PdfDecryptHelper.classifyDecryptError(java.io.IOException("Corrupt header"))
    assertTrue(otherResult is com.example.pdf.PdfDecryptResult.Error)
    assertEquals("Corrupt header", (otherResult as com.example.pdf.PdfDecryptResult.Error).message)
  }

  @Test
  fun pdfDecryptHelper_pdfBoxRoundTripsPasswordProtectedPdf() {
    val encryptedFile = java.io.File.createTempFile("enc_test_", ".pdf")
    val decryptedFile = java.io.File.createTempFile("dec_test_", ".pdf")
    try {
      com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage())
        val ap = com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission()
        val policy = com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy("owner99", "user123", ap)
        policy.encryptionKeyLength = 128
        doc.protect(policy)
        doc.save(encryptedFile)
      }

      var caughtWrongPw: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException? = null
      try {
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(
          encryptedFile,
          "wrongpw",
          com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()
        ).close()
      } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
        caughtWrongPw = e
      }
      assertNotNull("Wrong password must be rejected with InvalidPasswordException", caughtWrongPw)
      assertEquals(
        com.example.pdf.PdfDecryptResult.InvalidPassword,
        com.example.pdf.PdfDecryptHelper.classifyDecryptError(caughtWrongPw!!)
      )
      assertEquals(
        com.example.pdf.PdfDecryptResult.InvalidPassword,
        com.example.pdf.PdfDecryptHelper.classifyDecryptError(RuntimeException("Wrapped", caughtWrongPw))
      )

      com.tom_roush.pdfbox.pdmodel.PDDocument.load(
        encryptedFile,
        "user123",
        com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()
      ).use { doc ->
        assertTrue(doc.isEncrypted)
        doc.isAllSecurityToBeRemoved = true
        doc.save(decryptedFile)
      }

      com.tom_roush.pdfbox.pdmodel.PDDocument.load(decryptedFile).use { unlocked ->
        assertFalse(unlocked.isEncrypted)
        assertEquals(1, unlocked.numberOfPages)
      }
    } finally {
      encryptedFile.delete()
      decryptedFile.delete()
    }
  }

  @Test
  fun pdfPasswordHints_detectsOfficialIssuersAndAvoidsFalsePositives() {
    val aadhaarHints = com.example.pdf.PdfPasswordHints.detectHints(documentTitle = "EAadhaar_123456789012.pdf")
    assertTrue(aadhaarHints.isNotEmpty())
    assertEquals("aadhaar", aadhaarHints.first().id)
    assertTrue(aadhaarHints.first().formatSummary.contains("CAPITAL", ignoreCase = true))
    assertTrue(aadhaarHints.first().formatSummary.contains("YYYY", ignoreCase = true))

    val epanHints = com.example.pdf.PdfPasswordHints.detectHints(documentTitle = "e-PAN_card.pdf")
    assertTrue(epanHints.any { it.id == "epan" })

    val iciciHints = com.example.pdf.PdfPasswordHints.detectHints(documentTitle = "ICICI_Statement_Jan2026.pdf")
    assertEquals("icici_bank", iciciHints.first().id)
    assertTrue(iciciHints.first().formatSummary.contains("lowercase", ignoreCase = true))

    val hdfcCardHints = com.example.pdf.PdfPasswordHints.detectHints(documentTitle = "HDFC_Credit_Card_Bill.pdf")
    assertEquals("hdfc_card", hdfcCardHints.first().id)

    val sbiBankHints = com.example.pdf.PdfPasswordHints.detectHints(documentTitle = "SBI_Account_Statement.pdf")
    assertEquals("sbi_bank", sbiBankHints.first().id)

    val cdslHints = com.example.pdf.PdfPasswordHints.detectHints(documentTitle = "CDSL_eCAS_Oct.pdf")
    assertEquals("cdsl_cas", cdslHints.first().id)

    // Generic filenames must return empty matched list (common reference section remains available)
    assertTrue(com.example.pdf.PdfPasswordHints.detectHints(documentTitle = "document.pdf").isEmpty())
    assertTrue(com.example.pdf.PdfPasswordHints.detectHints(documentTitle = "panchayat_report.pdf").isEmpty())
    assertTrue(com.example.pdf.PdfPasswordHints.detectHints(documentTitle = "panel_notes.pdf").isEmpty())

    // Common reference list must always include Aadhaar, e-PAN, and major banks
    val commonIds = com.example.pdf.PdfPasswordHints.getCommonHints().map { it.id }.toSet()
    assertTrue(commonIds.contains("aadhaar"))
    assertTrue(commonIds.contains("epan"))
    assertTrue(commonIds.contains("sbi_bank"))
    assertTrue(commonIds.contains("hdfc_bank"))
    assertTrue(commonIds.contains("icici_bank"))
  }

  @Test
  fun pdfSplitRangeParser_parsesValidRangesAndRejectsInvalidInputs() {
    val valid = com.example.pdf.PdfSplitRangeParser.parse("1-3, 5, 8-10", totalPages = 12)
    assertTrue(valid is com.example.pdf.SplitRangeParseResult.Valid)
    val ok = valid as com.example.pdf.SplitRangeParseResult.Valid
    assertEquals(3, ok.groups.size)
    assertEquals(com.example.pdf.SplitRangeGroup(1, 3), ok.groups[0])
    assertEquals(com.example.pdf.SplitRangeGroup(5, 5), ok.groups[1])
    assertEquals(com.example.pdf.SplitRangeGroup(8, 10), ok.groups[2])
    assertEquals(listOf(1, 2, 3, 5, 8, 9, 10), ok.flattenedPages)
    assertEquals(7, ok.uniquePageCount)
    assertEquals("p1-3", ok.groups[0].label)
    assertEquals("p5", ok.groups[1].label)

    // Overlapping pages preserve order in flattenedPages while tracking unique count
    val overlap = com.example.pdf.PdfSplitRangeParser.parse("2-4; 3, 1", totalPages = 5)
    assertTrue(overlap is com.example.pdf.SplitRangeParseResult.Valid)
    val overlapOk = overlap as com.example.pdf.SplitRangeParseResult.Valid
    assertEquals(listOf(2, 3, 4, 3, 1), overlapOk.flattenedPages)
    assertEquals(4, overlapOk.uniquePageCount)

    // Error cases
    assertTrue(com.example.pdf.PdfSplitRangeParser.parse("", totalPages = 10) is com.example.pdf.SplitRangeParseResult.Error)
    assertTrue(com.example.pdf.PdfSplitRangeParser.parse("   ", totalPages = 10) is com.example.pdf.SplitRangeParseResult.Error)
    assertTrue(com.example.pdf.PdfSplitRangeParser.parse("1-5", totalPages = 0) is com.example.pdf.SplitRangeParseResult.Error)
    assertTrue(com.example.pdf.PdfSplitRangeParser.parse("0-3", totalPages = 10) is com.example.pdf.SplitRangeParseResult.Error)
    assertTrue(com.example.pdf.PdfSplitRangeParser.parse("1-11", totalPages = 10) is com.example.pdf.SplitRangeParseResult.Error)
    assertTrue(com.example.pdf.PdfSplitRangeParser.parse("12", totalPages = 10) is com.example.pdf.SplitRangeParseResult.Error)
    assertTrue(com.example.pdf.PdfSplitRangeParser.parse("7-3", totalPages = 10) is com.example.pdf.SplitRangeParseResult.Error)
    assertTrue(com.example.pdf.PdfSplitRangeParser.parse("1-abc", totalPages = 10) is com.example.pdf.SplitRangeParseResult.Error)
    assertTrue(com.example.pdf.PdfSplitRangeParser.parse("1-", totalPages = 10) is com.example.pdf.SplitRangeParseResult.Error)
  }

  @Test
  fun sortPreferences_parsesAppearanceModeSafely() {
    assertEquals(
      com.example.data.local.AppearanceMode.DARK,
      com.example.data.local.SortPreferences.parseAppearanceMode("DARK")
    )
    assertEquals(
      com.example.data.local.AppearanceMode.SYSTEM,
      com.example.data.local.SortPreferences.parseAppearanceMode("SYSTEM")
    )
    assertEquals(
      com.example.data.local.AppearanceMode.LIGHT,
      com.example.data.local.SortPreferences.parseAppearanceMode("LIGHT")
    )
    assertEquals(
      com.example.data.local.AppearanceMode.LIGHT,
      com.example.data.local.SortPreferences.parseAppearanceMode(null)
    )
    assertEquals(
      com.example.data.local.AppearanceMode.LIGHT,
      com.example.data.local.SortPreferences.parseAppearanceMode("UNKNOWN_MODE")
    )
  }

  @Test
  fun pdfTileMath_bucketsZoomAndOrdersVisibleTilesCenterOutward() {
    assertEquals(1, com.example.pdf.render.PdfTileMath.resolveZoomBucket(1.0f))
    assertEquals(1, com.example.pdf.render.PdfTileMath.resolveZoomBucket(1.4f))
    assertEquals(2, com.example.pdf.render.PdfTileMath.resolveZoomBucket(1.8f))
    assertEquals(3, com.example.pdf.render.PdfTileMath.resolveZoomBucket(2.8f))
    assertEquals(4, com.example.pdf.render.PdfTileMath.resolveZoomBucket(4.0f))
    assertEquals(6, com.example.pdf.render.PdfTileMath.resolveZoomBucket(5.5f))

    assertTrue(com.example.pdf.render.PdfTileMath.computeVisibleTiles(0, 1, 0.707f).isEmpty())

    val tiles = com.example.pdf.render.PdfTileMath.computeVisibleTiles(
      pageIndex = 2,
      zoomBucket = 4,
      aspectRatio = 1.0f,
      visibleLeft = 0.25f,
      visibleTop = 0.25f,
      visibleRight = 0.75f,
      visibleBottom = 0.75f
    )
    assertEquals(4, tiles.size)
    assertTrue(tiles.all { it.key.pageIndex == 2 && it.key.zoomBucket == 4 })
    val (bmpW, bmpH) = com.example.pdf.render.PdfTileMath.computeTileBitmapSize(595, 842, tiles.first(), 512)
    assertTrue(bmpW in 64..512 && bmpH in 64..512)
  }

  @Test
  fun pdfCoordinateMapper_transformsRotationsAndDetectsDevanagari() {
    val box = com.example.pdf.PdfCoordinateMapper.PdfBoxBounds(0f, 0f, 600f, 800f)

    // 0° top-left maps to (0, 800) in PDF bottom-left space
    val p0 = com.example.pdf.PdfCoordinateMapper.normalizedToPdfPoint(0f, 0f, box, 0)
    assertEquals(0f, p0.x, 0.01f)
    assertEquals(800f, p0.y, 0.01f)

    // 180° flips both axes
    val p180 = com.example.pdf.PdfCoordinateMapper.normalizedToPdfPoint(0.25f, 0.25f, box, 180)
    assertEquals(450f, p180.x, 0.01f)
    assertEquals(200f, p180.y, 0.01f)

    // Display size swaps width & height on 90° / 270°
    assertEquals(800f to 600f, com.example.pdf.PdfCoordinateMapper.displaySize(box, 90))
    assertEquals(600f to 800f, com.example.pdf.PdfCoordinateMapper.displaySize(box, 180))

    // Unicode / Devanagari detection
    assertFalse(com.example.pdf.PdfCoordinateMapper.requiresUnicodeFont("APPROVED 2026"))
    assertTrue(com.example.pdf.PdfCoordinateMapper.requiresUnicodeFont("स्वीकृत रिपोर्ट"))

    // ARGB to PDF RGB
    val rgb = com.example.pdf.PdfCoordinateMapper.argbToPdfRgb(0xFFFF0000L)
    assertEquals(1f, rgb[0], 0.01f)
    assertEquals(0f, rgb[1], 0.01f)
    assertEquals(0f, rgb[2], 0.01f)
  }

  @Test
  fun ftsSearchQueryBuilder_preservesDevanagariAndStripsOperators() {
    assertNull(com.example.data.local.DocumentFtsSearchRepository.buildFtsMatchQuery("   "))
    assertNull(com.example.data.local.DocumentFtsSearchRepository.buildFtsMatchQuery("\" * ( )"))
    assertEquals(
      "\"railway\"* \"ticket\"*",
      com.example.data.local.DocumentFtsSearchRepository.buildFtsMatchQuery("railway ticket")
    )
    assertEquals(
      "\"रिमांड\"* \"ड्यूटी\"*",
      com.example.data.local.DocumentFtsSearchRepository.buildFtsMatchQuery("रिमांड ड्यूटी!")
    )
  }

  @Test
  fun hindiTransliterator_matchesHinglishAgainstUnicodeHindiAndKrutiDev() {
    // 100% algorithmic matching — zero hardcoded dictionary, works for ANY Hindi word
    val cases = listOf(
      "हमारा परिवार बहुत बड़ा है" to listOf("parivar", "pariwar", "parivaar", "pari"),
      "इस विषय के संबंध में रिपोर्ट प्रस्तुत है" to listOf("sambandh", "sanbandh"),
      "अचल संपत्ति का विवरण संलग्न है" to listOf("sampatti", "sampati", "vivaran", "vivran"),
      "यह एक गंभीर समस्या है" to listOf("gambhir", "gambheer"),
      "उत्तराखंड राज्य का आदेश" to listOf("uttarakhand", "utarakhand", "aadesh", "adesh"),
      "न्यायालय में प्रार्थना पत्र प्रस्तुत किया" to listOf("prarthna", "prarthana", "nyayalay", "patra"),
      "भुगतान स्वीकृत किया गया" to listOf("bhugtan", "bhugtaan", "swikrit", "svikrit"),
      "विज्ञान की परीक्षा का परिणाम" to listOf("vigyan", "pariksha"),
      "दस्तावेज़ की जांच अच्छा कार्य है" to listOf("dastavej", "dastavez", "achha", "acha", "achcha"),
      "न्यायालय में प्रस्तुत परिवाद दिनांक 12/12/2026" to listOf("parivad", "pariwad", "dinank")
    )

    for ((sentence, queries) in cases) {
      for (q in queries) {
        val hit = com.example.pdf.text.HindiTransliterator.findRomanInDevanagari(sentence, q)
        assertNotNull("Expected '$q' to match inside '$sentence'", hit)
        val (idx, len) = com.example.pdf.text.DocumentSearchUtils.indexOfMultilingual(sentence, q)
        assertTrue("DocumentSearchUtils should match '$q' inside '$sentence'", idx >= 0 && len > 0)
      }
    }

    // Cross-font Kruti Dev matching via Roman-Hindi query
    val krutiLine = "Hkkjr ljdkj fnukad dk;kZy; vkns'k"
    for (q in listOf("bharat", "dinank", "karyalay", "aadesh")) {
      assertTrue(
        "Expected Kruti Dev match for '$q'",
        com.example.pdf.text.DocumentSearchUtils.containsMultilingual(krutiLine, q, assumeKrutiDev = true)
      )
    }

    // Algorithmic Devanagari hint badge works for arbitrary words (no fixed map)
    assertEquals("परिवार", com.example.pdf.text.HindiTransliterator.suggestDevanagariDisplay("parivar"))
    assertEquals("सरकार", com.example.pdf.text.HindiTransliterator.suggestDevanagariDisplay("sarkar"))
    assertEquals("भारत", com.example.pdf.text.HindiTransliterator.suggestDevanagariDisplay("bhaarat"))
    assertEquals("संबंध", com.example.pdf.text.HindiTransliterator.suggestDevanagariDisplay("sambandh"))
    assertNull(com.example.pdf.text.HindiTransliterator.suggestDevanagariDisplay("परिवार"))
  }

  @Test
  fun englishFirstSearch_andMangalLoanwords_workWithoutFalseKrutiDev() {
    // 1. Normal English PDFs with URLs, slashes, math symbols, or accents must NOT be treated as Kruti Dev
    val englishDoc = "Invoice for café & résumé: https://example.com/a/b and/or 50 m² ± 2% (a=b); total due."
    assertFalse(KrutiDevConverter.isLikelyKrutiDev(englishDoc))
    val engMatches = com.example.pdf.text.PdfTextExtractor.search(
      pageTextMap = mapOf(0 to englishDoc),
      query = "invoice",
      totalPages = 1
    )
    assertEquals(1, engMatches.size)
    assertEquals(com.example.pdf.text.SearchMatchKind.EXACT, engMatches.first().matchKind)
    assertTrue(engMatches.first().matchSnippet.contains("Invoice", ignoreCase = true))

    // 2. Reverse Kruti Dev must NOT fire on plain English letters against Mangal Unicode Hindi text
    val mangalText = "हमारा कार्यालय खुला है"
    assertNull(com.example.pdf.text.DocumentSearchUtils.findMultilingual(mangalText, "k"))
    assertNull(com.example.pdf.text.DocumentSearchUtils.findMultilingual(mangalText, "s"))
    assertNull(com.example.pdf.text.DocumentSearchUtils.findMultilingual(mangalText, "a"))
    assertNull(com.example.pdf.text.DocumentSearchUtils.findMultilingual(mangalText, "in"))

    // 3. Exact English matches must rank BEFORE cross-script Unicode Hindi (Mangal) matches
    val rankedMatches = com.example.pdf.text.PdfTextExtractor.search(
      pageTextMap = mapOf(
        0 to "यह रिपोर्ट प्रस्तुत की गई है",
        1 to "Monthly report summary attached"
      ),
      query = "report",
      totalPages = 2
    )
    assertEquals(2, rankedMatches.size)
    assertEquals(2, rankedMatches[0].pageNumber)
    assertEquals(com.example.pdf.text.SearchMatchKind.EXACT, rankedMatches[0].matchKind)
    assertEquals(1, rankedMatches[1].pageNumber)
    assertEquals(com.example.pdf.text.SearchMatchKind.HINDI_UNICODE, rankedMatches[1].matchKind)
    assertEquals("रिपोर्ट", rankedMatches[1].matchedText)

    // 4. English words written in Mangal / Unicode Hindi match cleanly when searched in English
    val loanwordCases = listOf(
      "वार्षिक रिपोर्ट संलग्न है" to "report",
      "पुलिस स्टेशन में सूचना" to "police",
      "मुख्य ऑफिस खुला है" to "office",
      "अंतिम नोटिस जारी किया" to "notice",
      "मोबाइल नंबर लिखें" to "number",
      "नया ऑर्डर पारित हुआ" to "order",
      "यह लेटर देखें" to "letter",
      "सेक्शन 420 के अंतर्गत" to "section",
      "इस केस की सुनवाई" to "case",
      "अंतिम डेट तय हुई" to "date",
      "आवेदक का नेम दर्ज है" to "name",
      "पेज संख्या 3" to "page",
      "यह फाइल बंद है" to "file",
      "बिजली बिल जमा करें" to "bill",
      "हाई कोर्ट का निर्णय" to "court",
      "बैंक खाता संख्या" to "bank",
      "ऑनलाइन आवेदन करें" to "online",
      "इस फॉर्म को भरें" to "form",
      "डॉक्टर की रिपोर्ट" to "doctor"
    )
    for ((hindiLine, engQuery) in loanwordCases) {
      val hit = com.example.pdf.text.DocumentSearchUtils.findMultilingual(hindiLine, engQuery)
      assertNotNull("Expected '$engQuery' to match Mangal Hindi '$hindiLine'", hit)
      assertEquals(com.example.pdf.text.SearchMatchKind.HINDI_UNICODE, hit!!.kind)
    }

    // 5. Negative checks: unrelated words must NOT falsely match
    assertNull(com.example.pdf.text.DocumentSearchUtils.findMultilingual("हमारा परिवार बड़ा है", "parivad"))
    assertNull(com.example.pdf.text.DocumentSearchUtils.findMultilingual("राशि कोट में है", "cat"))
    assertNull(com.example.pdf.text.DocumentSearchUtils.findMultilingual("इस विषय में एक नया नियम", "an"))
  }

  @Test
  fun pdfAnnotationOverlay_invertsCoordinatesAcrossAllRotations() {
    val box = com.example.pdf.PdfCoordinateMapper.PdfBoxBounds(
      lowerLeftX = 20f,
      lowerLeftY = 40f,
      width = 600f,
      height = 800f
    )
    for (rot in listOf(0, 90, 180, 270)) {
      val srcX = 0.25f
      val srcY = 0.72f
      val pdfPt = com.example.pdf.PdfCoordinateMapper.normalizedToPdfPoint(srcX, srcY, box, rot)
      val normBack = com.example.pdf.render.PdfAnnotationOverlay.pdfPointToNormalized(pdfPt.x, pdfPt.y, box, rot)
      assertEquals("rot=$rot normX", srcX, normBack.x, 0.001f)
      assertEquals("rot=$rot normY", srcY, normBack.y, 0.001f)
    }

    // Color conversions: Gray, RGB, CMYK
    assertEquals(0xFF000000L, com.example.pdf.render.PdfAnnotationOverlay.pdfColorArrayToArgb(floatArrayOf(0f)))
    assertEquals(0xFFFFFFFFL, com.example.pdf.render.PdfAnnotationOverlay.pdfColorArrayToArgb(floatArrayOf(1f)))
    assertEquals(0xFFFF0000L, com.example.pdf.render.PdfAnnotationOverlay.pdfColorArrayToArgb(floatArrayOf(1f, 0f, 0f)))
    assertEquals(0xFF00FFFFL, com.example.pdf.render.PdfAnnotationOverlay.pdfColorArrayToArgb(floatArrayOf(1f, 0f, 0f, 0f)))
  }

  @Test
  fun excelVisualParser_resolvesAnchorsColorsShapesAndCharts() {
    // 1. Relative zip target resolution & cell range parsing
    assertEquals(
      "xl/media/image1.png",
      com.example.reader.ExcelVisualParser.resolveZipTarget("xl/drawings/drawing1.xml", "../media/image1.png")
    )
    assertEquals(
      "xl/charts/chart2.xml",
      com.example.reader.ExcelVisualParser.resolveZipTarget("xl/drawings/drawing1.xml", "/xl/charts/chart2.xml")
    )
    val merged = com.example.reader.ExcelVisualParser.parseCellRangeRef("B2:D5")!!
    assertEquals(1, merged.startRow)
    assertEquals(1, merged.startCol)
    assertEquals(4, merged.endRow)
    assertEquals(3, merged.endCol)

    // 2. Color tinting
    val lightened = com.example.reader.ExcelVisualParser.applyColorTint(0xFF000000L, 0.5)
    assertEquals(0xFF808080L, lightened)
    val darkened = com.example.reader.ExcelVisualParser.applyColorTint(0xFFFFFFFFL, -0.5)
    assertEquals(0xFF808080L, darkened)

    // 3. Anchor bounds resolution using real column widths & row heights
    val visuals = com.example.reader.ExcelSheetVisuals(
      columnWidthsDp = mapOf(0 to 50f, 1 to 100f, 2 to 80f),
      rowHeightsDp = mapOf(0 to 20f, 1 to 40f, 2 to 30f),
      defaultColWidthDp = 90f,
      defaultRowHeightDp = 25f
    )
    val bounds = com.example.reader.ExcelVisualParser.resolveAnchorBoundsDp(
      anchor = com.example.reader.ExcelDrawingAnchor(
        fromCol = 1,
        fromColOffEmu = 95250L, // +10dp
        fromRow = 1,
        fromRowOffEmu = 0L,
        toCol = 3,
        toColOffEmu = 0L,
        toRow = 3,
        toRowOffEmu = 0L
      ),
      visuals = visuals
    )
    assertEquals(60f, bounds.leftDp, 0.1f)
    assertEquals(20f, bounds.topDp, 0.1f)
    assertEquals(170f, bounds.widthDp, 0.1f)
    assertEquals(70f, bounds.heightDp, 0.1f)

    // 4. Synthetic drawing XML (image + grouped AutoShape textbox + chart reference)
    val drawingXml = """
      <xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"
                xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart">
        <xdr:twoCellAnchor>
          <xdr:from><xdr:col>0</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>1</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>
          <xdr:to><xdr:col>2</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>5</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>
          <xdr:pic>
            <xdr:nvPicPr><xdr:cNvPr id="1" name="Logo"/></xdr:nvPicPr>
            <xdr:blipFill><a:blip r:embed="rId1"/></xdr:blipFill>
            <xdr:spPr/>
          </xdr:pic>
        </xdr:twoCellAnchor>
        <xdr:oneCellAnchor>
          <xdr:from><xdr:col>3</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>0</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>
          <xdr:ext cx="952500" cy="476250"/>
          <xdr:grpSp>
            <xdr:sp>
              <xdr:spPr>
                <a:prstGeom prst="roundRect"/>
                <a:solidFill><a:srgbClr val="FF5500"/></a:solidFill>
              </xdr:spPr>
              <xdr:txBody>
                <a:p><a:r><a:rPr b="1"/><a:t>Approved</a:t></a:r></a:p>
              </xdr:txBody>
            </xdr:sp>
          </xdr:grpSp>
        </xdr:oneCellAnchor>
        <xdr:twoCellAnchor>
          <xdr:from><xdr:col>0</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>6</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>
          <xdr:to><xdr:col>5</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>16</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>
          <xdr:graphicFrame>
            <a:graphic><a:graphicData><c:chart r:id="rId2"/></a:graphicData></a:graphic>
          </xdr:graphicFrame>
        </xdr:twoCellAnchor>
      </xdr:wsDr>
    """.trimIndent()

    val chartXml = """
      <c:chartSpace xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
        <c:chart>
          <c:title><c:tx><c:rich><a:p><a:r><a:t>Sales</a:t></a:r></a:p></c:rich></c:tx></c:title>
          <c:plotArea>
            <c:barChart>
              <c:barDir val="col"/>
              <c:ser>
                <c:tx><c:strRef><c:strCache><c:pt idx="0"><c:v>2026</c:v></c:pt></c:strCache></c:strRef></c:tx>
                <c:cat><c:strRef><c:strCache><c:pt idx="0"><c:v>Jan</c:v></c:pt><c:pt idx="1"><c:v>Feb</c:v></c:pt></c:strCache></c:strRef></c:cat>
                <c:val><c:numRef><c:numCache><c:pt idx="0"><c:v>10</c:v></c:pt><c:pt idx="1"><c:v>25</c:v></c:pt></c:numCache></c:numRef></c:val>
              </c:ser>
            </c:barChart>
          </c:plotArea>
        </c:chart>
      </c:chartSpace>
    """.trimIndent()

    val fakePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
    val parsedItems = com.example.reader.ExcelVisualParser.parseDrawingXml(
      inputStream = drawingXml.byteInputStream(),
      drawingRels = mapOf("rId1" to "xl/media/image1.png", "rId2" to "xl/charts/chart1.xml"),
      themeColors = com.example.reader.ExcelVisualParser.DEFAULT_THEME_COLORS,
      loadZipBytes = { path ->
        when (path) {
          "xl/media/image1.png" -> fakePng
          "xl/charts/chart1.xml" -> chartXml.toByteArray()
          else -> null
        }
      }
    )

    assertEquals(3, parsedItems.size)
    val img = parsedItems[0] as com.example.reader.ExcelDrawingItem.ImageDrawing
    assertEquals("Logo", img.name)
    assertEquals(4, img.imageBytes.size)

    val shape = parsedItems[1] as com.example.reader.ExcelDrawingItem.ShapeDrawing
    assertEquals("roundRect", shape.presetGeom)
    assertEquals("Approved", shape.text)
    assertTrue(shape.isBold)
    assertEquals(0xFFFF5500L, shape.fillArgb)

    val chart = parsedItems[2] as com.example.reader.ExcelDrawingItem.ChartDrawing
    assertEquals(com.example.reader.ExcelChartType.COLUMN, chart.chartType)
    assertEquals("Sales", chart.title)
    assertEquals(listOf("Jan", "Feb"), chart.series.first().categories)
    assertEquals(listOf(10.0, 25.0), chart.series.first().values)
  }

  @Test
  fun wordVisualParser_parsesImagesShapesTablesAndRichRuns() {
    val docXml = """
      <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                  xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
                  xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                  xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"
                  xmlns:wps="http://schemas.microsoft.com/office/word/2010/wordprocessingShape"
                  xmlns:v="urn:schemas-microsoft-com:vml"
                  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
        <w:body>
          <w:p>
            <w:pPr><w:jc w:val="center"/><w:pBdr><w:bottom w:val="single" w:color="334155"/></w:pBdr></w:pPr>
            <w:r>
              <w:rPr><w:b/><w:u w:val="single"/><w:strike/><w:color w:val="DC2626"/><w:highlight w:val="yellow"/><w:sz w:val="32"/></w:rPr>
              <w:t>Notice</w:t>
            </w:r>
          </w:p>
          <w:p>
            <w:r>
              <w:drawing>
                <wp:inline>
                  <wp:extent cx="1905000" cy="952500"/>
                  <a:graphic><a:graphicData>
                    <pic:pic>
                      <pic:nvPicPr><pic:cNvPr id="1" name="Signature"/></pic:nvPicPr>
                      <pic:blipFill><a:blip r:embed="rId1"/></pic:blipFill>
                    </pic:pic>
                  </a:graphicData></a:graphic>
                </wp:inline>
              </w:drawing>
            </w:r>
          </w:p>
          <w:p>
            <w:r>
              <w:drawing>
                <wp:anchor>
                  <wp:extent cx="1428750" cy="476250"/>
                  <a:graphic><a:graphicData>
                    <wps:wsp>
                      <wps:spPr>
                        <a:prstGeom prst="roundRect"/>
                        <a:solidFill><a:srgbClr val="DBEAFE"/></a:solidFill>
                      </wps:spPr>
                      <wps:txbx>
                        <w:txbxContent><w:p><w:r><w:t>Official Seal</w:t></w:r></w:p></w:txbxContent>
                      </wps:txbx>
                    </wps:wsp>
                  </a:graphicData></a:graphic>
                </wp:anchor>
              </w:drawing>
            </w:r>
          </w:p>
          <w:p>
            <w:r>
              <w:pict>
                <v:shape style="width:120pt;height:60pt">
                  <v:imagedata r:id="rId2"/>
                </v:shape>
              </w:pict>
            </w:r>
          </w:p>
          <w:tbl>
            <w:tblGrid><w:gridCol w:w="3000"/><w:gridCol w:w="3000"/></w:tblGrid>
            <w:tr>
              <w:trPr><w:tblHeader/></w:trPr>
              <w:tc>
                <w:tcPr><w:gridSpan w:val="2"/><w:shd w:fill="E2E8F0"/></w:tcPr>
                <w:p><w:r><w:t>Merged Header</w:t></w:r></w:p>
              </w:tc>
            </w:tr>
            <w:tr>
              <w:tc><w:p><w:r><w:t>A</w:t></w:r></w:p></w:tc>
              <w:tc><w:p><w:r><w:t>B</w:t></w:r></w:p></w:tc>
            </w:tr>
          </w:tbl>
          <w:p><w:r><w:br w:type="page"/></w:r></w:p>
        </w:body>
      </w:document>
    """.trimIndent()

    val fakeImg1 = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
    val fakeImg2 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    val paras = com.example.reader.WordVisualParser.parseWordPart(
      inputStream = docXml.byteInputStream(),
      partRels = mapOf("rId1" to "word/media/sig.png", "rId2" to "word/media/vml.jpg"),
      styleInfo = com.example.reader.DocxRichStyleInfo(),
      themeColors = com.example.reader.ExcelVisualParser.DEFAULT_THEME_COLORS,
      loadZipBytes = { path ->
        when (path) {
          "word/media/sig.png" -> fakeImg1
          "word/media/vml.jpg" -> fakeImg2
          else -> null
        }
      }
    )

    assertEquals(6, paras.size)

    // 1. Formatted paragraph
    val p0 = paras[0]
    assertEquals("Notice", p0.text)
    assertEquals(com.example.reader.WordAlign.CENTER, p0.align)
    assertEquals(0xFF334155L, p0.borderBottomArgb)
    val r0 = p0.runs.single()
    assertTrue(r0.isBold)
    assertTrue(r0.isUnderline)
    assertTrue(r0.isStrike)
    assertEquals(0xFFDC2626L, r0.textColorArgb)
    assertEquals(0xFFFEF08AL, r0.highlightArgb)
    assertEquals(16f, r0.fontSizePt)

    // 2. DrawingML image
    val imgBlock = paras[1].mediaElements.single() as com.example.reader.WordMediaElement.ImageBlock
    assertEquals("Signature", imgBlock.name)
    assertEquals(200f, imgBlock.widthDp!!, 0.5f)
    assertEquals(100f, imgBlock.heightDp!!, 0.5f)
    assertEquals(4, imgBlock.imageBytes.size)

    // 3. AutoShape textbox
    val shapeBlock = paras[2].mediaElements.single() as com.example.reader.WordMediaElement.ShapeBlock
    assertEquals("roundRect", shapeBlock.shape.presetGeom)
    assertEquals("Official Seal", shapeBlock.shape.text)
    assertEquals(0xFFDBEAFEL, shapeBlock.shape.fillArgb)

    // 4. Legacy VML image
    val vmlImg = paras[3].mediaElements.single() as com.example.reader.WordMediaElement.ImageBlock
    assertEquals("word/media/vml.jpg", vmlImg.mediaPath)
    assertEquals(160f, vmlImg.widthDp!!, 1f)
    assertEquals(80f, vmlImg.heightDp!!, 1f)

    // 5. Table with merged header & shading
    val tbl = paras[4].mediaElements.single() as com.example.reader.WordMediaElement.TableBlock
    assertEquals(2, tbl.rows.size)
    assertTrue(tbl.rows[0].isHeader)
    assertEquals(2, tbl.rows[0].cells.single().gridSpan)
    assertEquals(0xFFE2E8F0L, tbl.rows[0].cells.single().bgArgb)
    assertTrue(paras[4].text.contains("Merged Header"))

    // 6. Page break
    assertTrue(paras[5].isPageBreak)
    assertEquals(com.example.reader.WordMediaElement.PageBreakBlock, paras[5].mediaElements.single())
  }

  @Test
  fun pdfToWord_docxXmlBuilder_sanitizesAndRoundTripsThroughWordVisualParser() {
    val sanitized = com.example.pdf.word.DocxXmlBuilder.sanitizeXmlText("A & B < C > \"D\" 'E'\u0000\u0007\u001F")
    assertEquals("A &amp; B &lt; C &gt; &quot;D&quot; &apos;E&apos;", sanitized)

    val fakePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    val spec = com.example.pdf.word.DocxDocumentSpec(
      title = "Annual Report & Summary",
      elements = listOf(
        com.example.pdf.word.DocxBodyElement.Paragraph(
          runs = listOf(
            com.example.pdf.word.DocxRunSpec(
              text = "Narayani Report — परिवाद सारांश",
              isBold = true,
              fontSizePt = 18f,
              fontName = "Mangal",
              colorRgbHex = "1D4ED8"
            )
          ),
          align = com.example.pdf.word.DocxAlign.CENTER,
          styleId = "Heading1"
        ),
        com.example.pdf.word.DocxBodyElement.Paragraph(
          runs = listOf(
            com.example.pdf.word.DocxRunSpec(
              text = "Key Details & Values",
              isItalic = true,
              isUnderline = true,
              isStrike = true,
              fontSizePt = 12f,
              colorRgbHex = "DC2626",
              highlightName = "yellow"
            )
          )
        ),
        com.example.pdf.word.DocxBodyElement.Table(
          rows = listOf(
            com.example.pdf.word.DocxTableRowSpec(
              isHeader = true,
              cells = listOf(
                com.example.pdf.word.DocxTableCellSpec(
                  paragraphs = listOf(com.example.pdf.word.DocxBodyElement.Paragraph(listOf(com.example.pdf.word.DocxRunSpec("Item", isBold = true)))),
                  bgRgbHex = "EFF6FF"
                ),
                com.example.pdf.word.DocxTableCellSpec(
                  paragraphs = listOf(com.example.pdf.word.DocxBodyElement.Paragraph(listOf(com.example.pdf.word.DocxRunSpec("Amount", isBold = true)))),
                  bgRgbHex = "EFF6FF"
                )
              )
            ),
            com.example.pdf.word.DocxTableRowSpec(
              cells = listOf(
                com.example.pdf.word.DocxTableCellSpec(
                  paragraphs = listOf(com.example.pdf.word.DocxBodyElement.Paragraph(listOf(com.example.pdf.word.DocxRunSpec("Printing"))))
                ),
                com.example.pdf.word.DocxTableCellSpec(
                  paragraphs = listOf(com.example.pdf.word.DocxBodyElement.Paragraph(listOf(com.example.pdf.word.DocxRunSpec("₹500"))))
                )
              )
            )
          ),
          colWidthsTwips = listOf(4200, 4200)
        ),
        com.example.pdf.word.DocxBodyElement.Image(
          mediaBytes = fakePng,
          extension = "png",
          widthPt = 180f,
          heightPt = 90f,
          align = com.example.pdf.word.DocxAlign.CENTER,
          name = "Flowchart"
        ),
        com.example.pdf.word.DocxBodyElement.PageBreak
      ),
      includePageFooter = true
    )

    val zipBytes = com.example.pdf.word.DocxXmlBuilder.buildDocxBytes(spec)
    val entries = linkedMapOf<String, ByteArray>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes()
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }

    assertTrue(entries.containsKey("[Content_Types].xml"))
    assertTrue(entries.containsKey("_rels/.rels"))
    assertTrue(entries.containsKey("word/document.xml"))
    assertTrue(entries.containsKey("word/_rels/document.xml.rels"))
    assertTrue(entries.containsKey("word/styles.xml"))
    assertTrue(entries.containsKey("word/settings.xml"))
    assertTrue(entries.containsKey("word/footer1.xml"))
    assertTrue(entries.containsKey("word/media/image1.png"))

    val relsText = String(entries["word/_rels/document.xml.rels"]!!, Charsets.UTF_8)
    val imgRelMatch = Regex("""Id="(rId\d+)"[^>]*Target="(media/image1\.png)"""").find(relsText)
    assertNotNull(imgRelMatch)
    val partRels = mapOf(imgRelMatch!!.groupValues[1] to "word/${imgRelMatch.groupValues[2]}")

    val styleInfo = com.example.reader.WordVisualParser.parseDocxRichStyles(
      java.io.ByteArrayInputStream(entries["word/styles.xml"]!!)
    )
    val paras = com.example.reader.WordVisualParser.parseWordPart(
      inputStream = java.io.ByteArrayInputStream(entries["word/document.xml"]!!),
      partRels = partRels,
      styleInfo = styleInfo,
      themeColors = com.example.reader.ExcelVisualParser.DEFAULT_THEME_COLORS,
      loadZipBytes = { path -> entries[path] }
    )

    assertTrue(paras.size >= 5)
    assertTrue(paras[0].isHeading)
    assertEquals(com.example.reader.WordAlign.CENTER, paras[0].align)
    assertTrue(paras[0].text.contains("परिवाद"))

    val styledRun = paras[1].runs.first()
    assertTrue(styledRun.isItalic)
    assertTrue(styledRun.isUnderline)
    assertTrue(styledRun.isStrike)
    assertEquals(0xFFDC2626L, styledRun.textColorArgb)
    assertEquals(0xFFFEF08AL, styledRun.highlightArgb)

    val parsedTable = paras[2].mediaElements.single() as com.example.reader.WordMediaElement.TableBlock
    assertEquals(2, parsedTable.rows.size)
    assertTrue(parsedTable.rows[0].isHeader)
    assertTrue(paras[2].text.contains("Printing"))
    assertTrue(paras[2].text.contains("₹500"))

    val parsedImg = paras[3].mediaElements.single() as com.example.reader.WordMediaElement.ImageBlock
    assertEquals("Flowchart", parsedImg.name)
    assertEquals(fakePng.size, parsedImg.imageBytes.size)

    assertTrue(paras[4].isPageBreak)
  }

  @Test
  fun pdfToWord_layoutAnalyzer_detectsHeadingAlignmentTablesAndKrutiDev() {
    val chunks = listOf(
      // Centered big title
      com.example.pdf.word.PdfExtractedChunk("OFFICE NOTICE", x = 220f, y = 40f, width = 160f, height = 20f, fontSizePt = 19f, isBold = true),
      // Normal body paragraph lines
      com.example.pdf.word.PdfExtractedChunk("Subject:", x = 40f, y = 90f, width = 45f, height = 11f, fontSizePt = 11f, isBold = true),
      com.example.pdf.word.PdfExtractedChunk("Quarterly", x = 90f, y = 90f, width = 48f, height = 11f, fontSizePt = 11f),
      com.example.pdf.word.PdfExtractedChunk("Summary", x = 142f, y = 90f, width = 46f, height = 11f, fontSizePt = 11f),
      // Multi-column table (3 rows, 3 aligned columns)
      com.example.pdf.word.PdfExtractedChunk("Name", x = 40f, y = 140f, width = 40f, height = 11f, fontSizePt = 11f, isBold = true),
      com.example.pdf.word.PdfExtractedChunk("Dept", x = 220f, y = 140f, width = 40f, height = 11f, fontSizePt = 11f, isBold = true),
      com.example.pdf.word.PdfExtractedChunk("Score", x = 400f, y = 140f, width = 40f, height = 11f, fontSizePt = 11f, isBold = true),

      com.example.pdf.word.PdfExtractedChunk("Amit", x = 40f, y = 160f, width = 35f, height = 11f, fontSizePt = 11f),
      com.example.pdf.word.PdfExtractedChunk("Admin", x = 220f, y = 160f, width = 38f, height = 11f, fontSizePt = 11f),
      com.example.pdf.word.PdfExtractedChunk("95", x = 400f, y = 160f, width = 20f, height = 11f, fontSizePt = 11f),

      com.example.pdf.word.PdfExtractedChunk("Riya", x = 40f, y = 180f, width = 35f, height = 11f, fontSizePt = 11f),
      com.example.pdf.word.PdfExtractedChunk("Sales", x = 220f, y = 180f, width = 38f, height = 11f, fontSizePt = 11f),
      com.example.pdf.word.PdfExtractedChunk("89", x = 400f, y = 180f, width = 20f, height = 11f, fontSizePt = 11f)
    )

    val analyzed = com.example.pdf.word.PdfWordLayoutAnalyzer.analyzePageChunks(
      chunks = chunks,
      pageWidthPt = 595f,
      convertKrutiDevToUnicode = true,
      detectTables = true
    )

    assertTrue(analyzed.hasSubstantialText)
    assertEquals(1, analyzed.tablesDetected)
    val headingPara = analyzed.elements.first() as com.example.pdf.word.DocxBodyElement.Paragraph
    assertEquals("Heading1", headingPara.styleId)
    assertEquals(com.example.pdf.word.DocxAlign.CENTER, headingPara.align)

    val table = analyzed.elements.filterIsInstance<com.example.pdf.word.DocxBodyElement.Table>().single()
    assertEquals(3, table.rows.size)
    assertEquals(3, table.colWidthsTwips.size)
    assertTrue(table.rows[0].isHeader)

    // Kruti Dev font-hint conversion produces Unicode Devanagari
    val converted = com.example.pdf.word.PdfWordLayoutAnalyzer.maybeConvertKrutiDev("dk;kZy;", "Kruti Dev 010", true)
    assertTrue(converted.any { it in '\u0900'..'\u097F' })
  }

  @Test
  fun pdfToWord_analyticsAndOptions_defaultsValid() {
    assertEquals("pdf_to_word", com.example.analytics.AppAnalytics.normalizeToolName("pdf_to_word"))
    assertEquals("pdf_to_word", com.example.analytics.AppAnalytics.normalizeToolName("convert_to_word"))
    val opts = com.example.pdf.word.PdfToWordOptions()
    assertEquals(com.example.pdf.word.PdfToWordMode.EDITABLE_HYBRID, opts.mode)
    assertTrue(opts.includeImagesAndDiagrams)
    assertTrue(opts.detectTables)
    assertTrue(opts.ocrFallbackForScannedPages)
    assertTrue(opts.convertKrutiDevToUnicode)
  }

  @Test
  fun pdfToWord_reflowMergesWrappedLinesAndInterleavesInlineImages() {
    val fakeImg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
    val chunks = listOf(
      // Line 1 of a wrapped body paragraph (fills right side, does not end sentence)
      com.example.pdf.word.PdfExtractedChunk("This is the first line of a flowing Word paragraph that wraps naturally", x = 40f, y = 40f, width = 480f, height = 11f, fontSizePt = 11f),
      // Line 2 directly beneath with tight leading -> must merge into SAME <w:p>
      com.example.pdf.word.PdfExtractedChunk("onto the second line seamlessly when edited.", x = 40f, y = 55f, width = 260f, height = 11f, fontSizePt = 11f),
      // Bullet list item after image
      com.example.pdf.word.PdfExtractedChunk("•", x = 40f, y = 210f, width = 8f, height = 11f, fontSizePt = 11f),
      com.example.pdf.word.PdfExtractedChunk("First key point", x = 54f, y = 210f, width = 95f, height = 11f, fontSizePt = 11f),
      // Underlined & linked text line
      com.example.pdf.word.PdfExtractedChunk("Visit Portal", x = 40f, y = 236f, width = 76f, height = 11f, fontSizePt = 11f, colorRgbHex = "1D4ED8")
    )
    val lines = listOf(
      // Underline directly below "Visit Portal"
      com.example.pdf.word.PdfGraphicLine(x1 = 40f, y1 = 248f, x2 = 116f, y2 = 248f, strokeRgbHex = "1D4ED8", lineWidthPt = 0.75f)
    )
    val images = listOf(
      com.example.pdf.word.PdfPositionedImage(
        mediaBytes = fakeImg,
        extension = "jpg",
        widthPx = 300,
        heightPx = 120,
        x = 120f,
        y = 82f,
        widthPt = 240f,
        heightPt = 96f,
        name = "Inline_Logo"
      )
    )
    val links = listOf(
      com.example.pdf.word.PdfLinkRect(x = 38f, y = 234f, width = 82f, height = 15f, url = "https://example.org")
    )

    val analyzed = com.example.pdf.word.PdfWordLayoutAnalyzer.analyzePageChunks(
      chunks = chunks,
      pageWidthPt = 595f,
      pageHeightPt = 842f,
      printableWidthPt = 527f,
      graphicLines = lines,
      positionedImages = images,
      linkRects = links
    )

    // Expected order: [Merged Paragraph, Inline Image, Bullet Paragraph, Hyperlink Paragraph]
    assertEquals(4, analyzed.elements.size)
    assertEquals(1, analyzed.imagesPlaced)

    val mergedPara = analyzed.elements[0] as com.example.pdf.word.DocxBodyElement.Paragraph
    val mergedText = mergedPara.runs.joinToString("") { it.text }
    assertTrue(mergedText.contains("wraps naturally onto the second line"))

    val inlineImg = analyzed.elements[1] as com.example.pdf.word.DocxBodyElement.Image
    assertEquals("Inline_Logo", inlineImg.name)

    val bulletPara = analyzed.elements[2] as com.example.pdf.word.DocxBodyElement.Paragraph
    assertEquals(com.example.pdf.word.DocxListType.BULLET, bulletPara.listType)
    assertFalse(bulletPara.runs.joinToString("") { it.text }.startsWith("•"))

    val linkPara = analyzed.elements[3] as com.example.pdf.word.DocxBodyElement.Paragraph
    assertTrue(linkPara.runs.first().isUnderline)
    assertEquals("https://example.org", linkPara.runs.first().hyperlinkUrl)
  }

  @Test
  fun pdfToWord_gridlineTableDetector_handlesEmptyCellsShadingAndBorders() {
    val gridLines = listOf(
      // Horizontal gridlines (3 rows -> 4 lines)
      com.example.pdf.word.PdfGraphicLine(40f, 100f, 440f, 100f, "334155", 0.75f),
      com.example.pdf.word.PdfGraphicLine(40f, 128f, 440f, 128f, "334155", 0.75f),
      com.example.pdf.word.PdfGraphicLine(40f, 156f, 440f, 156f, "334155", 0.75f),
      com.example.pdf.word.PdfGraphicLine(40f, 184f, 440f, 184f, "334155", 0.75f),
      // Vertical gridlines (3 cols -> 4 lines)
      com.example.pdf.word.PdfGraphicLine(40f, 100f, 40f, 184f, "334155", 0.75f),
      com.example.pdf.word.PdfGraphicLine(180f, 100f, 180f, 184f, "334155", 0.75f),
      com.example.pdf.word.PdfGraphicLine(310f, 100f, 310f, 184f, "334155", 0.75f),
      com.example.pdf.word.PdfGraphicLine(440f, 100f, 440f, 184f, "334155", 0.75f)
    )
    val headerFill = listOf(
      com.example.pdf.word.PdfGraphicRect(40f, 100f, 400f, 28f, "DBEAFE")
    )
    val chunks = listOf(
      com.example.pdf.word.PdfExtractedChunk("Item", 50f, 108f, 32f, 11f, fontSizePt = 11f, isBold = true),
      com.example.pdf.word.PdfExtractedChunk("Note", 190f, 108f, 32f, 11f, fontSizePt = 11f, isBold = true),
      com.example.pdf.word.PdfExtractedChunk("Total", 320f, 108f, 36f, 11f, fontSizePt = 11f, isBold = true),
      // Row 1 has intentionally EMPTY middle cell ("Note")
      com.example.pdf.word.PdfExtractedChunk("Paper", 50f, 136f, 40f, 11f, fontSizePt = 11f),
      com.example.pdf.word.PdfExtractedChunk("250", 350f, 136f, 25f, 11f, fontSizePt = 11f),
      // Row 2
      com.example.pdf.word.PdfExtractedChunk("Ink", 50f, 164f, 24f, 11f, fontSizePt = 11f),
      com.example.pdf.word.PdfExtractedChunk("Refill", 190f, 164f, 34f, 11f, fontSizePt = 11f),
      com.example.pdf.word.PdfExtractedChunk("400", 350f, 164f, 25f, 11f, fontSizePt = 11f)
    )

    val analyzed = com.example.pdf.word.PdfWordLayoutAnalyzer.analyzePageChunks(
      chunks = chunks,
      pageWidthPt = 595f,
      pageHeightPt = 842f,
      printableWidthPt = 527f,
      graphicRects = headerFill,
      graphicLines = gridLines,
      detectTables = true
    )

    assertEquals(1, analyzed.tablesDetected)
    val table = analyzed.elements.filterIsInstance<com.example.pdf.word.DocxBodyElement.Table>().single()
    assertEquals(3, table.rows.size)
    assertEquals(3, table.colWidthsTwips.size)
    assertEquals("DBEAFE", table.rows[0].cells[0].bgRgbHex)
    // Middle cell in row 1 must stay EMPTY, and "250" must stay in column 2!
    assertTrue(table.rows[1].cells[1].paragraphs.first().runs.isEmpty())
    assertEquals("250", table.rows[1].cells[2].paragraphs.first().runs.joinToString("") { it.text }.trim())
    assertEquals(com.example.pdf.word.DocxAlign.RIGHT, table.rows[1].cells[2].paragraphs.first().align)
    assertNotNull(table.rows[1].cells[0].borders?.top)
  }

  @Test
  fun pdfToWord_fullOoxmlPackage_includesNumberingThemeFontTableLinksAndListsRoundTrip() {
    val spec = com.example.pdf.word.DocxDocumentSpec(
      title = "Full OOXML Test",
      elements = listOf(
        com.example.pdf.word.DocxBodyElement.Paragraph(
          runs = listOf(com.example.pdf.word.DocxRunSpec("Bullet One")),
          listType = com.example.pdf.word.DocxListType.BULLET,
          listLevel = 0,
          indentLeftTwips = 540,
          firstLineIndentTwips = -270
        ),
        com.example.pdf.word.DocxBodyElement.Paragraph(
          runs = listOf(com.example.pdf.word.DocxRunSpec("Step One")),
          listType = com.example.pdf.word.DocxListType.NUMBERED,
          listLevel = 0,
          indentLeftTwips = 540,
          firstLineIndentTwips = -270
        ),
        com.example.pdf.word.DocxBodyElement.Paragraph(
          runs = listOf(
            com.example.pdf.word.DocxRunSpec(
              text = "Open Website",
              hyperlinkUrl = "https://example.com/docs"
            )
          )
        ),
        com.example.pdf.word.DocxBodyElement.SectionBreak(
          nextSection = com.example.pdf.word.DocxPageSectionSpec(widthPt = 841.89f, heightPt = 595.28f)
        ),
        com.example.pdf.word.DocxBodyElement.Paragraph(
          runs = listOf(com.example.pdf.word.DocxRunSpec("Landscape Page"))
        )
      ),
      headerText = "Official Header"
    )

    val zipBytes = com.example.pdf.word.DocxXmlBuilder.buildDocxBytes(spec)
    val entries = linkedMapOf<String, ByteArray>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes()
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }

    assertTrue(entries.containsKey("word/numbering.xml"))
    assertTrue(entries.containsKey("word/fontTable.xml"))
    assertTrue(entries.containsKey("word/webSettings.xml"))
    assertTrue(entries.containsKey("word/theme/theme1.xml"))
    assertTrue(entries.containsKey("word/header1.xml"))
    assertTrue(entries.containsKey("docProps/app.xml"))

    val docXml = String(entries["word/document.xml"]!!, Charsets.UTF_8)
    assertTrue(docXml.contains("w:orient=\"landscape\""))
    assertTrue(docXml.contains("<w:hyperlink"))

    val relsXml = String(entries["word/_rels/document.xml.rels"]!!, Charsets.UTF_8)
    assertTrue(relsXml.contains("Target=\"https://example.com/docs\" TargetMode=\"External\""))

    val styleInfo = com.example.reader.WordVisualParser.parseDocxRichStyles(
      java.io.ByteArrayInputStream(entries["word/styles.xml"]!!)
    )
    val paras = com.example.reader.WordVisualParser.parseWordPart(
      inputStream = java.io.ByteArrayInputStream(entries["word/document.xml"]!!),
      partRels = emptyMap(),
      styleInfo = styleInfo,
      themeColors = com.example.reader.ExcelVisualParser.DEFAULT_THEME_COLORS,
      loadZipBytes = { path -> entries[path] }
    )

    assertEquals("• ", paras[0].listPrefix)
    assertTrue(paras[0].text.startsWith("• Bullet One"))
    assertEquals("1. ", paras[1].listPrefix)
    assertTrue(paras[1].text.startsWith("1. Step One"))
    assertTrue(paras[2].runs.first().isUnderline)
    assertEquals(0xFF1D4ED8L, paras[2].runs.first().textColorArgb)
  }
}
