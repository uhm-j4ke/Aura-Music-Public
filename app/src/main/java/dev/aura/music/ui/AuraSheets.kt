@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Material 1.3 places the caller's modifier BEFORE the sheet's drag offset. Drawing
 * or clipping there pins the lens to the top of the screen. Keep it inside the
 * moving content, around both the handle and the viewport, including the bottom inset.
 */
@Composable
internal fun AuraBottomSheet(
    onDismissRequest: () -> Unit,
    skipPartiallyExpanded: Boolean = true,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    sheetMaxWidth: androidx.compose.ui.unit.Dp = BottomSheetDefaults.SheetMaxWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    val glass = LocalGlassWindow.current != null
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = state,
        sheetMaxWidth = sheetMaxWidth,
        shape = shape,
        containerColor = if (glass) Color.Transparent else containerColor,
        contentColor = contentColor,
        scrimColor = scrimColor,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        val child = rememberChildGlassWindow()
        val frame = Modifier.recordGlassWindow(child).liquidMenu(shape, 24.dp, containerColor, contentColor)
        Column(Modifier.fillMaxWidth().then(frame).windowInsetsPadding(BottomSheetDefaults.windowInsets)) {
            SheetHandle(state, onDismissRequest, Modifier.align(Alignment.CenterHorizontally))
            // Nested popups see this sheet. The sheet itself samples its parent window.
            CompositionLocalProvider(LocalGlassWindow provides child) { content() }
        }
    }
}

@Composable
private fun SheetHandle(state: SheetState, close: () -> Unit, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    Box(modifier.semantics(mergeDescendants = true) {
        dismiss {
            scope.launch {
                state.hide()
                if (!state.isVisible) close()
            }
            true
        }
        if (state.currentValue == SheetValue.PartiallyExpanded) {
            expand { scope.launch { state.expand() }; true }
        } else if (state.hasPartiallyExpandedState) {
            collapse { scope.launch { state.partialExpand() }; true }
        }
    }) {
        BottomSheetDefaults.DragHandle(color = LocalContentColor.current.copy(alpha = .68f))
    }
}

/** Compact dialogs retain their theme and button colours, including destructive actions. */
@Composable
internal fun AuraDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
) {
    val child = rememberChildGlassWindow()
    val fill = AlertDialogDefaults.containerColor
    val shape = AlertDialogDefaults.shape
    val frame = Modifier.recordGlassWindow(child).liquidMenu(shape, 28.dp, fill, AlertDialogDefaults.titleContentColor)
    CompositionLocalProvider(LocalGlassWindow provides child) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = frame,
            shape = shape,
            containerColor = if (child != null) Color.Transparent else fill,
            confirmButton = confirmButton,
            dismissButton = dismissButton,
            title = title,
            text = text,
        )
    }
}
