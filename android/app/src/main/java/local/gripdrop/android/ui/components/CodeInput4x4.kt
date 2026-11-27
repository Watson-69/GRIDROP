package local.gripdrop.android.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.gripdrop.android.ui.theme.LocalGripDropTokens

/**
 * Distributes typed or pasted digits across the 4 pairing boxes cleanly,
 * ensuring full 16-digit pastes in box 1..4 populate all 4 segments instead of truncating.
 */
fun distributeCodeDigitsAcrossBoxes(
    currentParts: List<String>,
    startIdx: Int,
    rawInput: String
): List<String> {
    val updated = currentParts.toMutableList()
    while (updated.size < 4) updated.add("")

    val currentVal = updated[startIdx]
    val allDigits = rawInput.filter { it.isDigit() }
    val digits = if (allDigits.length >= 16 && currentVal.isNotEmpty() && allDigits.startsWith(currentVal)) {
        allDigits.removePrefix(currentVal)
    } else {
        allDigits
    }

    if (digits.length <= 4) {
        updated[startIdx] = digits
        return updated
    }

    val effectiveStart = if (digits.length >= 16) 0 else startIdx
    var cursor = 0
    var idx = effectiveStart
    while (idx < 4 && cursor < digits.length) {
        val takeCount = minOf(4, digits.length - cursor)
        updated[idx] = digits.substring(cursor, cursor + takeCount)
        cursor += takeCount
        idx++
    }
    return updated
}

/**
 * 4x4 PIN Matrix for Joiner mode:
 * - Custom BasicTextField segments with >=48dp touch height and zero inner padding clipping
 * - Full 16-digit & gripdrop:// URI paste distribution across all 4 boxes
 * - Backspace step-back + Clear + Scan QR action
 */
