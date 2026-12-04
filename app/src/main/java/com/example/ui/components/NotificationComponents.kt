package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.notifications.NotificationUiState
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixCard

@Composable
fun NotificationRationaleDialog(
    visible: Boolean,
    onAllow: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("notification_rationale_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Default.NotificationsActive,
                contentDescription = null,
                tint = BrandPrimary,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.notif_rationale_title),
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = TextPrimary
            )
        },
        text = {
            Text(
                text = stringResource(R.string.notif_rationale_message),
                fontSize = 13.sp,
                color = TextSecondary,
                lineHeight = 19.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onAllow,
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("notification_rationale_allow_button")
            ) {
                Text(stringResource(R.string.notif_rationale_allow))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("notification_rationale_dismiss_button")
            ) {
                Text(stringResource(R.string.notif_rationale_not_now), color = TextSecondary)
            }
        }
    )
}

@Composable
fun NotificationsToolsCard(
    uiState: NotificationUiState,
    onRequestOrOpenSettings: () -> Unit,
    onToggleUpdatesTopic: (Boolean) -> Unit,
    onToggleTipsTopic: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isEnabled = uiState.notificationsEnabled

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tools_notifications_card"),
        shape = RoundedCornerShape(14.dp),
        color = WhiteMixCard,
        border = BorderStroke(1.dp, WhiteMixBorder),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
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
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BrandPrimaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isEnabled) Icons.Default.Notifications else Icons.Default.NotificationsOff,
                            contentDescription = stringResource(R.string.notif_card_title),
                            tint = if (isEnabled) BrandPrimary else TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column {
                        Text(
                            text = stringResource(R.string.notif_card_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isEnabled) {
                                stringResource(R.string.notif_status_enabled)
                            } else {
                                stringResource(R.string.notif_status_disabled)
                            },
                            fontSize = 12.sp,
                            color = if (isEnabled) Color(0xFF16A34A) else TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!isEnabled) {
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onRequestOrOpenSettings,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tools_notification_enable_button")
                    ) {
                        Text(
                            text = if (uiState.shouldShowSystemSettingsHint) {
                                stringResource(R.string.notif_settings_button)
                            } else {
                                stringResource(R.string.notif_enable_button)
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = WhiteMixBorder, thickness = 0.75.dp)
            Spacer(modifier = Modifier.height(4.dp))

            NotificationTopicToggleRow(
                label = stringResource(R.string.notif_topic_updates_label),
                checked = uiState.updatesTopicEnabled,
                onCheckedChange = onToggleUpdatesTopic,
                switchTestTag = "tools_notif_updates_switch"
            )

            NotificationTopicToggleRow(
                label = stringResource(R.string.notif_topic_tips_label),
                checked = uiState.tipsTopicEnabled,
                onCheckedChange = onToggleTipsTopic,
                switchTestTag = "tools_notif_tips_switch"
            )
        }
    }
}

@Composable
private fun NotificationTopicToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = TextPrimary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = BrandPrimary
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(switchTestTag)
        )
    }
}
