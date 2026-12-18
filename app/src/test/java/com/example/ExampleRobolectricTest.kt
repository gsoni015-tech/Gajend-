package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import com.example.ui.screens.autoRevealCategoryOnTouch
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PdfDatabase
import com.example.data.local.PdfEntity
import com.example.data.repository.PdfRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Narayani PDF Reader", appName)
  }

  @Test
  fun `repository deduplicates content uri, storage import, and open uri`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dao = PdfDatabase.getInstance(context).pdfDao()
    val repo = PdfRepository(context)

    val externalDir = File(context.cacheDir, "FakeDownload").apply { mkdirs() }
    val externalFile = File(externalDir, "TestReport.pdf").apply { writeBytes(ByteArray(2048) { 1 }) }
    val privateDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
    val privateCopy = File(privateDir, "TestReport.pdf").apply { writeBytes(ByteArray(2048) { 1 }) }

    // Seed duplicate entries (real path + content:// + NarayaniDocuments Storage copy)
    dao.insertPdfs(
      listOf(
        PdfEntity(
          path = externalFile.canonicalPath,
          title = "TestReport.pdf",
          uriString = "content://media/external/file/999",
          sizeBytes = externalFile.length(),
          lastModifiedTimestamp = externalFile.lastModified(),
          isFavorite = false,
          folderName = "FakeDownload"
        ),
        PdfEntity(
          path = "content://media/external/file/999",
          title = "TestReport.pdf",
          uriString = "content://media/external/file/999",
          sizeBytes = externalFile.length(),
          lastModifiedTimestamp = externalFile.lastModified(),
          isFavorite = true,
          folderName = "Storage"
        ),
        PdfEntity(
          path = privateCopy.canonicalPath,
          title = "TestReport.pdf",
          uriString = Uri.fromFile(privateCopy).toString(),
          sizeBytes = privateCopy.length(),
          lastModifiedTimestamp = privateCopy.lastModified(),
          folderName = "Storage"
        )
      )
    )

    repo.autoFetchDeviceDocuments()

    val afterScan = dao.getAllPdfsList().filter { it.title == "TestReport.pdf" }
    assertEquals(1, afterScan.size)
    assertEquals(externalFile.canonicalPath, afterScan.first().path)
    assertEquals(true, afterScan.first().isFavorite)

    // Opening the same file via Uri must reuse the existing entry without adding a duplicate
    val opened = repo.importPdfFromUri(Uri.fromFile(externalFile))
    assertNotNull(opened)
    val afterOpen = dao.getAllPdfsList().filter { it.title == "TestReport.pdf" }
    assertEquals(1, afterOpen.size)
    assertEquals(externalFile.canonicalPath, afterOpen.first().path)
  }

  @Test
  fun `repository batch deletePdfs removes selected files and preserves others`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dao = PdfDatabase.getInstance(context).pdfDao()
    val repo = PdfRepository(context)

    val dir = File(context.cacheDir, "MultiDeleteTest").apply { mkdirs() }
    val file1 = File(dir, "DeleteOne.pdf").apply { writeBytes(ByteArray(512) { 1 }) }
    val file2 = File(dir, "DeleteTwo.pdf").apply { writeBytes(ByteArray(512) { 2 }) }
    val file3 = File(dir, "KeepThree.pdf").apply { writeBytes(ByteArray(512) { 3 }) }

    dao.insertPdfs(
      listOf(
        PdfEntity(
          path = file1.canonicalPath,
          title = file1.name,
          uriString = Uri.fromFile(file1).toString(),
          sizeBytes = file1.length(),
          lastModifiedTimestamp = file1.lastModified(),
          folderName = "MultiDeleteTest"
        ),
        PdfEntity(
          path = file2.canonicalPath,
          title = file2.name,
          uriString = Uri.fromFile(file2).toString(),
          sizeBytes = file2.length(),
          lastModifiedTimestamp = file2.lastModified(),
          folderName = "MultiDeleteTest"
        ),
        PdfEntity(
          path = file3.canonicalPath,
          title = file3.name,
          uriString = Uri.fromFile(file3).toString(),
          sizeBytes = file3.length(),
          lastModifiedTimestamp = file3.lastModified(),
          folderName = "MultiDeleteTest"
        )
      )
    )

    repo.deletePdfs(listOf(file1.canonicalPath, file2.canonicalPath))

    assertEquals(false, file1.exists())
    assertEquals(false, file2.exists())
    assertEquals(true, file3.exists())
    val remaining = dao.getAllPdfsList().map { it.path }
    assertEquals(false, file1.canonicalPath in remaining)
    assertEquals(false, file2.canonicalPath in remaining)
    assertEquals(true, file3.canonicalPath in remaining)
  }

  @Test
  fun `sortPreferences persists selected sort mode across reads`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = com.example.data.local.SortPreferences(context)

    prefs.saveSortMode(com.example.ui.viewmodel.SortMode.SIZE_ASC)
    val loadedSizeAsc = prefs.sortModeFlow.first()
    assertEquals(com.example.ui.viewmodel.SortMode.SIZE_ASC, loadedSizeAsc)

    prefs.saveSortMode(com.example.ui.viewmodel.SortMode.NAME_DESC)
    val loadedNameDesc = prefs.sortModeFlow.first()
    assertEquals(com.example.ui.viewmodel.SortMode.NAME_DESC, loadedNameDesc)

    assertEquals(
      com.example.ui.viewmodel.SortMode.DATE_DESC,
      com.example.data.local.SortPreferences.parseSortMode("INVALID_VALUE")
    )
  }

  @get:org.junit.Rule
  val composeTestRule = androidx.compose.ui.test.junit4.createComposeRule()

  @Test
  fun `adMobBannerView renders visible reserved banner slot`() {
    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ads.AdMobBannerView()
      }
    }
    composeTestRule.waitForIdle()
    val container = composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("banner_ad_container"),
      useUnmergedTree = true
    )
    val bounds = container.fetchSemanticsNode().boundsInRoot
    assertEquals(true, bounds.height > 0f)
    assertEquals(true, bounds.width > 0f)

    val placeholder = composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("banner_ad_placeholder"),
      useUnmergedTree = true
    )
    val placeholderBounds = placeholder.fetchSemanticsNode().boundsInRoot
    assertEquals(true, placeholderBounds.height > 0f)
    assertEquals(true, placeholderBounds.width > 0f)
  }

  @Test
  fun `repository removeFromRecent and clearRecentHistory keep files intact`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dao = PdfDatabase.getInstance(context).pdfDao()
    val repo = PdfRepository(context)

    val dir = File(context.cacheDir, "RecentHistoryTest").apply { mkdirs() }
    val pdfA = File(dir, "RecentA.pdf").apply { writeBytes(ByteArray(256) { 1 }) }
    val pdfB = File(dir, "RecentB.pdf").apply { writeBytes(ByteArray(256) { 2 }) }

    dao.insertPdfs(
      listOf(
        PdfEntity(
          path = pdfA.canonicalPath,
          title = pdfA.name,
          uriString = Uri.fromFile(pdfA).toString(),
          sizeBytes = pdfA.length(),
          lastModifiedTimestamp = pdfA.lastModified(),
          lastOpenedTimestamp = 20_000L,
          folderName = "RecentHistoryTest"
        ),
        PdfEntity(
          path = pdfB.canonicalPath,
          title = pdfB.name,
          uriString = Uri.fromFile(pdfB).toString(),
          sizeBytes = pdfB.length(),
          lastModifiedTimestamp = pdfB.lastModified(),
          lastOpenedTimestamp = 30_000L,
          folderName = "RecentHistoryTest"
        )
      )
    )

    val initialRecent = repo.recentPdfs.first().map { it.title }
    assertEquals(listOf("RecentB.pdf", "RecentA.pdf"), initialRecent)

    repo.removeFromRecent(pdfA.canonicalPath)
    val afterRemoveOne = repo.recentPdfs.first().map { it.title }
    assertEquals(listOf("RecentB.pdf"), afterRemoveOne)
    assertEquals(true, pdfA.exists())

    repo.clearRecentHistory()
    val afterClearAll = repo.recentPdfs.first()
    assertEquals(0, afterClearAll.size)
    assertEquals(true, pdfB.exists())
  }

  @Test
  fun `mainBottomNavigationBar displays Recent Files tab and triggers selection`() {
    var currentTab = MainNavTab.FILES
    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        MainBottomNavigationBar(
          selectedNavTab = currentTab,
          onSelectTab = { currentTab = it }
        )
      }
    }
    composeTestRule.waitForIdle()

    val recentTabNode = composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("nav_tab_recent"),
      useUnmergedTree = true
    )
    val recentBounds = recentTabNode.fetchSemanticsNode().boundsInRoot
    assertEquals(true, recentBounds.width > 0f)
    assertEquals(true, recentBounds.height >= 48f)

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("nav_tab_recent")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(MainNavTab.RECENT, currentTab)
  }

  @Test
  fun `recentFilesScreenContent shows empty state and populated PDF list`() {
    var browseClicked = false
    val recentItems = androidx.compose.runtime.mutableStateListOf<PdfEntity>()
    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ui.screens.RecentFilesScreenContent(
          recentFiles = recentItems,
          totalRecentCount = recentItems.size,
          searchQuery = "",
          filterMode = com.example.ui.viewmodel.RecentFilterMode.ALL,
          onSearchQueryChange = {},
          onFilterModeChange = {},
          onOpenDocument = {},
          onNavigateToDocuments = { browseClicked = true },
          onToggleFavorite = {},
          onRemoveFromRecent = {},
          onClearRecentHistory = {},
          onRenameDocument = { _, _ -> },
          onDeleteDocument = {},
          onSetPin = { _, _ -> },
          onShareDocument = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("recent_empty_state"),
      useUnmergedTree = true
    ).fetchSemanticsNode()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("recent_browse_documents_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, browseClicked)

    recentItems.add(
      PdfEntity(
        path = "/storage/emulated/0/Download/Quarterly_Report.pdf",
        title = "Quarterly_Report.pdf",
        uriString = "file:///storage/emulated/0/Download/Quarterly_Report.pdf",
        sizeBytes = 1024L * 120L,
        lastModifiedTimestamp = System.currentTimeMillis() - 60_000L,
        lastOpenedTimestamp = System.currentTimeMillis() - 5_000L,
        folderName = "Download"
      )
    )
    composeTestRule.waitForIdle()

    val cardBounds = composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("recent_document_card_Quarterly_Report.pdf"),
      useUnmergedTree = true
    ).fetchSemanticsNode().boundsInRoot
    assertEquals(true, cardBounds.height > 0f)
  }

  @Test
  fun `pdfFastCacheManager warms cache file and evicts automatically on delete`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.data.cache.PdfFastCacheManager.clearAllCache(context)

    val dir = File(context.cacheDir, "CacheWarmTest").apply { mkdirs() }
    val samplePdf = File(dir, "FastOpenSample.pdf").apply {
      writeBytes(ByteArray(1024) { 7 })
    }
    val entity = PdfEntity(
      path = samplePdf.canonicalPath,
      title = samplePdf.name,
      uriString = Uri.fromFile(samplePdf).toString(),
      sizeBytes = samplePdf.length(),
      lastModifiedTimestamp = samplePdf.lastModified(),
      folderName = "CacheWarmTest"
    )

    val warmedFile = com.example.data.cache.PdfFastCacheManager.getOrWarmFastFile(context, entity)
    assertNotNull(warmedFile)
    assertEquals(true, warmedFile!!.exists())
    assertEquals(true, warmedFile.absolutePath.contains("fast_pdf_cache"))
    assertEquals(1024L, warmedFile.length())

    val fastResolved = com.example.data.cache.PdfFastCacheManager.getFastReadableFileIfPresent(context, entity)
    assertEquals(warmedFile.canonicalPath, fastResolved?.canonicalPath)
    assertEquals(1, com.example.data.cache.PdfFastCacheManager.cacheStats.value.fileCount)

    com.example.data.cache.PdfFastCacheManager.evictByEntity(context, entity)
    assertEquals(false, warmedFile.exists())
    assertEquals(0, com.example.data.cache.PdfFastCacheManager.cacheStats.value.fileCount)
  }

  @Test
  fun `external gallery deletion prunes Room DB and evicts fast cache`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dao = PdfDatabase.getInstance(context).pdfDao()
    val repo = PdfRepository(context)
    com.example.data.cache.PdfFastCacheManager.clearAllCache(context)

    val docsDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
    val pdfFile = File(docsDir, "GalleryDeletedDoc.pdf").apply {
      writeBytes(ByteArray(2048) { 9 })
    }
    val entity = repo.addCreatedPdf(pdfFile, "Created")
    val cachedFile = com.example.data.cache.PdfFastCacheManager.getOrWarmFastFile(context, entity)
    assertNotNull(cachedFile)
    assertEquals(true, cachedFile!!.exists())

    // Simulate external deletion from device Gallery / File Manager
    assertEquals(true, pdfFile.delete())

    repo.autoFetchDeviceDocuments()

    val remaining = dao.getAllPdfsList().map { it.path }
    assertEquals(false, entity.path in remaining)
    assertEquals(false, cachedFile.exists())
  }

  @Test
  fun `mainBottomNavigationBar displays Documents Recent and Tools tabs`() {
    var currentTab = MainNavTab.FILES
    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        MainBottomNavigationBar(
          selectedNavTab = currentTab,
          onSelectTab = { currentTab = it }
        )
      }
    }
    composeTestRule.waitForIdle()

    val toolsTabNode = composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("nav_tab_tools"),
      useUnmergedTree = true
    )
    val toolsBounds = toolsTabNode.fetchSemanticsNode().boundsInRoot
    assertEquals(true, toolsBounds.width > 0f)
    assertEquals(true, toolsBounds.height >= 48f)

    toolsTabNode.performClick()
    composeTestRule.waitForIdle()
    assertEquals(MainNavTab.TOOLS, currentTab)
  }

  @Test
  fun `smoothZoomableBox prevents zoom out below 100 percent and scrolls LazyColumn forward and backward when zoomed in`() {
    lateinit var listState: androidx.compose.foundation.lazy.LazyListState
    var observedScale = 1.0f

    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        listState = androidx.compose.foundation.lazy.rememberLazyListState()
        com.example.ui.components.SmoothZoomableBox(
          modifier = androidx.compose.ui.Modifier.fillMaxSize(),
          onScrollVerticalDelta = { rawDeltaPx ->
            listState.dispatchRawDelta(rawDeltaPx)
          }
        ) { currentScale ->
          observedScale = currentScale
          androidx.compose.foundation.lazy.LazyColumn(
            state = listState,
            modifier = androidx.compose.ui.Modifier.fillMaxSize()
          ) {
            items(15) { pageIndex ->
              androidx.compose.foundation.layout.Box(
                modifier = androidx.compose.ui.Modifier
                  .fillMaxWidth()
                  .height(120.dp)
                  .testTag("test_pdf_page_$pageIndex")
              ) {
                androidx.compose.material3.Text("Page ${pageIndex + 1}")
              }
            }
          }
        }
      }
    }
    composeTestRule.waitForIdle()
    assertEquals(0, listState.firstVisibleItemIndex)

    val container = composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("pdf_zoomable_container"),
      useUnmergedTree = true
    )

    // 1. Pinch inward should bounce back and never rest below 1.0x (100%)
    container.performTouchInput {
      pinch(
        start0 = center + androidx.compose.ui.geometry.Offset(-180f, 0f),
        end0 = center + androidx.compose.ui.geometry.Offset(-40f, 0f),
        start1 = center + androidx.compose.ui.geometry.Offset(180f, 0f),
        end1 = center + androidx.compose.ui.geometry.Offset(40f, 0f)
      )
    }
    composeTestRule.waitForIdle()
    assertEquals(true, observedScale >= 1.0f)

    // 2. Double tap to zoom in (2.5x) -> Reset badge appears
    container.performTouchInput {
      doubleClick(center)
    }
    composeTestRule.waitForIdle()
    assertEquals(true, observedScale > 2.0f)
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("pdf_reset_zoom_badge"),
      useUnmergedTree = true
    ).fetchSemanticsNode()

    // 3. While zoomed in, dragging UP must scroll LazyColumn FORWARD to later pages
    repeat(4) {
      container.performTouchInput {
        swipeUp(startY = bottom - 80f, endY = top + 80f, durationMillis = 150)
      }
      composeTestRule.waitForIdle()
    }
    val forwardIndex = listState.firstVisibleItemIndex
    assertEquals(true, forwardIndex >= 2)

    // 4. While still zoomed in, dragging DOWN must scroll LazyColumn BACKWARD to earlier pages
    repeat(6) {
      container.performTouchInput {
        swipeDown(startY = top + 80f, endY = bottom - 80f, durationMillis = 150)
      }
      composeTestRule.waitForIdle()
    }
    assertEquals(true, listState.firstVisibleItemIndex < forwardIndex)

    // 5. Tapping Reset badge returns scale cleanly to 1.0f
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("pdf_reset_zoom_badge")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(1.0f, observedScale, 0.02f)
  }

  @Test
  fun `appUpdateToolsCard and appUpdateDialog render update prompt and trigger actions`() {
    val sampleRelease = com.example.update.AppReleaseConfig(
      latestVersionCode = 2L,
      latestVersionName = "1.1",
      apkUrl = "https://example.com/narayani-v1.1.apk",
      releaseNotes = "Better zoom and fast cache",
      forceUpdate = false
    )
    val updateState = com.example.update.UpdateCheckState.UpdateAvailable(
      release = sampleRelease,
      currentVersionCode = 1L,
      currentVersionName = "1.0"
    )
    var checkTriggered = false
    var downloadTriggered = false
    var dismissed = false

    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        androidx.compose.foundation.layout.Column {
          com.example.ui.components.AppUpdateToolsCard(
            state = com.example.update.UpdateCheckState.UpToDate(1L, "1.0"),
            onCheckUpdate = { checkTriggered = true },
            onUpdateNow = {}
          )
          com.example.ui.components.AppUpdateDialog(
            state = updateState,
            visible = true,
            onStartDownload = { downloadTriggered = true },
            onInstallApk = {},
            onOpenInstallPermission = {},
            onOpenInBrowser = {},
            onDismiss = { dismissed = true }
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("tools_app_update_card"),
      useUnmergedTree = true
    ).fetchSemanticsNode()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("app_update_dialog"),
      useUnmergedTree = true
    ).fetchSemanticsNode()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("app_update_now_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, downloadTriggered)

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("app_update_later_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, dismissed)

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("tools_check_update_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, checkTriggered)
  }

  @Test
  fun `appUpdateToolsCard error state triggers retry and fallback link actions and parses rest release json`() {
    val restJson = """
      {
        "name": "projects/demo/databases/db/documents/app_config/latest_release",
        "fields": {
          "latestVersionCode": { "integerValue": "5" },
          "latestVersionName": { "stringValue": "1.5" },
          "apkUrl": { "stringValue": "https://example.com/narayani-v1.5.apk" },
          "releaseNotes": { "stringValue": "Faster PDF updates" },
          "forceUpdate": { "booleanValue": true }
        }
      }
    """.trimIndent()
    val parsedRest = com.example.update.AppUpdateManager.parseFirestoreRestReleaseJson(restJson)
    assertNotNull(parsedRest)
    assertEquals(5L, parsedRest!!.latestVersionCode)
    assertEquals("1.5", parsedRest.latestVersionName)
    assertEquals(true, parsedRest.forceUpdate)

    var retryClicked = false
    var fallbackUrlOpened: String? = null

    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ui.components.AppUpdateToolsCard(
          state = com.example.update.UpdateCheckState.Error(
            message = "Unable to reach update server.",
            fallbackApkUrl = "https://drive.google.com/file/d/sample/view"
          ),
          onCheckUpdate = { retryClicked = true },
          onUpdateNow = {},
          onOpenFallbackUrl = { fallbackUrlOpened = it }
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("tools_check_update_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, retryClicked)

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("tools_fallback_url_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals("https://drive.google.com/file/d/sample/view", fallbackUrlOpened)
  }

  @Test
  fun `notificationsToolsCard and notificationRationaleDialog trigger permission action`() {
    var allowClicked = false
    var enableClicked = false

    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        androidx.compose.foundation.layout.Column {
          com.example.ui.components.NotificationsToolsCard(
            uiState = com.example.notifications.NotificationUiState(
              notificationsEnabled = false,
              shouldShowSystemSettingsHint = false,
              hasAskedPermission = false,
              updatesTopicEnabled = true,
              tipsTopicEnabled = false
            ),
            onRequestOrOpenSettings = { enableClicked = true }
          )
          com.example.ui.components.NotificationRationaleDialog(
            visible = true,
            onAllow = { allowClicked = true },
            onDismiss = {}
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("notification_rationale_allow_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, allowClicked)

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("tools_notification_enable_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, enableClicked)
  }

  @Test
  fun `fileListScreen category bar auto-hides when idle and re-appears on touch`() {
    val selectedTabState = androidx.compose.runtime.mutableStateOf(
      com.example.ui.viewmodel.FileListTab.ALL
    )

    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        val controller = com.example.ui.screens.rememberAutoHideCategoryBarController(
          isScrolling = listState.isScrollInProgress,
          autoHideDelayMs = 600L
        )
        androidx.compose.material3.Scaffold(
          modifier = androidx.compose.ui.Modifier
            .fillMaxSize()
            .autoRevealCategoryOnTouch(controller),
          contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
          topBar = {
            androidx.compose.foundation.layout.Column {
              com.example.ui.screens.FileListCategoryTabsRow(
                selectedTab = selectedTabState.value,
                visible = controller.isVisible,
                onSelectTab = {
                  controller.bumpVisibility()
                  selectedTabState.value = it
                }
              )
            }
          }
        ) { padding ->
          androidx.compose.foundation.lazy.LazyColumn(
            state = listState,
            modifier = androidx.compose.ui.Modifier
              .fillMaxSize()
              .padding(padding)
              .testTag("category_test_scroll_list")
          ) {
            items(25) { index ->
              androidx.compose.material3.Text(
                text = "Document $index.pdf",
                modifier = androidx.compose.ui.Modifier
                  .fillMaxWidth()
                  .height(48.dp)
              )
            }
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    // 1. Category bar (All Documents / PDF / Word / Excel) is visible initially
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("file_list_category_bar"),
      useUnmergedTree = true
    ).fetchSemanticsNode()

    // 2. Advance past idle timeout (600ms + exit animation) -> category bar auto-hides to free screen space
    composeTestRule.mainClock.advanceTimeBy(1_000L)
    composeTestRule.waitForIdle()
    assertEquals(
      0,
      composeTestRule.onAllNodes(
        androidx.compose.ui.test.hasTestTag("file_list_category_bar"),
        useUnmergedTree = true
      ).fetchSemanticsNodes().size
    )

    // 3. Touching/scrolling the screen brings the category bar right back into view
    composeTestRule.onRoot().performTouchInput {
      click(center)
    }
    composeTestRule.waitForIdle()
    composeTestRule.mainClock.advanceTimeBy(150L)
    composeTestRule.waitForIdle()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("file_list_category_bar"),
      useUnmergedTree = true
    ).fetchSemanticsNode()

    // Clicking a category tab updates selection
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("file_list_tab_pdf")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(com.example.ui.viewmodel.FileListTab.PDF, selectedTabState.value)
  }

  @Test
  fun `permissionUtils uses document-only storage access without media permissions and up-to-date dialog dismisses cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(0, com.example.util.PermissionUtils.getStandardPermissions().size)
    assertEquals(true, com.example.util.PermissionUtils.requiresDocumentAccessGrant())
    assertEquals(
      android.os.Environment.isExternalStorageManager(),
      com.example.util.PermissionUtils.hasStoragePermission(context)
    )
    assertEquals(
      android.os.Environment.isExternalStorageManager(),
      com.example.util.PermissionUtils.hasLegacyDirectFileAccess(context)
    )

    var okDismissed = false
    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ui.components.AppUpdateDialog(
          state = com.example.update.UpdateCheckState.UpToDate(
            currentVersionCode = 2L,
            currentVersionName = "1.1",
            hasRemoteRelease = true
          ),
          visible = true,
          onStartDownload = {},
          onInstallApk = {},
          onOpenInstallPermission = {},
          onOpenInBrowser = {},
          onDismiss = { okDismissed = true }
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("app_update_ok_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, okDismissed)

    var openedReleasesUrl: String? = null
    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ui.components.AppUpdateDialog(
          state = com.example.update.UpdateCheckState.UpToDate(
            currentVersionCode = 6L,
            currentVersionName = "1.5",
            hasRemoteRelease = false
          ),
          visible = true,
          onStartDownload = {},
          onInstallApk = {},
          onOpenInstallPermission = {},
          onOpenInBrowser = { openedReleasesUrl = it },
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNode(
      androidx.compose.ui.test.hasText("No GitHub Release Found")
    ).fetchSemanticsNode()
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("app_update_open_releases_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(
      com.example.update.AppUpdateManager.GITHUB_RELEASES_LATEST_WEB_URL,
      openedReleasesUrl
    )
  }

  @Test
  fun `drive JSON update shows release notes and triggers download action`() {
    val parsedJson = com.example.update.AppUpdateManager.parseDriveUpdateText(
      rawBody = """
        {
          "versionCode": 2,
          "versionName": "1.1",
          "downloadUrl": "https://example.com/narayani-v1.1.apk",
          "releaseNotes": "- Smooth zoom scroll\n- Faster PDF loading",
          "forceUpdate": false
        }
      """.trimIndent()
    )
    assertEquals(2L, parsedJson?.latestVersionCode)
    assertEquals("1.1", parsedJson?.latestVersionName)

    var downloadedRelease: com.example.update.AppReleaseConfig? = null
    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ui.components.AppUpdateDialog(
          state = com.example.update.UpdateCheckState.UpdateAvailable(
            release = parsedJson!!,
            currentVersionCode = 1L,
            currentVersionName = "1.0"
          ),
          visible = true,
          onStartDownload = { downloadedRelease = it },
          onInstallApk = {},
          onOpenInstallPermission = {},
          onOpenInBrowser = {},
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("app_update_now_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals("https://example.com/narayani-v1.1.apk", downloadedRelease?.apkUrl)
  }

  @Test
  fun `github latest release JSON parses tag_name and apk asset and renders update dialog`() {
    val githubReleaseJson = """
      {
        "tag_name": "v1.5",
        "name": "Narayani PDF Reader v1.5",
        "draft": false,
        "html_url": "https://github.com/gsoni015-tech/gajend-/releases/tag/v1.5",
        "body": "- Improved PDF editor gestures\n- Added GitHub auto update check",
        "assets": [
          {
            "name": "mapping.txt",
            "content_type": "text/plain",
            "browser_download_url": "https://github.com/gsoni015-tech/gajend-/releases/download/v1.5/mapping.txt"
          },
          {
            "name": "app-release.apk",
            "content_type": "application/vnd.android.package-archive",
            "browser_download_url": "https://github.com/gsoni015-tech/gajend-/releases/download/v1.5/app-release.apk"
          }
        ]
      }
    """.trimIndent()

    val parsedGithubRelease = com.example.update.AppUpdateManager.parseGithubReleaseJson(githubReleaseJson)
    assertNotNull(parsedGithubRelease)
    assertEquals("1.5", parsedGithubRelease!!.latestVersionName)
    assertEquals(0L, parsedGithubRelease.latestVersionCode)
    assertEquals(
      "https://github.com/gsoni015-tech/gajend-/releases/download/v1.5/app-release.apk",
      parsedGithubRelease.apkUrl
    )
    assertEquals(true, parsedGithubRelease.releaseNotes.contains("Improved PDF editor gestures"))
    assertEquals(
      true,
      com.example.update.AppUpdateManager.isReleaseNewerThanCurrent(
        currentVersionCode = 5L,
        currentVersionName = "1.4",
        release = parsedGithubRelease
      )
    )
    assertEquals(
      false,
      com.example.update.AppUpdateManager.isReleaseNewerThanCurrent(
        currentVersionCode = 5L,
        currentVersionName = "1.5",
        release = parsedGithubRelease
      )
    )
    assertEquals(
      null,
      com.example.update.AppUpdateManager.parseGithubReleaseJson(
        """{"tag_name": "v1.6", "draft": true, "assets": []}"""
      )
    )
    val githubNoApkRelease = com.example.update.AppUpdateManager.parseGithubReleaseJson(
      """{"tag_name": "v1.6", "draft": false, "html_url": "https://github.com/gsoni015-tech/gajend-/releases/tag/v1.6", "assets": []}"""
    )
    assertNotNull(githubNoApkRelease)
    assertEquals(
      "https://github.com/gsoni015-tech/gajend-/releases/tag/v1.6",
      githubNoApkRelease!!.apkUrl
    )

    var downloadedRelease: com.example.update.AppReleaseConfig? = null
    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ui.components.AppUpdateDialog(
          state = com.example.update.UpdateCheckState.UpdateAvailable(
            release = parsedGithubRelease,
            currentVersionCode = 5L,
            currentVersionName = "1.4"
          ),
          visible = true,
          onStartDownload = { downloadedRelease = it },
          onInstallApk = {},
          onOpenInstallPermission = {},
          onOpenInBrowser = {},
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("app_update_changelog_card")
    ).fetchSemanticsNode()
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("app_update_now_button")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(
      "https://github.com/gsoni015-tech/gajend-/releases/download/v1.5/app-release.apk",
      downloadedRelease?.apkUrl
    )

    // Commits fallback changelog parser & releases list fallback
    val commitsChangelog = com.example.update.AppUpdateManager.parseGithubCommitsChangelog(
      """
        [
          {"commit": {"message": "Add smooth zoom support\n\nDetailed body"}},
          {"commit": {"message": "Bump version [skip ci]"}},
          {"commit": {"message": "Fix document lock dialog"}}
        ]
      """.trimIndent()
    )
    assertEquals("• Add smooth zoom support\n• Fix document lock dialog", commitsChangelog)

    val listParsed = com.example.update.AppUpdateManager.parseGithubReleasesListJson(
      """
        [
          {"tag_name": "v1.6-draft", "draft": true},
          {"tag_name": "v1.5", "published_at": "2026-12-14T10:00:00Z", "body": "- Fast startup", "assets": []}
        ]
      """.trimIndent()
    )
    assertNotNull(listParsed)
    assertEquals("2026-12-14", listParsed!!.publishedAt)
    assertEquals("• Fast startup", listParsed.releaseNotes)

    // Changelog remains visible inside Downloading state during update
    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ui.components.AppUpdateDialog(
          state = com.example.update.UpdateCheckState.Downloading(
            progressPercent = 45,
            release = parsedGithubRelease
          ),
          visible = true,
          onStartDownload = {},
          onInstallApk = {},
          onOpenInstallPermission = {},
          onOpenInBrowser = {},
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("app_update_changelog_card")
    ).fetchSemanticsNode()

    val githubReleaseWithBuild = com.example.update.AppUpdateManager.parseGithubReleaseJson(
      """
        {
          "tag_name": "v1.6",
          "name": "Narayani PDF Reader v1.6 (Build 7)",
          "draft": false,
          "html_url": "https://github.com/gsoni015-tech/gajend-/releases/tag/v1.6",
          "body": "versionCode=7\n- Direct APK install",
          "assets": [
            {
              "name": "app-release.apk",
              "content_type": "application/vnd.android.package-archive",
              "browser_download_url": "https://github.com/gsoni015-tech/gajend-/releases/download/v1.6/app-release.apk"
            }
          ]
        }
      """.trimIndent()
    )
    assertNotNull(githubReleaseWithBuild)
    assertEquals(7L, githubReleaseWithBuild!!.latestVersionCode)
    assertEquals(
      true,
      com.example.update.AppUpdateManager.isReleaseNewerThanCurrent(
        currentVersionCode = 6L,
        currentVersionName = "1.6",
        release = githubReleaseWithBuild
      )
    )
  }

  @Test
  fun `repository bookmark CRUD saves updates and removes PDF page bookmarks`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dao = PdfDatabase.getInstance(context).pdfDao()
    val repo = PdfRepository(context)
    val pdfPath = "/storage/emulated/0/Download/HindiSample.pdf"

    repo.saveOrUpdateBookmark(pdfPath, page = 4, title = "अध्याय 1: परिचय")
    val saved = dao.getBookmark(pdfPath, 4)
    assertNotNull(saved)
    assertEquals("अध्याय 1: परिचय", saved!!.title)

    repo.saveOrUpdateBookmark(pdfPath, page = 4, title = "महत्वपूर्ण पृष्ठ")
    val updated = dao.getBookmark(pdfPath, 4)
    assertEquals("महत्वपूर्ण पृष्ठ", updated?.title)

    val pageBookmarks = repo.getBookmarksForPdf(pdfPath).first()
    assertEquals(1, pageBookmarks.size)
    assertEquals(4, pageBookmarks.first().pageNumber)

    repo.removeBookmark(pdfPath, 4)
    val afterRemove = repo.getBookmarksForPdf(pdfPath).first()
    assertEquals(0, afterRemove.size)
  }

  @Test
  fun `pdfBookmarksSheet renders and triggers jump to bookmarked page`() {
    var jumpedToPage = -1
    val sampleBookmarks = listOf(
      com.example.data.local.BookmarkEntity(
        id = 1,
        pdfPath = "/docs/sample.pdf",
        pageNumber = 7,
        title = "महत्वपूर्ण सारांश",
        timestamp = 1_700_000_000_000L
      )
    )

    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ui.components.PdfBookmarksSheet(
          visible = true,
          documentTitle = "Sample.pdf",
          currentPage = 3,
          bookmarks = sampleBookmarks,
          onSaveOrUpdateBookmark = { _, _ -> },
          onDeleteBookmark = {},
          onJumpToPage = { jumpedToPage = it },
          onDismiss = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("bookmark_item_page_7")
    ).performClick()
    composeTestRule.waitForIdle()
    assertEquals(7, jumpedToPage)
  }

  @Test
  fun `repository scans all 5 document formats and StorageContentObserver syncs additions and deletions`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dao = PdfDatabase.getInstance(context).pdfDao()
    val repo = PdfRepository(context)

    val docsDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
    val pdfFile = File(docsDir, "Scan_Doc.pdf").apply { writeBytes("%PDF-1.4\n%%EOF".toByteArray()) }
    val wordFile = File(docsDir, "Scan_Letter.docx").apply { writeBytes(ByteArray(256) { 2 }) }
    val excelFile = File(docsDir, "Scan_Sheet.csv").apply { writeText("Name,Amount\nNarayani,100") }
    val pptFile = File(docsDir, "Scan_Deck.pptx").apply { writeBytes(ByteArray(256) { 3 }) }
    val txtFile = File(docsDir, "Scan_Notes.txt").apply { writeText("नमस्ते\nFirst plain text note.") }

    var observerSyncCalls = 0
    val observer = com.example.data.sync.StorageContentObserver(
      context = context,
      debounceMs = 0L,
      onSyncRequested = {
        observerSyncCalls += 1
        repo.autoFetchDeviceDocuments()
      }
    )
    observer.register()
    assertEquals(true, observer.isObserving.value)
    assertEquals(true, com.example.data.sync.StorageContentObserver.buildObservedUris().isNotEmpty())

    // Trigger ContentObserver change when files are present
    observer.dispatchContentChange(android.provider.MediaStore.Files.getContentUri("external"))
    val deadlineMs = System.currentTimeMillis() + 3_000L
    while (observer.syncEventsCount.value < 1 && System.currentTimeMillis() < deadlineMs) {
      kotlinx.coroutines.delay(25L)
    }
    assertEquals(true, observerSyncCalls >= 1)

    val indexed = dao.getAllPdfsList()
    val indexedTitles = indexed.map { it.title }.toSet()
    assertEquals(true, "Scan_Doc.pdf" in indexedTitles)
    assertEquals(true, "Scan_Letter.docx" in indexedTitles)
    assertEquals(true, "Scan_Sheet.csv" in indexedTitles)
    assertEquals(true, "Scan_Deck.pptx" in indexedTitles)
    assertEquals(true, "Scan_Notes.txt" in indexedTitles)

    val pptByDao = dao.getDocumentsByType(com.example.data.local.DocumentType.PPT.name).first()
    assertEquals(true, pptByDao.any { it.title == "Scan_Deck.pptx" })
    val txtByDao = dao.getDocumentsByType(com.example.data.local.DocumentType.TEXT.name).first()
    assertEquals(true, txtByDao.any { it.title == "Scan_Notes.txt" })

    // Verify deletion on disk is synced automatically when ContentObserver fires
    assertEquals(true, pptFile.delete())
    observer.dispatchContentChange(android.provider.MediaStore.Files.getContentUri("external"))
    val deleteDeadlineMs = System.currentTimeMillis() + 3_000L
    while (observer.syncEventsCount.value < 2 && System.currentTimeMillis() < deleteDeadlineMs) {
      kotlinx.coroutines.delay(25L)
    }

    val afterDeleteTitles = dao.getAllPdfsList().map { it.title }.toSet()
    assertEquals(false, "Scan_Deck.pptx" in afterDeleteTitles)
    assertEquals(true, "Scan_Notes.txt" in afterDeleteTitles)

    observer.release()
    assertEquals(false, observer.isObserving.value)
    pdfFile.delete()
    wordFile.delete()
    excelFile.delete()
    txtFile.delete()
  }

  @Test
  fun `officeDocumentHelper parses PowerPoint slides and Unicode Text files`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempDir = File(context.cacheDir, "PptTextTest").apply { mkdirs() }

    // 1. Create a valid minimal .pptx ZIP archive with 2 slides
    val pptxFile = File(tempDir, "AnnualMeet.pptx")
    java.util.zip.ZipOutputStream(pptxFile.outputStream()).use { zos ->
      zos.putNextEntry(java.util.zip.ZipEntry("ppt/slides/slide1.xml"))
      zos.write(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
          <p:cSld><p:spTree><p:sp><p:txBody>
            <a:p><a:r><a:t>Narayani Quarterly Review</a:t></a:r></a:p>
          </p:txBody></p:sp></p:spTree></p:cSld>
        </p:sld>""".trimIndent().toByteArray(Charsets.UTF_8)
      )
      zos.closeEntry()

      zos.putNextEntry(java.util.zip.ZipEntry("ppt/slides/slide2.xml"))
      zos.write(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
          <p:cSld><p:spTree><p:sp><p:txBody>
            <a:p><a:r><a:t>मुख्य बिंदु और लक्ष्य</a:t></a:r></a:p>
          </p:txBody></p:sp></p:spTree></p:cSld>
        </p:sld>""".trimIndent().toByteArray(Charsets.UTF_8)
      )
      zos.closeEntry()
    }

    val pptDoc = com.example.reader.OfficeDocumentHelper.parsePowerPointDocument(pptxFile, context, null)
    val pptCombined = pptDoc.paragraphs.joinToString("\n") { it.text }
    assertEquals(true, pptCombined.contains("Slide 1"))
    assertEquals(true, pptCombined.contains("Narayani Quarterly Review"))
    assertEquals(true, pptCombined.contains("Slide 2"))
    assertEquals(true, pptCombined.contains("मुख्य बिंदु और लक्ष्य"))

    // 2. Parse UTF-8 + BOM Hindi/Markdown text file
    val txtFile = File(tempDir, "Guide.md")
    val bomAndText = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
      "# अध्याय सारांश\nयह एक प्लेन टेक्स्ट फ़ाइल है।".toByteArray(Charsets.UTF_8)
    txtFile.writeBytes(bomAndText)

    val textDoc = com.example.reader.OfficeDocumentHelper.parseTextDocument(txtFile, context, null)
    assertEquals(2, textDoc.paragraphs.size)
    assertEquals(true, textDoc.paragraphs[0].isHeading)
    assertEquals("अध्याय सारांश", textDoc.paragraphs[0].text)
    assertEquals("यह एक प्लेन टेक्स्ट फ़ाइल है।", textDoc.paragraphs[1].text)
  }

  @Test
  fun `pdfEditor zoomable passthrough supports double tap zoom in and out, multi-page scroll, and movable text box`() {
    lateinit var listState: androidx.compose.foundation.lazy.LazyListState
    var observedScale = 1.0f
    var textAnnState by androidx.compose.runtime.mutableStateOf(
      com.example.pdf.TextAnnotation(
        id = "txt_1",
        text = "Sample Note",
        xPercent = 0.15f,
        yPercent = 0.20f,
        color = 0xFF1E3A8A
      )
    )
    var selectedId by androidx.compose.runtime.mutableStateOf<String?>("txt_1")

    var pageCoords by androidx.compose.runtime.mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null)

    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        listState = androidx.compose.foundation.lazy.rememberLazyListState()
        com.example.ui.components.SmoothZoomableBox(
          modifier = androidx.compose.ui.Modifier.fillMaxSize(),
          allowChildDragPassthrough = true,
          onScrollVerticalDelta = { rawDeltaPx ->
            listState.dispatchRawDelta(rawDeltaPx)
          }
        ) { currentScale ->
          observedScale = currentScale
          androidx.compose.foundation.lazy.LazyColumn(
            state = listState,
            userScrollEnabled = currentScale <= 1.02f,
            modifier = androidx.compose.ui.Modifier.fillMaxSize()
          ) {
            items(12) { pageIdx ->
              androidx.compose.foundation.layout.BoxWithConstraints(
                modifier = androidx.compose.ui.Modifier
                  .fillMaxWidth()
                  .height(300.dp)
                  .testTag("editor_test_page_$pageIdx")
              ) {
                if (pageIdx == 0) {
                  val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                  val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                  androidx.compose.foundation.layout.Box(
                    modifier = androidx.compose.ui.Modifier
                      .fillMaxSize()
                      .onGloballyPositioned { pageCoords = it }
                  ) {
                    com.example.ui.screens.DraggableTextAnnotationOverlay(
                      textAnn = textAnnState,
                      pageWidthPx = wPx,
                      pageHeightPx = hPx,
                      pageCoords = pageCoords,
                      fontScaleFactor = 1f,
                      isSelected = selectedId == textAnnState.id,
                      isDrawingMode = false,
                      onSelect = { selectedId = textAnnState.id },
                      onTapWhenSelected = {},
                      onDragStart = {},
                      onDragCommit = { nx, ny ->
                        textAnnState = textAnnState.copy(xPercent = nx, yPercent = ny)
                      },
                      onResizeStart = {},
                      onResizeCommit = { newFontPt ->
                        textAnnState = textAnnState.copy(fontSizePt = newFontPt)
                      },
                      onEditClick = {},
                      onDeleteClick = {}
                    )
                  }
                } else {
                  androidx.compose.material3.Text("Editor Page ${pageIdx + 1}")
                }
              }
            }
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    // 1. Dragging the text box moves its xPercent / yPercent 1:1 with finger
    val textBoxNode = composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("editor_text_box_txt_1"),
      useUnmergedTree = true
    )
    textBoxNode.performTouchInput {
      down(center)
      moveBy(androidx.compose.ui.geometry.Offset(90f, 110f))
      up()
    }
    composeTestRule.waitForIdle()
    assertEquals(true, textAnnState.xPercent > 0.15f)
    assertEquals(true, textAnnState.yPercent > 0.20f)

    // 2. Dragging the in-out resize arrow handle outward grows font size, inward shrinks it
    val initialFontPt = textAnnState.fontSizePt
    val resizeHandle = composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("editor_text_box_resize_handle"),
      useUnmergedTree = true
    )
    resizeHandle.performTouchInput {
      down(center)
      moveBy(androidx.compose.ui.geometry.Offset(60f, 60f))
      up()
    }
    composeTestRule.waitForIdle()
    val enlargedFontPt = textAnnState.fontSizePt
    assertEquals(true, enlargedFontPt > initialFontPt)

    resizeHandle.performTouchInput {
      down(center)
      moveBy(androidx.compose.ui.geometry.Offset(-80f, -80f))
      up()
    }
    composeTestRule.waitForIdle()
    assertEquals(true, textAnnState.fontSizePt < enlargedFontPt)

    // 3. Double-tap empty lower region zooms IN (2.5x), then double-tap again zooms OUT (1.0x)
    val container = composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("pdf_zoomable_container"),
      useUnmergedTree = true
    )
    container.performTouchInput {
      doubleClick(androidx.compose.ui.geometry.Offset(center.x, bottom - 40f))
    }
    composeTestRule.waitForIdle()
    assertEquals(true, observedScale > 2.0f)

    container.performTouchInput {
      doubleClick(androidx.compose.ui.geometry.Offset(center.x, bottom - 40f))
    }
    composeTestRule.waitForIdle()
    assertEquals(1.0f, observedScale, 0.05f)

    // 3. Multi-page scrolling reveals pages beyond page 1
    repeat(4) {
      container.performTouchInput {
        swipeUp(startY = bottom - 60f, endY = top + 60f, durationMillis = 120)
      }
      composeTestRule.waitForIdle()
    }
    assertEquals(true, listState.firstVisibleItemIndex >= 2)
  }

  @Test
  fun `textAnnotationDialog inserts text and updates formatting properties`() {
    var savedText: String? = null
    var savedBg: Long? = -1L

    composeTestRule.setContent {
      com.example.ui.theme.MyApplicationTheme {
        com.example.ui.screens.TextAnnotationDialog(
          initialAnnotation = null,
          defaultColor = 0xFF1E3A8A,
          onDismiss = {},
          onSave = { text, _, _, bgColor, _, _ ->
            savedText = text
            savedBg = bgColor
          }
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("editor_annotation_text_field")
    ).performClick()
    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("editor_annotation_text_field")
    ).performTextInput("Hello PDF Box")
    composeTestRule.waitForIdle()

    composeTestRule.onNode(
      androidx.compose.ui.test.hasTestTag("editor_text_dialog_confirm_button")
    ).performClick()
    composeTestRule.waitForIdle()

    assertEquals("Hello PDF Box", savedText)
    assertEquals(0xFFFFFFFFL, savedBg)
  }
}
