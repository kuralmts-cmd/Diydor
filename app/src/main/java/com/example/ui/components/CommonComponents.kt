package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.example.data.PhoneUtils
import com.example.ui.theme.AvatarPaletteHexes
import com.example.ui.theme.LocalDiydorChatColors

fun parseHexColor(hex: String, fallback: Color): Color = try {
    Color(hex.toColorInt())
} catch (_: Exception) {
    fallback
}

@Composable
fun DiydorAvatar(
    name: String,
    colorHex: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    isSavedChat: Boolean = false
) {
    val bgColor = if (isSavedChat) {
        MaterialTheme.colorScheme.secondary
    } else {
        parseHexColor(colorHex, MaterialTheme.colorScheme.primary)
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (isSavedChat) {
            Icon(
                imageVector = Icons.Rounded.Bookmark,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.48f)
            )
        } else {
            Text(
                text = PhoneUtils.initials(name),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = (size.value * 0.36f).sp,
                    fontWeight = FontWeight.Bold
                ),
                color = Color.White
            )
        }
    }
}

@Composable
fun PhoneInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onAction: () -> Unit = {},
    testTag: String = "phone_input"
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val filtered = raw.filter { it.isDigit() || it == ' ' || it == '+' || it == '-' }
            val digitsOnly = filtered.filter { it.isDigit() }
            val cleaned = if (digitsOnly.startsWith("998") && digitsOnly.length >= 12) {
                digitsOnly.removePrefix("998")
            } else {
                filtered
            }
            if (cleaned.length <= 15) onValueChange(cleaned)
        },
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        leadingIcon = {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Phone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "+998",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        supportingText = supportingText?.let { text ->
            { Text(text) }
        },
        isError = isError,
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Phone,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onDone = { onAction() },
            onSearch = { onAction() },
            onNext = { onAction() }
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

@Composable
fun AvatarColorPicker(
    selectedHex: String,
    onColorSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarPaletteHexes.forEachIndexed { idx, hex ->
            val color = parseHexColor(hex, MaterialTheme.colorScheme.primary)
            val isSelected = selectedHex.equals(hex, ignoreCase = true)
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                label = "avatar_border"
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .clip(CircleShape)
                    .border(width = 2.dp, color = borderColor, shape = CircleShape)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(color)
                    .clickable { onColorSelected(hex) }
                    .testTag("avatar_color_$idx"),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Subtle geometric lattice inspired by Uzbek girih tilework for the chat conversation backdrop.
 */
@Composable
fun DiydorChatBackdrop(modifier: Modifier = Modifier) {
    val chatColors = LocalDiydorChatColors.current
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(chatColors.chatBackdrop)
    ) {
        val step = 64.dp.toPx()
        val diamondRadius = 11.dp.toPx()
        val tint = chatColors.chatPatternTint
        val stroke = Stroke(width = 1.dp.toPx())

        var y = 0f
        var row = 0
        while (y < size.height + step) {
            val offsetX = if (row % 2 == 0) 0f else step / 2f
            var x = -step + offsetX
            while (x < size.width + step) {
                val center = Offset(x, y)
                val diamond = Path().apply {
                    moveTo(center.x, center.y - diamondRadius)
                    lineTo(center.x + diamondRadius, center.y)
                    lineTo(center.x, center.y + diamondRadius)
                    lineTo(center.x - diamondRadius, center.y)
                    close()
                }
                drawPath(path = diamond, color = tint, style = stroke)
                drawCircle(color = tint, radius = 1.8.dp.toPx(), center = center)
                x += step
            }
            y += step * 0.85f
            row++
        }
    }
}
