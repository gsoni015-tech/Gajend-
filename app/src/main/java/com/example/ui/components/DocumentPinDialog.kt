package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandEmerald
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Pure helper rules for document PIN/password verification and new PIN validation.
 */
object DocumentLockUtils {
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 6

    enum class CurrentPasswordError {
        EMPTY,
        INCORRECT
    }

    enum class NewPinError {
        TOO_SHORT,
        NON_DIGIT,
        MISMATCH
    }

    fun isLockActive(isLockedFlag: Boolean, savedPassword: String): Boolean =
        isLockedFlag && savedPassword.isNotBlank()

    fun verifyCurrentPassword(entered: String, savedPassword: String): CurrentPasswordError? {
        if (entered.isEmpty()) return CurrentPasswordError.EMPTY
        return if (entered == savedPassword) null else CurrentPasswordError.INCORRECT
    }

    fun validateNewPin(newPin: String, confirmPin: String): NewPinError? {
        if (newPin.length !in MIN_PIN_LENGTH..MAX_PIN_LENGTH) {
            return NewPinError.TOO_SHORT
        }
        if (!newPin.all { it.isDigit() }) {
            return NewPinError.NON_DIGIT
        }
        if (newPin != confirmPin) {
            return NewPinError.MISMATCH
        }
        return null
    }
}

/**
 * Shared two-step Document Lock / Change Password dialog:
 * - Never pre-fills or exposes the saved password.
 * - For already-locked documents, requires verifying the current password in an empty field
 *   before revealing the options to set a new PIN or remove the lock.
 */