@Composable
fun CodeInput4x4(
    modifier: Modifier = Modifier,
    externalCode: String = "",
    onCodeChanged: (String) -> Unit = {},
    onPairingUriParsed: (ip: String?, port: Int?) -> Unit = { _, _ -> },
    onScanQrClick: (() -> Unit)? = null,
    onCodeComplete: (String) -> Unit
) {
    val tokens = LocalGripDropTokens.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    val parts = remember { mutableStateListOf("", "", "", "") }
    val focusRequesters = remember { List(4) { FocusRequester() } }

    LaunchedEffect(externalCode) {
        val clean = externalCode.filter { it.isDigit() }.take(16)
        if (clean.length == 16 && parts.joinToString("") != clean) {
            parts[0] = clean.substring(0, 4)
            parts[1] = clean.substring(4, 8)
            parts[2] = clean.substring(8, 12)
            parts[3] = clean.substring(12, 16)
            onCodeChanged(clean)
            onCodeComplete(clean)
        }
    }

    fun emitState() {
        val full = parts.joinToString("")
        onCodeChanged(full)
        if (full.length == 16) {
            focusManager.clearFocus()
            onCodeComplete(full)
        }
    }

    fun distributeFrom(startIdx: Int, rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.startsWith("gripdrop://", ignoreCase = true)) {
            val parsed = PairingQrUtils.parsePairingPayload(trimmed)
            if (parsed.ip != null || parsed.port != null) {
                onPairingUriParsed(parsed.ip, parsed.port)
            }
            val codeDigits = parsed.code.orEmpty().take(16)
            if (codeDigits.isNotEmpty()) {
                for (i in 0..3) {
                    val start = i * 4
                    parts[i] = if (start < codeDigits.length) codeDigits.substring(start, minOf(start + 4, codeDigits.length)) else ""
                }
                emitState()
                return
            }
        }

        val nextParts = distributeCodeDigitsAcrossBoxes(parts.toList(), startIdx, rawInput)
        val wasSingleBoxEdit = rawInput.filter { it.isDigit() }.length <= 4
        for (i in 0..3) parts[i] = nextParts[i]
        emitState()

        if (wasSingleBoxEdit) {
            if (parts[startIdx].length == 4 && startIdx < 3) {
                focusRequesters[startIdx + 1].requestFocus()
            }
            return
        }

        val fullLen = parts.sumOf { it.length }
        if (fullLen < 16) {
            val nextTarget = parts.indexOfFirst { it.length < 4 }.coerceIn(0, 3)
            focusRequesters[nextTarget].requestFocus()
        }
    }

    fun applyClipboardText(rawText: String) {
        val parsed = PairingQrUtils.parsePairingPayload(rawText)
        if (parsed.ip != null || parsed.port != null) {
            onPairingUriParsed(parsed.ip, parsed.port)
        }
        val digits = parsed.code.orEmpty()
        if (digits.length >= 16) {
            val code16 = digits.take(16)
            parts[0] = code16.substring(0, 4)
            parts[1] = code16.substring(4, 8)
            parts[2] = code16.substring(8, 12)
            parts[3] = code16.substring(12, 16)
            focusManager.clearFocus()
            onCodeChanged(code16)
            onCodeComplete(code16)
            Toast.makeText(context, "16-digit code applied across all boxes", Toast.LENGTH_SHORT).show()
        } else if (digits.isNotEmpty()) {
            distributeFrom(0, digits)
            Toast.makeText(context, "Pasted ${digits.length} digits (${16 - digits.length} remaining)", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Clipboard does not contain a pairing code", Toast.LENGTH_SHORT).show()
        }
    }

    val totalDigits = parts.sumOf { it.length }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.surface)
            .border(
                BorderStroke(
                    1.dp,
                    if (totalDigits == 16) tokens.success.copy(alpha = 0.55f) else tokens.border
                ),
                RoundedCornerShape(tokens.cardRadius)
            )
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "PAIRING KEY",
                    color = tokens.fg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (totalDigits == 16) tokens.success.copy(alpha = 0.16f) else tokens.surfaceElevated
                ) {
                    Text(
                        text = "$totalDigits/16",
                        color = if (totalDigits == 16) tokens.success else tokens.fgTertiary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (totalDigits > 0) {
                    IconButton(
                        onClick = {
                            for (i in 0..3) parts[i] = ""
                            emitState()
                            focusRequesters[0].requestFocus()
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .semantics { contentDescription = "Clear entered pairing code" }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = null,
                            tint = tokens.fgTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (onScanQrClick != null) {
                    TextButton(
                        onClick = onScanQrClick,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .semantics { contentDescription = "Scan host QR code" }
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = tokens.fg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Scan",
                            color = tokens.fg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = clipboard.primaryClip
                        if (clip != null && clip.itemCount > 0) {
                            val text = clip.getItemAt(0).text?.toString() ?: ""
                            applyClipboardText(text)
                        } else {
                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .semantics { contentDescription = "Paste 16-digit code from clipboard" }
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = null,
                        tint = tokens.fg,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Paste",
                        color = tokens.fg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (idx in 0..3) {
                val ordinals = listOf("First", "Second", "Third", "Fourth")
                CodeSegmentField(
                    value = parts[idx],
                    onValueChange = { input -> distributeFrom(idx, input) },
                    onBackspaceEmpty = {
                        if (idx > 0) {
                            val prev = parts[idx - 1]
                            if (prev.isNotEmpty()) {
                                parts[idx - 1] = prev.dropLast(1)
                                emitState()
                            }
                            focusRequesters[idx - 1].requestFocus()
                        }
                    },
                    focusRequester = focusRequesters[idx],
                    label = "${ordinals[idx]} 4 digits",
                    imeAction = if (idx == 3) ImeAction.Done else ImeAction.Next,
                    onDone = { emitState() },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CodeSegmentField(
    value: String,
    onValueChange: (String) -> Unit,
    onBackspaceEmpty: () -> Unit,
    focusRequester: FocusRequester,
    label: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {}
) {
    val tokens = LocalGripDropTokens.current
    var isFocused by remember { mutableStateOf(false) }

    val borderColor = when {
        isFocused -> tokens.accent
        value.length == 4 -> tokens.success.copy(alpha = 0.7f)
        else -> tokens.border
    }
    val bgColor = if (isFocused) tokens.surfaceElevated else tokens.bg

    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(tokens.controlRadius))
            .background(bgColor)
            .border(BorderStroke(if (isFocused) 1.5.dp else 1.dp, borderColor), RoundedCornerShape(tokens.controlRadius))
            .semantics { contentDescription = "$label: ${if (value.isEmpty()) "Empty" else value}" },
        contentAlignment = Alignment.Center
    ) {
        if (value.isEmpty() && !isFocused) {
            Text(
                text = "••••",
                color = tokens.fgTertiary.copy(alpha = 0.55f),
                fontSize = 17.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.5.sp
            )
        }

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            cursorBrush = SolidColor(tokens.accent),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = imeAction
            ),
            keyboardActions = KeyboardActions(
                onDone = { onDone() }
            ),
            textStyle = TextStyle(
                color = tokens.fg,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
                letterSpacing = 1.sp
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.key == Key.Backspace &&
                        value.isEmpty()
                    ) {
                        onBackspaceEmpty()
                        true
                    } else {
                        false
                    }
                }
        )
    }
}
