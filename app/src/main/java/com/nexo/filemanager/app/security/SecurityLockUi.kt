package com.nexo.filemanager.app.security

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import kotlinx.coroutines.delay
import java.io.File

private class QuickPeekPinTransformation(
    private val showAll: Boolean,
    private val peekIndex: Int?,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val masked = buildString(raw.length) {
            for (i in raw.indices) {
                if (showAll || i == peekIndex) append(raw[i]) else append('•')
            }
        }
        return TransformedText(AnnotatedString(masked), OffsetMapping.Identity)
    }
}

@Composable
fun NexoPinEntryField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    maxLength: Int = 8,
) {
    var pinVisible by remember { mutableStateOf(false) }
    var peekIndex by remember { mutableStateOf<Int?>(null) }
    var prevLength by remember { mutableIntStateOf(value.length) }

    LaunchedEffect(value, pinVisible) {
        if (!pinVisible && peekIndex != null) {
            delay(700L)
            peekIndex = null
        }
    }

    OutlinedTextField(
        value = value,
        onValueChange = { incoming ->
            val digits = incoming.filter { it.isDigit() }.take(maxLength)
            peekIndex = if (!pinVisible && digits.length > prevLength) {
                digits.lastIndex
            } else {
                null
            }
            prevLength = digits.length
            onValueChange(digits)
        },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        visualTransformation = QuickPeekPinTransformation(showAll = pinVisible, peekIndex = peekIndex),
        trailingIcon = {
            IconButton(
                onClick = {
                    pinVisible = !pinVisible
                    if (pinVisible) peekIndex = null
                },
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = if (pinVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = stringResource(
                        if (pinVisible) DesignR.string.security_hide_pin else DesignR.string.security_show_pin
                    ),
                )
            }
        },
        modifier = modifier,
    )
}

