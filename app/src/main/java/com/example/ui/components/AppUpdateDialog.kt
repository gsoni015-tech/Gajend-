package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixCard
import com.example.update.AppReleaseConfig
import com.example.update.UpdateCheckState

@Composable
fun AppUpdateDialog(
    state: UpdateCheckState,
    visible: Boolean,
    onStartDownload: (AppReleaseConfig) -> Unit,
    onInstallApk: (UpdateCheckState.ReadyToInstall) -> Unit,
    onOpenInstallPermission: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onDismiss: () -> Unit,
    onRetryCheck: () -> Unit = {}
) {
    if (!visible || state is UpdateCheckState.Idle) return

    when (state) {
        UpdateCheckState.Idle -> Unit
        is UpdateCheckState.Checking -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                modifier = Modifier.testTag("app_update_dialog"),
                icon = {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = BrandPrimary
                    )
                },
                title = {
                    Text(
                        text = "Checking for Updates",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Text(
                        text = "Looking for a newer version of Narayani PDF Reader...",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
            )
        }

        is UpdateCheckState.UpToDate -> {
            val latestRelease = state.latestRelease
            AlertDialog(
                onDismissRequest = onDismiss,
                modifier = Modifier.testTag("app_update_dialog"),
                icon = {
                    Icon(
                        imageVector = if (state.hasRemoteRelease) Icons.Default.CheckCircle else Icons.Default.NewReleases,
                        contentDescription = null,
                        tint = if (state.hasRemoteRelease) Color(0xFF16A34A) else BrandPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = {
                    Text(
                        text = if (state.hasRemoteRelease) "App is Up to Date" else "No GitHub Release Found",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    ) {
                        val remoteTagText = latestRelease?.latestVersionName?.takeIf { it.isNotBlank() }
                            ?.let { " Latest on GitHub: v$it." }
                            .orEmpty()
                        Text(
                            text = if (state.hasRemoteRelease) {
                                "You are running the latest version (v${state.currentVersionName} • Build ${state.currentVersionCode}).$remoteTagText"
                            } else {
                                "Installed: v${state.currentVersionName} (Build ${state.currentVersionCode}). No published Release was found on GitHub yet—push to main to auto-publish a Release with an APK."
                            },
                            fontSize = 13.sp,
                            color = TextSecondary
                        )
                        if (latestRelease != null && latestRelease.releaseNotes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            ReleaseChangelogCard(release = latestRelease)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                        modifier = Modifier.testTag("app_update_ok_button")
                    ) {
                        Text("OK")
                    }
                },
                dismissButton = {
                    if (!state.hasRemoteRelease) {
                        TextButton(
                            onClick = {
                                onOpenInBrowser(com.example.update.AppUpdateManager.GITHUB_RELEASES_LATEST_WEB_URL)
                            },
                            modifier = Modifier.testTag("app_update_open_releases_button")
                        ) {
                            Text("Open Releases")
                        }
                    }
                }
            )
        }

        is UpdateCheckState.UpdateAvailable -> {
            val release = state.release
            AlertDialog(
                onDismissRequest = {
                    if (!release.forceUpdate) onDismiss()
                },
                modifier = Modifier.testTag("app_update_dialog"),
                icon = {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = BrandPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = {
                    Text(
                        text = "Update Available (v${release.latestVersionName})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    ) {
                        val newVersionLabel = if (release.latestVersionCode > 0L) {
                            "v${release.latestVersionName} (Build ${release.latestVersionCode})"
                        } else {
                            "v${release.latestVersionName}"
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = BrandPrimaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Installed: v${state.currentVersionName} (${state.currentVersionCode}) → New: $newVersionLabel",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BrandPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        ReleaseChangelogCard(release = release)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onStartDownload(release) },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("app_update_now_button")
                    ) {
                        Text("Download Update")
                    }
                },
                dismissButton = {
                    if (!release.forceUpdate) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("app_update_later_button")
                        ) {
                            Text("Later")
                        }
                    }
                }
            )
        }

        is UpdateCheckState.Downloading -> {
            AlertDialog(
                onDismissRequest = {},
                modifier = Modifier.testTag("app_update_dialog"),
                icon = {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = BrandPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = {
                    Text(
                        text = "Updating to v${state.release.latestVersionName}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (state.progressPercent > 0) {
                            LinearProgressIndicator(
                                progress = { state.progressPercent / 100f },
                                modifier = Modifier.fillMaxWidth(),
                                color = BrandPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "${state.progressPercent}% downloaded...",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = BrandPrimary
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = BrandPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Downloading APK package...",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        ReleaseChangelogCard(release = state.release)
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateCheckState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = {
                    if (!state.release.forceUpdate) onDismiss()
                },
                modifier = Modifier.testTag("app_update_dialog"),
                icon = {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = Color(0xFF16A34A),
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = {
                    Text(
                        text = if (state.needsInstallPermission) "Allow App Install Permission" else "Ready to Install Update",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (state.needsInstallPermission) {
                                "Update v${state.release.latestVersionName} is downloaded. Tap \"Allow Permission\" and turn on \"Allow from this source\", then return here to install."
                            } else {
                                "Update v${state.release.latestVersionName} is ready. Tap Install to update over your existing app."
                            },
                            fontSize = 13.sp,
                            color = TextSecondary
                        )
                        if (state.release.releaseNotes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            ReleaseChangelogCard(release = state.release)
                        }
                    }
                },
                confirmButton = {
                    if (state.needsInstallPermission) {
                        Button(
                            onClick = onOpenInstallPermission,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                            modifier = Modifier.testTag("app_update_permission_button")
                        ) {
                            Text("Allow Permission")
                        }
                    } else {
                        Button(
                            onClick = { onInstallApk(state) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                            modifier = Modifier.testTag("app_update_install_button")
                        ) {
                            Text("Install Update")
                        }
                    }
                },
                dismissButton = {
                    if (!state.release.forceUpdate) {
                        TextButton(onClick = onDismiss) {
                            Text("Later")
                        }
                    }
                }
            )
        }

        is UpdateCheckState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                modifier = Modifier.testTag("app_update_dialog"),
                icon = {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = BrandCrimson,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = "Update Check",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Text(
                        text = state.message,
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                },
                confirmButton = {
                    if (!state.fallbackApkUrl.isNullOrBlank()) {
                        Button(
                            onClick = { onOpenInBrowser(state.fallbackApkUrl) },
                            colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                            modifier = Modifier.testTag("app_update_browser_button")
                        ) {
                            Text("Open in Browser")
                        }
                    } else {
                        Button(
                            onClick = onRetryCheck,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                            modifier = Modifier.testTag("app_update_retry_button")
                        ) {
                            Text("Retry")
                        }
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!state.fallbackApkUrl.isNullOrBlank()) {
                            TextButton(
                                onClick = onRetryCheck,
                                modifier = Modifier.testTag("app_update_retry_button")
                            ) {
                                Text("Retry")
                            }
                        }
                        TextButton(onClick = onDismiss) {
                            Text("Close")
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun ReleaseChangelogCard(
    release: AppReleaseConfig,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("app_update_changelog_card"),
        shape = RoundedCornerShape(12.dp),
        color = WhiteMixCard,
        border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.24f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.NewReleases,
                        contentDescription = null,
                        tint = BrandPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "What's New in v${release.latestVersionName}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (release.publishedAt.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = release.publishedAt,
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }

            if (release.releaseTitle.isNotBlank() &&
                !release.releaseNotes.equals(release.releaseTitle, ignoreCase = true)
            ) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = release.releaseTitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandPrimary
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 190.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = release.releaseNotes.ifBlank {
                        "Bug fixes, performance enhancements, and stability improvements."
                    },
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
fun AppUpdateToolsCard(
    state: UpdateCheckState,
    onCheckUpdate: () -> Unit,
    onUpdateNow: (AppReleaseConfig) -> Unit,
    modifier: Modifier = Modifier,
    onInstallReady: (UpdateCheckState.ReadyToInstall) -> Unit = {},
    onOpenDownloadingDialog: () -> Unit = {},
    onOpenFallbackUrl: (String) -> Unit = {},
    onShowChangelog: () -> Unit = {}
) {
    val isChecking = state is UpdateCheckState.Checking
    val isDownloading = state is UpdateCheckState.Downloading
    val availableRelease = (state as? UpdateCheckState.UpdateAvailable)?.release
    val readyToInstall = state as? UpdateCheckState.ReadyToInstall
    val errorState = state as? UpdateCheckState.Error
    val isError = errorState != null
    val canOpenChangelog = state is UpdateCheckState.UpdateAvailable ||
        (state is UpdateCheckState.UpToDate && state.latestRelease?.releaseNotes?.isNotBlank() == true)

    val subtitleText = when (state) {
        is UpdateCheckState.UpdateAvailable -> {
            if (state.release.releaseNotes.isNotBlank()) {
                "New update v${state.release.latestVersionName} available • Tap for changelog"
            } else {
                "New update v${state.release.latestVersionName} available!"
            }
        }
        is UpdateCheckState.Downloading -> {
            if (state.progressPercent > 0) {
                "Downloading v${state.release.latestVersionName} (${state.progressPercent}%)..."
            } else {
                "Downloading update v${state.release.latestVersionName}..."
            }
        }
        is UpdateCheckState.ReadyToInstall -> {
            if (state.needsInstallPermission) {
                "Update downloaded • Allow install permission"
            } else {
                "Update v${state.release.latestVersionName} ready to install"
            }
        }
        is UpdateCheckState.UpToDate -> {
            if (state.hasRemoteRelease) {
                val remoteTag = state.latestRelease?.latestVersionName?.takeIf { it.isNotBlank() }
                if (state.latestRelease?.releaseNotes?.isNotBlank() == true) {
                    "Latest (v${BuildConfig.VERSION_NAME}) • Tap to view release notes"
                } else if (remoteTag != null) {
                    "Up to date (v${BuildConfig.VERSION_NAME} • GitHub v$remoteTag)"
                } else {
                    "You are on the latest version (v${BuildConfig.VERSION_NAME})"
                }
            } else {
                "No GitHub release published yet • On v${BuildConfig.VERSION_NAME}"
            }
        }
        is UpdateCheckState.Checking -> "Checking for updates..."
        is UpdateCheckState.Error -> state.message
        UpdateCheckState.Idle -> "Check for latest app updates"
    }

    val subtitleColor = when {
        availableRelease != null || isDownloading -> BrandPrimary
        readyToInstall != null -> Color(0xFF16A34A)
        isError -> BrandCrimson
        else -> TextSecondary
    }

    val highlightBorder = availableRelease != null || readyToInstall != null

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (canOpenChangelog) {
                    Modifier.clickable(onClick = onShowChangelog)
                } else {
                    Modifier
                }
            )
            .testTag("tools_app_update_card"),
        shape = RoundedCornerShape(14.dp),
        color = WhiteMixCard,
        border = BorderStroke(1.dp, if (highlightBorder) BrandPrimary.copy(alpha = 0.45f) else WhiteMixBorder),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BrandPrimaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = "App Updates",
                        tint = BrandPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = "App Version v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitleText,
                        fontSize = 12.sp,
                        color = subtitleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            when {
                availableRelease != null -> {
                    Button(
                        onClick = { onUpdateNow(availableRelease) },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tools_check_update_button")
                    ) {
                        Text("Download", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                readyToInstall != null -> {
                    Button(
                        onClick = { onInstallReady(readyToInstall) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (readyToInstall.needsInstallPermission) BrandPrimary else Color(0xFF16A34A)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tools_check_update_button")
                    ) {
                        Text(
                            text = if (readyToInstall.needsInstallPermission) "Allow Install" else "Install",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                isDownloading -> {
                    OutlinedButton(
                        onClick = onOpenDownloadingDialog,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tools_check_update_button")
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = BrandPrimary
                        )
                    }
                }
                errorState != null -> {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCheckUpdate,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tools_check_update_button")
                        ) {
                            Text(
                                text = "Retry",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        val fallbackUrl = errorState.fallbackApkUrl
                        if (!fallbackUrl.isNullOrBlank()) {
                            TextButton(
                                onClick = { onOpenFallbackUrl(fallbackUrl) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tools_fallback_url_button")
                            ) {
                                Text(
                                    text = "Open Link",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
                else -> {
                    OutlinedButton(
                        onClick = onCheckUpdate,
                        enabled = !isChecking,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tools_check_update_button")
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = BrandPrimary
                            )
                        } else {
                            Text(
                                text = "Check Update",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
