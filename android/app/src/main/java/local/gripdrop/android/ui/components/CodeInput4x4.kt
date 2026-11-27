package local.gripdrop.android.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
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
import local.gripdrop.android.ui.theme.*

/**
 * 4x4 Code Entry input boxes for Joiner mode with:
 * - 4 individual 4-digit input fields with auto-focus advance
 * - Paste from Clipboard button that automatically distributes 16 digits
 * - TalkBack semantics on each box
 */
@Composable
fun CodeInput4x4(
    modifier: Modifier = Modifier,
    onCodeComplete: (String) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    var part0 by remember { mutableStateOf("") }
    var part1 by remember { mutableStateOf("") }
    var part2 by remember { mutableStateOf("") }
    var part3 by remember { mutableStateOf("") }

    val focus0 = remember { FocusRequester() }
    val focus1 = remember { FocusRequester() }
    val focus2 = remember { FocusRequester() }
    val focus3 = remember { FocusRequester() }

    fun checkAndEmit() {
        val full = part0 + part1 + part2 + part3
        if (full.length == 16) {
            focusManager.clearFocus()
            onCodeComplete(full)
        }
    }

    fun applyPastedCode(pasted: String) {
        val digits = pasted.filter { it.isDigit() }
        if (digits.length >= 16) {
            part0 = digits.substring(0, 4)
            part1 = digits.substring(4, 8)
            part2 = digits.substring(8, 12)
            part3 = digits.substring(12, 16)
            focusManager.clearFocus()
            onCodeComplete(digits.substring(0, 16))
            Toast.makeText(context, "16-digit code pasted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Clipboard does not contain a 16-digit code", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(GlassSurface)
            .border(BorderStroke(1.dp, GlassBorder), RoundedCornerShape(20.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ENTER 16-DIGIT CODE",
                color = GlassAccentCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )

            // Paste button
            TextButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = clipboard.primaryClip
                    if (clip != null && clip.itemCount > 0) {
                        val text = clip.getItemAt(0).text?.toString() ?: ""
                        applyPastedCode(text)
                    }
                },
                modifier = Modifier.semantics { contentDescription = "Paste 16-digit code from clipboard" }
            ) {
                Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = null,
                    tint = GlassAccentCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Paste",
                    color = GlassAccentCyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4x4 Code Input Fields
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Box 1
            CodePartTextField(
                value = part0,
                onValueChange = { input ->
                    val clean = input.filter { it.isDigit() }.take(4)
                    part0 = clean
                    if (clean.length == 4) {
                        focus1.requestFocus()
                        checkAndEmit()
                    }
                },
                focusRequester = focus0,
                label = "First 4 digits",
                modifier = Modifier.weight(1f)
            )

            // Box 2
            CodePartTextField(
                value = part1,
                onValueChange = { input ->
                    val clean = input.filter { it.isDigit() }.take(4)
                    part1 = clean
                    if (clean.length == 4) {
                        focus2.requestFocus()
                        checkAndEmit()
                    }
                },
                focusRequester = focus1,
                label = "Second 4 digits",
                modifier = Modifier.weight(1f)
            )

            // Box 3
            CodePartTextField(
                value = part2,
                onValueChange = { input ->
                    val clean = input.filter { it.isDigit() }.take(4)
                    part2 = clean
                    if (clean.length == 4) {
                        focus3.requestFocus()
                        checkAndEmit()
                    }
                },
                focusRequester = focus2,
                label = "Third 4 digits",
                modifier = Modifier.weight(1f)
            )

            // Box 4
            CodePartTextField(
                value = part3,
                onValueChange = { input ->
                    val clean = input.filter { it.isDigit() }.take(4)
                    part3 = clean
                    if (clean.length == 4) {
                        checkAndEmit()
                    }
                },
                focusRequester = focus3,
                label = "Fourth 4 digits",
                modifier = Modifier.weight(1f),
                imeAction = ImeAction.Done,
                onDone = { checkAndEmit() }
            )
        }
    }
}

@Composable
private fun CodePartTextField(
    value: String,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester,
    label: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {}
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .focusRequester(focusRequester)
            .height(56.dp)
            .semantics { contentDescription = "$label: ${if (value.isEmpty()) "Empty" else value}" },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        textStyle = TextStyle(
            color = GlassTextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            letterSpacing = 2.sp
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = GlassSurfaceElevated,
            unfocusedContainerColor = GlassSurface,
            focusedBorderColor = GlassAccentCyan,
            unfocusedBorderColor = GlassBorder,
            cursorColor = GlassAccentCyan
        ),
        shape = RoundedCornerShape(12.dp)
    )
}