@Composable
fun SecurityLockOverlay(
    biometricEnabled: Boolean,
    securityQuestion: String,
    errorMessage: String?,
    onSubmitPin: (String) -> Boolean,
    onTriggerBiometric: () -> Unit,
    onRecoverPin: (answer: String, newPin: String) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    var enteredPin by remember { mutableStateOf("") }
    var pinVisible by remember { mutableStateOf(false) }
    var peekIndex by remember { mutableStateOf<Int?>(null) }
    var wrongPin by remember { mutableStateOf(false) }
    var showRecovery by remember { mutableStateOf(false) }

    LaunchedEffect(biometricEnabled) {
        if (biometricEnabled) {
            onTriggerBiometric()
        }
    }

    LaunchedEffect(enteredPin, pinVisible) {
        if (!pinVisible && peekIndex != null) {
            delay(700L)
            peekIndex = null
        }
    }

    fun appendDigit(d: String) {
        if (enteredPin.length >= 8) return
        wrongPin = false
        val next = enteredPin + d
        peekIndex = if (!pinVisible) next.lastIndex else null
        enteredPin = next
        if (next.length >= 4 && onSubmitPin(next)) {
            enteredPin = ""
            peekIndex = null
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Spacer(Modifier.height(12.dp))
                NexoBrandMark(size = 48.dp)
                Text(
                    text = stringResource(DesignR.string.security_lock_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(DesignR.string.security_enter_pin),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // PIN Display Pill with Show/Hide Eye Button + 700ms Quick-Peek
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = surfaces.panelElevated,
                    border = BorderStroke(
                        1.dp,
                        if (wrongPin || errorMessage != null) MaterialTheme.colorScheme.error else surfaces.subtleBorder,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val displayPin = if (enteredPin.isEmpty()) {
                            "••••"
                        } else {
                            buildString {
                                for (i in enteredPin.indices) {
                                    if (pinVisible || i == peekIndex) append(enteredPin[i]) else append('•')
                                    if (i < enteredPin.lastIndex) append(' ')
                                }
                            }
                        }
                        Text(
                            text = displayPin,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = JetBrainsMono,
                                letterSpacing = 4.sp,
                            ),
                            color = if (enteredPin.isEmpty()) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                pinVisible = !pinVisible
                                if (pinVisible) peekIndex = null
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("lock_toggle_pin_visibility"),
                        ) {
                            Icon(
                                imageVector = if (pinVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(
                                    if (pinVisible) DesignR.string.security_hide_pin else DesignR.string.security_show_pin
                                ),
                            )
                        }
                    }
                }

                if (wrongPin || !errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage ?: stringResource(DesignR.string.security_wrong_pin),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                )
                rows.forEach { rowDigits ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        rowDigits.forEach { d ->
                            KeypadButton(label = d, onClick = { appendDigit(d) })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (biometricEnabled) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onTriggerBiometric),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Fingerprint,
                                    contentDescription = stringResource(DesignR.string.security_use_biometric),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.size(68.dp))
                    }

                    KeypadButton(label = "0", onClick = { appendDigit("0") })

                    Surface(
                        shape = CircleShape,
                        color = surfaces.panelElevated,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (enteredPin.isNotEmpty()) {
                                    enteredPin = enteredPin.dropLast(1)
                                    peekIndex = null
                                    wrongPin = false
                                }
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = stringResource(DesignR.string.action_close),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (securityQuestion.isNotBlank()) {
                        TextButton(
                            onClick = { showRecovery = true },
                            modifier = Modifier.testTag("lock_forgot_pin_button"),
                        ) {
                            Text(stringResource(DesignR.string.security_forgot_pin))
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Button(
                        onClick = {
                            if (enteredPin.length >= 4) {
                                val ok = onSubmitPin(enteredPin)
                                if (!ok) wrongPin = true else enteredPin = ""
                            }
                        },
                        enabled = enteredPin.length >= 4,
                    ) {
                        Text(stringResource(DesignR.string.viewer_unlock))
                    }
                }
            }
        }
    }

    if (showRecovery) {
        RecoverPinDialog(
            securityQuestion = securityQuestion,
            onDismiss = { showRecovery = false },
            onRecover = { ans, newPin ->
                val ok = onRecoverPin(ans, newPin)
                if (ok) showRecovery = false
                ok
            },
        )
    }
}

@Composable
private fun KeypadButton(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = LocalNexoSurfaces.current.panelElevated,
        border = BorderStroke(1.dp, LocalNexoSurfaces.current.subtleBorder),
        modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun RecoverPinDialog(
    securityQuestion: String,
    onDismiss: () -> Unit,
    onRecover: (answer: String, newPin: String) -> Boolean,
) {
    BackHandler(onBack = onDismiss)
    var answer by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorRes by remember { mutableStateOf<Int?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(DesignR.string.security_recover_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = securityQuestion,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                OutlinedTextField(
                    value = answer,
                    onValueChange = { answer = it; errorRes = null },
                    label = { Text(stringResource(DesignR.string.security_answer_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                NexoPinEntryField(
                    value = newPin,
                    onValueChange = { newPin = it; errorRes = null },
                    label = stringResource(DesignR.string.security_pin_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
                NexoPinEntryField(
                    value = confirmPin,
                    onValueChange = { confirmPin = it; errorRes = null },
                    label = stringResource(DesignR.string.security_pin_confirm_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
                errorRes?.let { res ->
                    Text(
                        text = stringResource(res),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        newPin.length < 4 -> errorRes = DesignR.string.security_pin_too_short
                        newPin != confirmPin -> errorRes = DesignR.string.security_pin_mismatch
                        answer.isBlank() -> errorRes = DesignR.string.security_answer_wrong
                        !onRecover(answer, newPin) -> errorRes = DesignR.string.security_answer_wrong
                    }
                },
            ) {
                Text(stringResource(DesignR.string.security_reset_pin_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(DesignR.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupPinWizardDialog(
    existingQuestion: String,
    onDismiss: () -> Unit,
    onSave: (pin: String, question: String, answer: String) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val preset1 = stringResource(DesignR.string.security_q_preset_1)
    val preset2 = stringResource(DesignR.string.security_q_preset_2)
    val preset3 = stringResource(DesignR.string.security_q_preset_3)
    val presets = remember(preset1, preset2, preset3) { listOf(preset1, preset2, preset3) }

    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var selectedQuestion by remember(existingQuestion) {
        mutableStateOf(existingQuestion.ifBlank { preset1 })
    }
    var answer by remember { mutableStateOf("") }
    var errorRes by remember { mutableStateOf<Int?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(DesignR.string.security_setup_pin_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NexoPinEntryField(
                    value = pin,
                    onValueChange = { pin = it; errorRes = null },
                    label = stringResource(DesignR.string.security_pin_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
                NexoPinEntryField(
                    value = confirmPin,
                    onValueChange = { confirmPin = it; errorRes = null },
                    label = stringResource(DesignR.string.security_pin_confirm_hint),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = stringResource(DesignR.string.security_question_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { q ->
                        FilterChip(
                            selected = selectedQuestion == q,
                            onClick = { selectedQuestion = q },
                            label = { Text(q, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
                OutlinedTextField(
                    value = selectedQuestion,
                    onValueChange = { selectedQuestion = it },
                    label = { Text(stringResource(DesignR.string.security_question_custom)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = answer,
                    onValueChange = { answer = it; errorRes = null },
                    label = { Text(stringResource(DesignR.string.security_answer_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorRes?.let { res ->
                    Text(
                        text = stringResource(res),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pin.length < 4 -> errorRes = DesignR.string.security_pin_too_short
                        pin != confirmPin -> errorRes = DesignR.string.security_pin_mismatch
                        selectedQuestion.isBlank() || answer.isBlank() -> errorRes = DesignR.string.security_answer_wrong
                        else -> onSave(pin, selectedQuestion.trim(), answer.trim())
                    }
                },
            ) {
                Text(stringResource(DesignR.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(DesignR.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafeVaultModal(
    vaultPaths: Set<String>,
    onOpenPath: (String) -> Unit,
    onRemoveFromVault: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sorted = remember(vaultPaths) { vaultPaths.sorted() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 260.dp, max = 560.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(DesignR.string.security_vault_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(DesignR.string.action_close))
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
            if (sorted.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(DesignR.string.security_vault_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sorted, key = { it }) { path ->
                        val file = File(path)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = LocalNexoSurfaces.current.panelElevated,
                            border = BorderStroke(1.dp, LocalNexoSurfaces.current.subtleBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenPath(path) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name.ifBlank { path }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { onRemoveFromVault(path) }) {
                                    Icon(Icons.Rounded.LockOpen, contentDescription = stringResource(DesignR.string.action_remove_vault))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NxVaultPassphraseDialog(
    fileName: String,
    isEncryptMode: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (passphrase: String) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val shortErr = stringResource(DesignR.string.nxvault_passphrase_short)
    val mismatchErr = stringResource(DesignR.string.nxvault_passphrase_mismatch)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (isEncryptMode) DesignR.string.nxvault_encrypt_title else DesignR.string.nxvault_decrypt_title
                ),
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = {
                        passphrase = it
                        errorMsg = null
                    },
                    label = { Text(stringResource(DesignR.string.nxvault_passphrase_hint)) },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(DesignR.string.cd_toggle_visibility),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nxvault_passphrase_input"),
                )
                if (isEncryptMode) {
                    OutlinedTextField(
                        value = confirmPassphrase,
                        onValueChange = {
                            confirmPassphrase = it
                            errorMsg = null
                        },
                        label = { Text(stringResource(DesignR.string.nxvault_passphrase_confirm)) },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("nxvault_passphrase_confirm_input"),
                    )
                }
                errorMsg?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        passphrase.length < 4 -> errorMsg = shortErr
                        isEncryptMode && passphrase != confirmPassphrase -> errorMsg = mismatchErr
                        else -> onConfirm(passphrase)
                    }
                },
                modifier = Modifier.testTag("nxvault_confirm_button"),
            ) {
                Text(stringResource(DesignR.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(DesignR.string.action_cancel))
            }
        },
    )
}

