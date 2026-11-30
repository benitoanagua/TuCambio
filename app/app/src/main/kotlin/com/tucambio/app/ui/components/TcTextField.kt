package com.tucambio.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.VisualTransformation
import com.tucambio.app.ui.theme.*
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

enum class ValidationState { NEUTRAL, LOADING, VALID, INVALID }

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
    val effectiveTrailingIcon: (@Composable () -> Unit)? = if (validationState != ValidationState.NEUTRAL) {
        {
            AnimatedContent(
                targetState = validationState,
                transitionSpec = {
                    fadeIn(animationSpec = tween(TcMotion.DURATION_LAYOUT, easing = TcMotion.Standard)) togetherWith
                        fadeOut(animationSpec = tween(TcMotion.DURATION_LAYOUT, easing = TcMotion.Standard))
                },
                label = "fieldValidation",
            ) { state ->
                when (state) {
                    ValidationState.LOADING -> CircularProgressIndicator(
                        modifier = Modifier.size(TcIcons.Md),
                        color = TcColor.TextSecondary,
                        strokeWidth = TcBorders.BorderThin,
                    )
                    ValidationState.VALID -> Icon(
                        Icons.Filled.Check,
                        contentDescription = stringResource(R.string.valido),
                        tint = TcColor.PrimaryAction,
                        modifier = Modifier.size(TcIcons.Md),
                    )
                    ValidationState.INVALID -> Icon(
                        Icons.Filled.Error,
                        contentDescription = stringResource(R.string.invalido),
                        tint = TcColor.Error,
                        modifier = Modifier.size(TcIcons.Md),
                    )
                    ValidationState.NEUTRAL -> Unit
                }
            }
        }
    } else {
        trailingIcon
    }

    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.heightIn(min = TcSpacing.TouchTarget),
        enabled = enabled,
        readOnly = readOnly,
        isError = isError || validationState == ValidationState.INVALID,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        textStyle = TcTypography.BodyLarge,
        label = label?.let { { Text(it, style = TcTypography.LabelMedium) } },
        placeholder = placeholder?.let { { Text(it, style = TcTypography.Metadata) } },
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        trailingIcon = effectiveTrailingIcon,
        leadingIcon = leadingIcon,
        shape = TcShapes.FullScreen,
        colors = TextFieldDefaults.colors(
            focusedTextColor = TcColor.TextPrimary,
            unfocusedTextColor = TcColor.TextPrimary,
            focusedContainerColor = TcColor.SuperficiePrimaria,
            unfocusedContainerColor = TcColor.SuperficiePrimaria,
            disabledContainerColor = TcColor.SuperficieTerciaria,
            focusedIndicatorColor = TcColor.PrimaryAction,
            unfocusedIndicatorColor = TcColor.BorderMedium,
            errorIndicatorColor = TcColor.Error,
            disabledIndicatorColor = TcColor.BorderSubtle,
            cursorColor = TcColor.PrimaryAction,
            focusedLabelColor = TcColor.TextSecondary,
            unfocusedLabelColor = TcColor.TextSecondary,
            errorLabelColor = TcColor.Error,
        ),
    )
}