@Composable
fun DocumentPinDialog(
    documentTitle: String,
    isCurrentlyLocked: Boolean,
    savedPassword: String,
    onDismiss: () -> Unit,
    onSavePin: (String) -> Unit,
    onRemoveLock: () -> Unit = { onSavePin("") }
) {
    val requiresCurrentVerification = DocumentLockUtils.isLockActive(isCurrentlyLocked, savedPassword)
    val dialogKey = remember(documentTitle, requiresCurrentVerification, savedPassword) {
        "$documentTitle|$requiresCurrentVerification|${savedPassword.hashCode()}"
    }

    var isCurrentVerified by remember(dialogKey) { mutableStateOf(!requiresCurrentVerification) }
    var currentPinInput by remember(dialogKey) { mutableStateOf("") }
    var newPinInput by remember(dialogKey) { mutableStateOf("") }
    var confirmPinInput by remember(dialogKey) { mutableStateOf("") }
    var showCurrentPin by remember(dialogKey) { mutableStateOf(false) }
    var showNewPin by remember(dialogKey) { mutableStateOf(false) }
    var showConfirmPin by remember(dialogKey) { mutableStateOf(false) }
    var errorMessage by remember(dialogKey) { mutableStateOf<String?>(null) }

    val errCurrentEmpty = stringResource(R.string.doc_lock_error_current_empty)
    val errCurrentIncorrect = stringResource(R.string.doc_lock_error_current_incorrect)
    val errPinLength = stringResource(R.string.doc_lock_error_pin_length)
    val errPinDigits = stringResource(R.string.doc_lock_error_pin_digits)
    val errPinMismatch = stringResource(R.string.doc_lock_error_pin_mismatch)

    fun attemptVerifyCurrent() {
        when (DocumentLockUtils.verifyCurrentPassword(currentPinInput, savedPassword)) {
            DocumentLockUtils.CurrentPasswordError.EMPTY -> {
                errorMessage = errCurrentEmpty
            }
            DocumentLockUtils.CurrentPasswordError.INCORRECT -> {
                errorMessage = errCurrentIncorrect
            }
            null -> {
                errorMessage = null
                currentPinInput = ""
                newPinInput = ""
                confirmPinInput = ""
                isCurrentVerified = true
            }
        }
    }

    fun attemptSaveNewPin() {
        when (DocumentLockUtils.validateNewPin(newPinInput, confirmPinInput)) {
            DocumentLockUtils.NewPinError.TOO_SHORT -> {
                errorMessage = errPinLength
            }
            DocumentLockUtils.NewPinError.NON_DIGIT -> {
                errorMessage = errPinDigits
            }
            DocumentLockUtils.NewPinError.MISMATCH -> {
                errorMessage = errPinMismatch
            }
            null -> {
                errorMessage = null
                onSavePin(newPinInput)
            }
        }
    }

    val currentKeyboardType = if (savedPassword.all { it.isDigit() }) {
        KeyboardType.NumberPassword
    } else {
        KeyboardType.Password
    }
    val currentMaxLength = maxOf(16, savedPassword.length)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = if (requiresCurrentVerification) BrandCrimson else BrandPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (requiresCurrentVerification) R.string.doc_lock_title_change
                        else R.string.doc_lock_title_set
                    ),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (documentTitle.isNotBlank()) {
                    Text(
                        text = documentTitle,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                if (!isCurrentVerified) {
                    Text(
                        text = stringResource(R.string.doc_lock_verify_subtitle),
                        fontSize = 12.5.sp,
                        color = TextSecondary,
                        lineHeight = 17.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = currentPinInput,
                        onValueChange = { updated ->
                            if (updated.length <= currentMaxLength) {
                                currentPinInput = updated
                                errorMessage = null
                            }
                        },
                        singleLine = true,
                        isError = errorMessage != null,
                        label = { Text(stringResource(R.string.doc_lock_current_pin_label)) },
                        visualTransformation = if (showCurrentPin) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showCurrentPin = !showCurrentPin },
                                modifier = Modifier.testTag("document_lock_toggle_current_visibility")
                            ) {
                                Icon(
                                    imageVector = if (showCurrentPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = stringResource(
                                        if (showCurrentPin) R.string.doc_lock_toggle_hide else R.string.doc_lock_toggle_show
                                    )
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = currentKeyboardType,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { attemptVerifyCurrent() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("document_lock_current_pin_input")
                    )
                } else {
                    AnimatedVisibility(visible = requiresCurrentVerification && isCurrentVerified) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                color = BrandEmerald.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = BrandEmerald,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.doc_lock_verified_badge),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = BrandEmerald
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }

                    Text(
                        text = stringResource(R.string.doc_lock_set_subtitle),
                        fontSize = 12.5.sp,
                        color = TextSecondary,
                        lineHeight = 17.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = { updated ->
                            if (updated.length <= DocumentLockUtils.MAX_PIN_LENGTH && updated.all { it.isDigit() }) {
                                newPinInput = updated
                                errorMessage = null
                            }
                        },
                        singleLine = true,
                        isError = errorMessage != null,
                        label = {
                            Text(
                                stringResource(
                                    if (requiresCurrentVerification) R.string.doc_lock_new_pin_label
                                    else R.string.doc_lock_set_pin_label
                                )
                            )
                        },
                        placeholder = { Text("1234") },
                        visualTransformation = if (showNewPin) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showNewPin = !showNewPin },
                                modifier = Modifier.testTag("document_lock_toggle_new_visibility")
                            ) {
                                Icon(
                                    imageVector = if (showNewPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = stringResource(
                                        if (showNewPin) R.string.doc_lock_toggle_hide else R.string.doc_lock_toggle_show
                                    )
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("document_lock_new_pin_input")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { updated ->
                            if (updated.length <= DocumentLockUtils.MAX_PIN_LENGTH && updated.all { it.isDigit() }) {
                                confirmPinInput = updated
                                errorMessage = null
                            }
                        },
                        singleLine = true,
                        isError = errorMessage != null,
                        label = { Text(stringResource(R.string.doc_lock_confirm_pin_label)) },
                        visualTransformation = if (showConfirmPin) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showConfirmPin = !showConfirmPin },
                                modifier = Modifier.testTag("document_lock_toggle_confirm_visibility")
                            ) {
                                Icon(
                                    imageVector = if (showConfirmPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = stringResource(
                                        if (showConfirmPin) R.string.doc_lock_toggle_hide else R.string.doc_lock_toggle_show
                                    )
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { attemptSaveNewPin() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("document_lock_confirm_pin_input")
                    )
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorMessage!!,
                        color = BrandCrimson,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("document_lock_error_text")
                    )
                }
            }
        },
        confirmButton = {
            if (!isCurrentVerified) {
                Button(
                    onClick = { attemptVerifyCurrent() },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                    modifier = Modifier.testTag("document_lock_verify_button")
                ) {
                    Text(stringResource(R.string.doc_lock_verify_button))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (requiresCurrentVerification) {
                        TextButton(
                            onClick = onRemoveLock,
                            modifier = Modifier.testTag("document_lock_remove_button")
                        ) {
                            Text(
                                text = stringResource(R.string.doc_lock_remove_button),
                                color = BrandCrimson
                            )
                        }
                    }
                    Button(
                        onClick = { attemptSaveNewPin() },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                        modifier = Modifier.testTag("document_lock_save_button")
                    ) {
                        Text(
                            stringResource(
                                if (requiresCurrentVerification) R.string.doc_lock_update_button
                                else R.string.doc_lock_save_button
                            )
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("document_lock_cancel_button")
            ) {
                Text(stringResource(R.string.doc_lock_cancel_button))
            }
        }
    )
}
