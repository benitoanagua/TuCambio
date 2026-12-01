package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.tucambio.app.ui.theme.*
import com.tucambio.app.ui.theme.TcBorders.BorderFocus
import com.tucambio.app.ui.theme.TcBorders.BorderThin
import com.tucambio.app.ui.theme.TcRadii.None
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

enum class ValidationState { NEUTRAL, LOADING, VALID, INVALID }

/**
 * Campo de texto Carbon: fondo `field` (layer-01), borde `border-medium` 1dp,
 * foco con borde `border-focus` 2dp, sin ripple ni elevación tonal (ADR-034).
 * Usa `BasicTextField` en lugar de `TextField` de Material 3.
 */
@Composable
fun TcTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    isError: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    validationState: ValidationState = ValidationState.NEUTRAL,
) {
    var text by remember { mutableStateOf(value) }

    val borderColor = when {
        !enabled -> TcColor.BorderSubtle
        isError || validationState == ValidationState.INVALID -> TcColor.Error
        else -> TcColor.BorderMedium
    }

    val bgColor = if (!enabled) TcColor.Field.copy(alpha = 0.5f) else TcColor.Field

    Column(modifier = modifier) {
        if (label != null) {
            Text(
                text = label,
                style = TcTypography.LabelMedium,
                color = TcColor.TextSecondary,
                modifier = Modifier.padding(bottom = TcSpacing.XS, start = TcComponentTokens.Field.HorizontalPadding),
            )
        }

        if (leadingIcon != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TcSpacing.XXS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leadingIcon()
                BasicTextField(
                    value = TextFieldValue(text),
                    onValueChange = { newValue: TextFieldValue ->
                        text = newValue.text
                        onValueChange(newValue.text)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = TcSpacing.TouchTarget)
                        .background(bgColor, shape = RectangleShape)
                        .border(BorderStroke(BorderThin, borderColor), shape = RectangleShape)
                        .padding(
                            horizontal = TcComponentTokens.Field.HorizontalPadding,
                            vertical = TcSpacing.SM,
                        ),
                    enabled = enabled,
                    readOnly = readOnly,
                    textStyle = TcTypography.BodyLarge,
                    visualTransformation = visualTransformation,
                    cursorBrush = SolidColor(TcColor.PrimaryAction),
                )
                trailingIcon?.invoke()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TcSpacing.XXS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = TextFieldValue(text),
                    onValueChange = { newValue: TextFieldValue ->
                        text = newValue.text
                        onValueChange(newValue.text)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = TcSpacing.TouchTarget)
                        .background(bgColor, shape = RectangleShape)
                        .border(BorderStroke(BorderThin, borderColor), shape = RectangleShape)
                        .padding(
                            horizontal = TcComponentTokens.Field.HorizontalPadding,
                            vertical = TcSpacing.SM,
                        ),
                    enabled = enabled,
                    readOnly = readOnly,
                    textStyle = TcTypography.BodyLarge,
                    visualTransformation = visualTransformation,
                    cursorBrush = SolidColor(TcColor.PrimaryAction),
                )
                trailingIcon?.invoke()
            }
        }

        placeholder?.let {
            if (value.isEmpty()) {
                Text(
                    text = it,
                    style = TcTypography.Metadata,
                    color = TcColor.TextMuted,
                    modifier = Modifier.padding(
                        start = TcComponentTokens.Field.HorizontalPadding,
                        top = TcSpacing.XS,
                    ),
                )
            }
        }
    }
}
