package com.rebuild.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.ime

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.composed
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Surface
import androidx.compose.foundation.border
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.PaddingValues
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.rebuild.R
import com.rebuild.ui.theme.SignalAmber
import com.rebuild.ui.theme.InkPress
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.annotation.DrawableRes
import androidx.compose.ui.Alignment
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import com.rebuild.ui.theme.Motion

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun compactLandscapeInput(): Boolean =
    LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE && WindowInsets.isImeVisible

/** A landscape window too short to give the rest bar two lines without crowding the set entry. */
@Composable
internal fun shortLandscapeWindow(): Boolean = LocalConfiguration.current.let {
    it.orientation == Configuration.ORIENTATION_LANDSCAPE && it.screenHeightDp < SHORT_WINDOW_HEIGHT_DP
}

private const val SHORT_WINDOW_HEIGHT_DP = 480

/**
 * The keyboard is up or moving: true from the frame it starts to open until it has finished closing. Read through a
 * derived state, so the keyboard's per-frame animation recomposes nothing until the answer changes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun keyboardOpenOrMoving(): Boolean {
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    val showing = remember(ime, target, density) {
        androidx.compose.runtime.derivedStateOf { ime.getBottom(density) > 0 || target.getBottom(density) > 0 }
    }
    return showing.value
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    compactWhenKeyboard: Boolean = false,
    /** With [compactWhenKeyboard]: hide the subtitle now, ahead of the keyboard (a set field just took focus). */
    compactNow: Boolean = false,
    /** A single icon action stays beside the title even at large text instead of taking a row of its own. */
    iconOnlyActions: Boolean = false,
    /** The header gives its room to the body as the body scrolls (see [HeaderCollapse]). */
    collapsesOnScroll: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val compactLandscape = compactWhenKeyboard && compactLandscapeInput()
    val collapse = remember { HeaderCollapse() }
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    // At large text the actions take a row of their own, unless they're a single icon.
    val actionsBelow = !iconOnlyActions && density.fontScale > 1.3f
    val inset = remember { HeaderInset() }
    inset.page = androidx.compose.ui.graphics.rememberGraphicsLayer()
    inset.bottomPage = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val bottomInset = LocalBottomInset.current
    val appGlass = LocalAppBottomGlass.current
    val largeText = density.fontScale > 1.3f
    val headerFeatherDp = if (largeText) HEADER_GLASS_FEATHER_LARGE else HEADER_GLASS_FEATHER
    val bottomFeatherDp = if (largeText) BOTTOM_GLASS_FEATHER_LARGE else BOTTOM_GLASS_FEATHER
    val bottomGlassGeom = remember {
        object {
            var fullTop by androidx.compose.runtime.mutableIntStateOf(0)
            var featherPx by androidx.compose.runtime.mutableIntStateOf(0)
        }
    }
    val page = MaterialTheme.colorScheme.surface
    // The header and bottom glass are drawn over the page inside the same Layout as the recorded body column.
    Layout(
        modifier = modifier
            .fillMaxSize()
            .then(if (collapsesOnScroll) Modifier.nestedScroll(collapse.connection) else Modifier),
        content = {
            CompositionLocalProvider(LocalHeaderInset provides inset) {
                Column(
                    Modifier
                        .layoutId("scaffold-body")
                        .fillMaxWidth()
                        .onPlaced { inset.column = it }
                        .recordsPageFor(inset, bottomInset),
                    content = content
                )
            }
            // The header lines up with the centered, width-capped body on wide windows.
            if (!compactLandscape) Box(
                Modifier.layoutId("scaffold-header").fillMaxWidth().then(CoversThePageBeneath).testTag("screen-header"),
                contentAlignment = Alignment.TopCenter
            ) {
                HeaderGlass(page, inset, large = largeText, modifier = Modifier.matchParentSize())
                CollapsingHeader(
                    collapse, topLevel = onBack == null, actionsBelow = actionsBelow,
                    compactScale = with(density) { typography.titleLarge.fontSize.toPx() / typography.headlineLarge.fontSize.toPx() },
                    modifier = Modifier.widthIn(max = MAX_CONTENT_WIDTH).fillMaxWidth()
                ) {
                    // Painted first: as it folds away it passes beneath the title.
                    // Typing gives the subtitle's line to the fields: it collapses as the keyboard starts to open and comes
                    // back by Expand once the keyboard has finished closing, never popping in a frame.
                    if (subtitle != null) androidx.compose.animation.AnimatedVisibility(
                        visible = !compactWhenKeyboard || !(compactNow || keyboardOpenOrMoving()),
                        enter = Motion.expand(),
                        exit = Motion.collapse(),
                        modifier = Modifier.layoutId(HeaderSlot.SUBTITLE)
                    ) {
                        Text(
                            subtitle, style = typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 4.dp).testTag("screen-subtitle")
                        )
                    }
                    if (onBack != null) {
                        Box(Modifier.layoutId(HeaderSlot.NAV)) {
                            IconButton(onClick = onBack) {
                                RebuildIcon(R.drawable.ic_arrow_left, contentDescription = "Back")
                            }
                        }
                    }
                    // A top-level destination names itself large; a pushed screen keeps a compact title beside Back.
                    Text(
                        title,
                        style = if (onBack == null) typography.headlineLarge else typography.titleLarge,
                        modifier = Modifier.layoutId(HeaderSlot.TITLE).semantics { heading() }
                    )
                    if (!actionsBelow || !compactWhenKeyboard || !WindowInsets.isImeVisible) {
                        Row(Modifier.layoutId(HeaderSlot.ACTIONS), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically, content = actions)
                    }
                }
            }
            if (appGlass != null && bottomInset != null && appGlass.shows) {
                BottomGlass(
                    page = page,
                    inset = inset,
                    fadeFraction = { bottomInset.fadeFraction() },
                    alpha = appGlass.alpha,
                    featherPx = { bottomGlassGeom.featherPx },
                    occludeModifier = when {
                        // Invisible while the nav is beneath the layers: taps reach the screen sliding in.
                        appGlass.passesInput -> Modifier
                        appGlass.interactive -> OccludesThePageBeneath
                        else -> INERT
                    }.testTag("bottom-glass"),
                    modifier = Modifier.layoutId("scaffold-bottom-glass")
                )
            }
        }
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val bodyMeasurable = measurables.first { it.layoutId == "scaffold-body" }
        val headerMeasurable = measurables.firstOrNull { it.layoutId == "scaffold-header" }
        val bottomGlassMeasurable = measurables.firstOrNull { it.layoutId == "scaffold-bottom-glass" }
        val header = headerMeasurable?.measure(constraints.copy(minWidth = width, minHeight = 0))
        val top = header?.height ?: 0
        if (inset.height != top) inset.height = top
        val topStripH = if (top > 0) top + headerFeatherDp.roundToPx() else 0
        if (inset.topStripHeight != topStripH) inset.topStripHeight = topStripH
        val body = bodyMeasurable.measure(androidx.compose.ui.unit.Constraints.fixed(width, (height - top).coerceAtLeast(0)))
        val bottomGlass = if (bottomGlassMeasurable != null && appGlass != null) {
            val glassTopInScaffold = (appGlass.top - appGlass.topInset).coerceAtLeast(0)
            val glassBottomInScaffold = (appGlass.bottom - appGlass.topInset).coerceAtLeast(glassTopInScaffold)
            val glassHeight = (glassBottomInScaffold - glassTopInScaffold).coerceAtLeast(0)
            val desiredFeatherPx = bottomFeatherDp.roundToPx()
            val fullGlassTop = (glassTopInScaffold - desiredFeatherPx).coerceAtLeast(0)
            val actualFeatherPx = (glassTopInScaffold - fullGlassTop).coerceAtLeast(0)
            val fullGlassHeight = glassHeight + actualFeatherPx
            if (bottomGlassGeom.fullTop != fullGlassTop) bottomGlassGeom.fullTop = fullGlassTop
            if (bottomGlassGeom.featherPx != actualFeatherPx) bottomGlassGeom.featherPx = actualFeatherPx
            if (inset.bottomStripTop != fullGlassTop) inset.bottomStripTop = fullGlassTop
            val stripH = if (glassHeight > 0) fullGlassHeight else 0
            if (inset.bottomStripHeight != stripH) inset.bottomStripHeight = stripH
            if (glassHeight > 0) bottomGlassMeasurable.measure(androidx.compose.ui.unit.Constraints.fixed(width, fullGlassHeight)) else null
        } else {
            if (inset.bottomStripHeight != 0) inset.bottomStripHeight = 0
            null
        }
        layout(width, height) {
            // Placement order is drawing order: top and bottom frosted glass over the body.
            body.place(0, top)
            header?.place(0, 0)
            bottomGlass?.place(0, bottomGlassGeom.fullTop)
        }
    }
}

/**
 * Keeps a scrolling body beneath the fixed controls stacked above it in the same Column. Compose stretches the
 * accessibility bounds of a row partly scrolled under the body's top edge up to 24dp past that edge, and the later
 * sibling claims its bounds first, so the row would take the lower part of a chip or pill above from the platform's
 * node bounds: TalkBack, Switch Access and accessibility checks would see a cut target. Column siblings never
 * overlap, so nothing visible or tappable changes. Not for Box children, where it would also draw under them.
 */
internal fun Modifier.yieldsToFixedControls(): Modifier = zIndex(-1f)

/** Readable line length on wide windows: content stays a phone-width column, centered. */
internal val MAX_CONTENT_WIDTH = 640.dp

/** A full-width body capped at [MAX_CONTENT_WIDTH] and centered, for lists, docks and rails on wide windows. */
internal fun Modifier.readableWidth(): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = MAX_CONTENT_WIDTH).fillMaxWidth()

/** Scrollable screen body with standard padding, capped at a readable width. */
@Composable
internal fun ColumnScope.ScrollBody(content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val under = rememberUnderHeader()
    val underBottom = rememberUnderBottom()
    val bottomReached = LocalBottomReached.current
    val bottomActive = LocalBottomPageActive.current
    under.scrolled = remember(scroll) { { scroll.canScrollBackward } }
    BindBottomFade(underBottom, bottomActive, rememberScrollBottomFade(scroll))
    ProvideUnderHeaderBringIntoView(under, underBottom) { inside -> Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .yieldsToFixedControls()
            .reachUnderHeader(under)
            .then(if (bottomReached) Modifier else Modifier.reachUnderBottom(underBottom))
            .fadingEdges(scroll, if (LocalDensity.current.fontScale > 1.3f) 48.dp else 32.dp, under = under, underBottom = underBottom)
            .verticalScroll(scroll),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier
                .padUnderHeader(under)
                .padUnderBottom(underBottom)
                .widthIn(max = MAX_CONTENT_WIDTH)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) { inside { content() } }
    } }
}

@Composable
internal fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(top = 12.dp).semantics { heading() }
    )
}

@Composable
internal fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    content: @Composable RowScope.() -> Unit
) {
    // Every action looks like something to press: a quiet tonal container, below the filled amber primary. Plain
    // text buttons are kept for dialog actions only.
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.padding(vertical = 4.dp).heightIn(min = 48.dp),
        enabled = enabled,
        contentPadding = PaddingValues(start = if (icon != null) 12.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = tonalFill(),
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        if (icon != null) {
            RebuildIcon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        content()
    }
}

@Composable
internal fun ErrorText(message: String?) {
    if (message != null) {
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite; error(message) })
    }
}

/**
 * Back closes the keyboard before the dialog or sheet around [content]: while a field inside has focus and the
 * keyboard is up, back only hides it. Some keyboards pass back straight to a dialog, which would close with the
 * typing in it. With the keyboard already down, back clears the focus and calls [onBack].
 */
@Composable
internal fun KeyboardFirstBack(onBack: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    BackHandler(enabled = focused) {
        val keyboardUp = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        focusManager.clearFocus()
        if (!keyboardUp) onBack()
    }
    Box(modifier.onFocusChanged { focused = it.hasFocus }) { content() }
}

/** Scrollable content and wrapping actions also fit enlarged text and a visible IME. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdaptiveDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit = {},
    /** An action that is neither confirm nor dismiss (such as Clear), set apart at the start of the button row. */
    neutralButton: (@Composable () -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        text = {
            CompositionLocalProvider(
                LocalDialogSlot provides DialogSlot.BODY,
                LocalBottomInset provides null,
                LocalBottomReached provides false
            ) { KeyboardFirstBack(onDismissRequest) {
                // A long body (large text, a short window) fades where it continues, so nothing looks missing.
                val scroll = rememberScrollState()
                Column(Modifier.fadingEdges(scroll, if (LocalDensity.current.fontScale > 1.3f) 48.dp else 32.dp,
                        background = AlertDialogDefaults.containerColor)
                    .verticalScroll(scroll).testTag("dialog-body"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) { text() }
            }
            }
        },
        // Material order, dismiss then confirm at the end; they wrap onto a second line only when they don't fit.
        confirmButton = {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                if (neutralButton != null) {
                    Box(Modifier.weight(1f)) {
                        CompositionLocalProvider(LocalDialogSlot provides DialogSlot.DISMISS) { neutralButton() }
                    }
                }
                CompositionLocalProvider(LocalDialogSlot provides DialogSlot.DISMISS) { dismissButton() }
                CompositionLocalProvider(LocalDialogSlot provides DialogSlot.CONFIRM) { confirmButton() }
            }
        }
    )
}

@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    busy: Boolean = false,
    error: String? = null
) {
    AdaptiveDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text)
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !busy,
                modifier = Modifier.testTag("confirm-button"),
                colors = if (destructive) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                } else ButtonDefaults.textButtonColors()
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("dialog-cancel")) { Text("Cancel") } }
    )
}

@Composable
internal fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    decimal: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    filterNumericInput: Boolean = true,
    // Lets a compact row show one shared message below the fields while each field still exposes its own error.
    errorSemantics: String? = supportingText,
    /** Shown inside the empty field once it's focused, e.g. the target range. */
    placeholder: String? = null,
    /** The value's type: the set entry passes a large numeral style. */
    valueStyle: TextStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
    /** A numeric tile (live set entry): label always on top, the value large beneath, an em dash when empty. */
    tile: Boolean = false
) {
    if (tile) {
        NumberTile(value, onValueChange, label, modifier, decimal, isError, supportingText, imeAction, onDone,
            filterNumericInput, errorSemantics, valueStyle)
        return
    }
    InputField(
        value = value,
        onValueChange = { new -> onValueChange(if (filterNumericInput)
            new.filter { it.isDigit() || (decimal && (it == '.' || it == ',')) } else new) },
        label = label,
        modifier = modifier,
        isError = isError,
        supportingText = supportingText,
        errorSemantics = errorSemantics,
        // A hint, never mistaken for a value: lighter and regular weight.
        placeholder = placeholder?.let { { Text(it, maxLines = 1, style = valueStyle.copy(fontWeight = FontWeight.Normal),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) } },
        textStyle = valueStyle,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() })
    )
}

/**
 * Every typed form field in the app: a filled box with a hairline edge, so where to type shows before it's touched
 * (even on a dialog, whose surface matches the usual fill), and a 2 dp ring on focus or error. The ring wraps the box
 * only: supporting text such as "Last: 79 kg" or an error sits beneath it, outside. Searches keep their own pill.
 */
@Composable
internal fun InputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null,
    errorSemantics: String? = supportingText,
    placeholder: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val interactions = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val fill = tonalFill()
    val ring = when {
        isError -> colors.error
        focused -> accentText()
        else -> idleFieldEdge()
    }
    val ringWidth = if (isError || focused) 2.dp else 1.dp
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = colors.surfaceContainerLowest,
        unfocusedContainerColor = fill,
        errorContainerColor = fill,
        focusedLabelColor = colors.onSurfaceVariant,
        unfocusedLabelColor = colors.onSurfaceVariant,
        cursorColor = accentText()
    )
    val textColor = if (isError) fieldColors.errorTextColor
        else if (focused) fieldColors.focusedTextColor else fieldColors.unfocusedTextColor
    CompositionLocalProvider(LocalTextSelectionColors provides fieldColors.textSelectionColors) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            // The caller's modifier (tag, focus, weight) goes on the field itself, so it is the node that takes text.
            modifier = (if (isError && errorSemantics != null) modifier.semantics { error(errorSemantics) } else modifier)
                .defaultMinSize(minWidth = TextFieldDefaults.MinWidth, minHeight = TextFieldDefaults.MinHeight),
            textStyle = textStyle.merge(TextStyle(color = textColor)),
            cursorBrush = SolidColor(if (isError) fieldColors.errorCursorColor else fieldColors.cursorColor),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
            interactionSource = interactions,
            decorationBox = { inner ->
                TextFieldDefaults.DecorationBox(
                    value = value,
                    innerTextField = inner,
                    enabled = true,
                    singleLine = singleLine,
                    visualTransformation = VisualTransformation.None,
                    interactionSource = interactions,
                    isError = isError,
                    label = { Text(label, maxLines = 2) },
                    placeholder = placeholder,
                    supportingText = supportingText?.let { { Text(it) } },
                    shape = shape,
                    colors = fieldColors,
                    container = {
                        Box(Modifier.background(if (focused) colors.surfaceContainerLowest else fill, shape)
                            .border(ringWidth, ring, shape))
                    }
                )
            }
        )
    }
}

@Composable
internal fun Stepper(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // Above 130% text the label sits over the counter, so it isn't squeezed a word per line beside it.
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Counter(label, value, range, onChange)
        }
    } else Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f))
        Counter(label, value, range, onChange)
    }
}

/**
 * A count as one quiet outlined capsule, − value +, at the end of its row: no fill, light glyphs, the value in the
 * row's own text size. Amber stays for chosen rows and accent values. The capsule is drawn 40 dp tall, but each of its
 * three segments still takes a 48 × 48 dp touch. The value is a polite live region, so each press is spoken.
 */
@Composable
internal fun Counter(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val outline = scheme.outline.copy(alpha = 0.5f)
    Row(
        Modifier.height(48.dp).drawBehind {
            val inset = 4.dp.toPx()
            val stroke = 1.dp.toPx()
            val h = size.height - inset * 2 - stroke
            drawRoundRect(outline, topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, inset + stroke / 2),
                size = androidx.compose.ui.geometry.Size(size.width - stroke, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        },
        // The buttons tuck 6 dp over the value's slot, so the capsule is narrower while each still takes 48 × 48 dp.
        horizontalArrangement = Arrangement.spacedBy((-6).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val glyphs = androidx.compose.material3.IconButtonDefaults.iconButtonColors(contentColor = scheme.onSurfaceVariant)
        androidx.compose.material3.IconButton(onClick = { onChange(value - 1) }, enabled = value > range.first,
            colors = glyphs, modifier = Modifier.size(48.dp)) {
            RebuildIcon(R.drawable.ic_minus, contentDescription = "Fewer $label", modifier = Modifier.size(20.dp))
        }
        Text("$value", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum"),
            color = scheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
            softWrap = false,
            modifier = Modifier.widthIn(min = 40.dp).semantics {
                liveRegion = LiveRegionMode.Polite
                stateDescription = "$value " + label.lowercase().let { if (value == 1) it.removeSuffix("s") else it }
            })
        androidx.compose.material3.IconButton(onClick = { onChange(value + 1) }, enabled = value < range.last,
            colors = glyphs, modifier = Modifier.size(48.dp)) {
            RebuildIcon(R.drawable.ic_plus, contentDescription = "More $label", modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun CheckRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supporting: String? = null,
    tonal: Boolean = false
) {
    val fill = if (checked) MaterialTheme.colorScheme.secondaryContainer else tonalFill()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (tonal) Modifier.clip(MaterialTheme.shapes.medium).background(fill) else Modifier)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(horizontal = if (tonal) 14.dp else 0.dp, vertical = 12.dp),
        // The box sits on the first line, so a long label never floats it to the middle of a paragraph.
        verticalAlignment = Alignment.Top
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Column(Modifier.padding(start = 12.dp)) {
            if (tonal) Text(text, color = MaterialTheme.colorScheme.onSurface)
            else Text(text)
            if (supporting != null) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * One choice of a single-choice group, drawn as a row of a grouped list: tonal rows joined by 2 dp seams, 20 dp corners
 * on the group's ends ([index] of [count]). The chosen row fills amber-tinted, bolds and takes a check, so the choice
 * never rests on colour alone; [locked] swaps the check for a lock. Callers put the rows in a selectableGroup.
 */
@Composable
internal fun RadioRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supporting: String? = null,
    index: Int = 0,
    count: Int = 1,
    locked: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val shape = groupShape(index, count - 1)
    val fill by androidx.compose.animation.animateColorAsState(
        if (selected) scheme.secondaryContainer else tonalFill(), com.rebuild.ui.theme.Motion.colourSpec(),
        label = "choice-fill")
    val dim = if (enabled) 1f else 0.38f
    Row(
        modifier
            .padding(top = if (index > 0) 2.dp else 0.dp)
            .fillMaxWidth()
            .heightIn(min = if (supporting != null) 64.dp else 56.dp)
            .clip(shape)
            .background(fill)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            // Plain ink on the tint: amber text on the dark theme's amber tint reads muddy. The check carries the accent.
            Text(text, style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                color = scheme.onSurface.copy(alpha = dim))
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant.copy(alpha = dim))
            }
        }
        if (selected) RebuildIcon(if (locked) R.drawable.ic_lock else R.drawable.ic_check, contentDescription = null,
            modifier = Modifier.padding(start = 12.dp), tint = scheme.onSecondaryContainer)
    }
}

/** Visible rest-alert limitations with remedies; purely informational, never gates logging. */
@Composable
internal fun PlatformLimitations(
    status: PlatformStatus,
    platform: PlatformActions,
    showAllClear: Boolean = false,
    cardColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    buttonColor: Color? = null
) {
    val issues = buildList<Triple<String, String, () -> Unit>> {
        if (!status.notificationsAllowed) add(
            Triple("Notifications are off, so rest alerts can't appear.", "Allow notifications") { platform.requestNotifications() }
        )
        if (!status.exactAlarmsAllowed) add(
            Triple("Exact alarms are off, so a rest alert may arrive late.", "Allow exact alarms") { platform.requestExactAlarms() }
        )
        if (status.batteryRestricted) add(
            Triple("Battery restrictions may delay rest alerts.", "Battery settings") { platform.openBatterySettings() }
        )
    }
    if (issues.isEmpty()) {
        if (showAllClear) Text("Rest alerts can be delivered on time.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // One card per limitation: what's wrong, and the remedy beside it.
        issues.forEachIndexed { i, (text, label, action) ->
            Column(
                Modifier.fillMaxWidth()
                    .background(cardColor, groupShape(i, issues.lastIndex)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                if (buttonColor != null) {
                    FilledTonalButton(
                        onClick = action,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = buttonColor,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = label }
                    ) { Text(label) }
                } else {
                    SecondaryButton(onClick = action, modifier = Modifier.semantics { contentDescription = label }) { Text(label) }
                }
            }
        }
        Text(
            "You can still log every set; the timer on screen stays accurate.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Flat list row aligned with the screen's content padding (no nested card or inset). A [label] replaces the
 * children's text for screen readers, so a row scrolled almost out of a long list still announces its name.
 */
@Composable
internal fun ListRow(
    headline: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    onClick: (() -> Unit)? = null,
    label: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .then(when {
                label != null -> Modifier.clearAndSetSemantics { contentDescription = label }
                // A row scrolled to a sliver at the viewport's edge drops its clipped-out text from the accessibility
                // tree, leaving a clickable item with nothing to read; its own description stays with it.
                onClick != null -> Modifier.semantics { contentDescription = listOfNotNull(headline, supporting).joinToString(", ") }
                else -> Modifier
            })
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (leading != null) 16.dp else 0.dp)
    ) {
        if (leading != null) leading()
        Column(Modifier.weight(1f)) {
            Text(headline, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailing != null) trailing()
    }
}

/**
 * Round order marker shared by the exercise rail, Today's session and the plan: the exercise's number, or a
 * check once its working-set target is logged. Emphasized marks the exercise the workout opens on or shows.
 * Decorative for screen readers: the surrounding row or heading carries the words.
 */
@Composable
internal fun OrderBadge(number: Int, met: Boolean = false, emphasized: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        met -> colors.tertiaryContainer
        emphasized -> SignalAmber // a small marker, not a large fill: full signal amber in both themes
        LocalDialogSlot.current != DialogSlot.NONE -> colors.surfaceContainer
        else -> colors.surfaceContainerHighest
    }
    // Grows with the text so the number never clips at large font sizes.
    val size = with(LocalDensity.current) { maxOf(24.dp, MaterialTheme.typography.labelMedium.lineHeight.toDp() + 6.dp) }
    // Selecting a pill recolours its disc; a met target is a new disc, faded in over the old one, which never dims.
    val fill by animateColorAsState(background, com.rebuild.ui.theme.Motion.colourSpec(), label = "badge-fill")
    val ink by animateColorAsState(if (emphasized) colors.onPrimaryContainer else colors.onSurfaceVariant,
        com.rebuild.ui.theme.Motion.colourSpec(), label = "badge-ink")
    com.rebuild.ui.theme.FadeInOver(met, Modifier.clearAndSetSemantics {}, label = "order-badge") { done ->
        Box(Modifier.size(size).clip(CircleShape).background(if (done) colors.tertiaryContainer else fill),
            contentAlignment = Alignment.Center) {
            if (done) {
                RebuildIcon(R.drawable.ic_check, contentDescription = null, tint = colors.onTertiaryContainer,
                    modifier = Modifier.size(size * 2 / 3))
            } else {
                Text(
                    "$number",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = ink,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Small calendar block: a short weekday over an optional day number. Screen readers hear [description]
 * (the full weekday or date) instead of the abbreviations.
 */
@Composable
internal fun DayBlock(weekday: String, day: String?, description: String, emphasized: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .widthIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (emphasized) colors.secondaryContainer else colors.surfaceContainerHigh)
            .clearAndSetSemantics { contentDescription = description }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            weekday.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (emphasized) colors.onSecondaryContainer else colors.onSurfaceVariant,
            maxLines = 1
        )
        if (day != null) Text(
            day,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = if (emphasized) colors.onSecondaryContainer else colors.onSurface,
            maxLines = 1
        )
    }
}

/** A card: a lighter (light theme) or raised (dark theme) tonal container, never outlined. */
@Composable
internal fun TonalCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.medium,
    content: @Composable () -> Unit
) {
    // A plain clipped background, not a Surface: a card is no accessibility node of its own.
    Box(modifier.fillMaxWidth().clip(shape).background(color)) {
        CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides contentColorFor(color)) { content() }
    }
}

/** Where a session stands, as one segment per exercise: done, current or still to do. */
internal enum class TrackState { DONE, CURRENT, PENDING }

/**
 * A segmented bar, one segment per exercise. Done segments are green, the current one is signal amber, the rest
 * neutral; [description] carries the same facts for screen readers, so colour is never the only signal.
 */
@Composable
internal fun SessionTrack(states: List<TrackState>, description: String, modifier: Modifier = Modifier) {
    if (states.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().height(6.dp).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        states.forEach { state ->
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(
                    when (state) {
                        TrackState.DONE -> colors.tertiary
                        // A mark, not a fill: full signal amber in both themes.
                        TrackState.CURRENT -> SignalAmber
                        TrackState.PENDING -> colors.outlineVariant
                    }
                )
            )
        }
    }
}

/**
 * Stat tiles side by side at equal height. Above 130% font scale they stack full width instead, so each caption
 * stays whole rather than being cut mid-word in a third of the screen.
 */
@Composable
internal fun StatTiles(modifier: Modifier = Modifier, tiles: @Composable (tile: Modifier) -> Unit) {
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** A number the reader looks for, large and condensed, over a short caption. */
@Composable
internal fun StatTile(
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    spoken: String = "$value $caption"
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(if (emphasized) colors.secondaryContainer else colors.surfaceContainerHigh)
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // Label on top, value beneath: the same anatomy as the entry tiles.
        Text(caption, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            color = if (emphasized) colors.onSecondaryContainer else colors.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.displaySmall,
            color = if (emphasized) colors.onSecondaryContainer else colors.onSurface, maxLines = 1)
    }
}

/** A grouped list's row shape: 20 dp outer corners on the first and last rows, 4 dp where rows meet. */
internal fun groupShape(index: Int, lastIndex: Int): androidx.compose.ui.graphics.Shape {
    val outer = 20.dp
    val inner = 4.dp
    return androidx.compose.foundation.shape.RoundedCornerShape(
        topStart = if (index == 0) outer else inner, topEnd = if (index == 0) outer else inner,
        bottomStart = if (index == lastIndex) outer else inner, bottomEnd = if (index == lastIndex) outer else inner
    )
}

/**
 * A filter or toggle chip filled with tone instead of outlined: neutral when off, amber-tinted with a check when on.
 */
@Composable
internal fun TonalChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    com.rebuild.ui.theme.NoPressFlash { androidx.compose.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = CircleShape,
        border = null,
        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
            containerColor = tonalFill(),
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    ) }
}

/**
 * Content scrolling past the top or bottom of a page fades out over 24 dp instead of being sliced by a hard edge
 * (under a fixed title above, or the floating rest pill below). Drawing only: layout and semantics are unchanged.
 */
internal fun Modifier.fadingEdges(
    scroll: androidx.compose.foundation.ScrollState,
    edge: androidx.compose.ui.unit.Dp = 32.dp,
    /** What the content sits on; a dialog passes its own container colour. */
    background: Color? = null,
    /** A body reaching under the header's glass has no top fade while it does. */
    under: UnderHeader? = null,
    /** A body reaching under the bottom chrome's glass has no bottom fade while it does. */
    underBottom: UnderBottom? = null
): Modifier = composed {
    // Painted over the content in the page colour, with no offscreen layer, so accessibility still sees every row.
    val page = background ?: MaterialTheme.colorScheme.surface
    drawWithContent {
        drawContent()
        // Under the header or bottom chrome the glass's feathered edge is the edge; the fade would only sit hidden behind it.
        val top = if (scroll.canScrollBackward && (under == null || under.px == 0))
            edge.toPx().coerceAtMost(size.height / 4) else 0f
        val bottom = if (scroll.canScrollForward && (underBottom == null || underBottom.px == 0))
            edge.toPx().coerceAtMost(size.height / 4) else 0f
        if (top > 0f) drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(page, page.copy(alpha = 0f)), startY = 0f, endY = top), size = size.copy(height = top))
        if (bottom > 0f) drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(page.copy(alpha = 0f), page), startY = size.height - bottom, endY = size.height),
            topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - bottom), size = size.copy(height = bottom))
    }
}

/** Small, bold, tracked caps for overlines (status, tile captions); the original case is what screen readers hear. */
@Composable
internal fun overlineStyle() = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)

/**
 * A row of a grouped action list (like system settings): an icon in a tonal circle, the label, and a chevron, on a
 * card tone with 20/4 dp corners from [groupShape]. Reads as one button.
 */
@Composable
internal fun GroupedActionRow(
    onClick: () -> Unit,
    @DrawableRes icon: Int,
    index: Int,
    lastIndex: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes trailing: Int = R.drawable.ic_chevron_right,
    /** Spoken name, kept even when the row is scrolled almost out of view and its text is clipped. */
    label: String? = null,
    /** For a row that opens something below it: a chevron that turns as it opens and closes, instead of [trailing]. */
    expanded: Boolean? = null,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(groupShape(index, lastIndex))
            .background(colors.surfaceContainerLowest)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(colors.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            RebuildIcon(icon, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(18.dp))
        }
        androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.labelLarge) { content() }
        if (expanded != null) Chevron(expanded, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        else RebuildIcon(trailing, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

/** A down chevron that turns to point up while [expanded], by Move within, so opening and closing read as one motion. */
@Composable
internal fun Chevron(expanded: Boolean, modifier: Modifier = Modifier,
    tint: Color = androidx.compose.material3.LocalContentColor.current) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (expanded) 180f else 0f,
        com.rebuild.ui.theme.Motion.moveWithinSpec(), label = "chevron")
    RebuildIcon(R.drawable.ic_chevron_down, contentDescription = null, tint = tint,
        modifier = modifier.graphicsLayer { rotationZ = turn })
}

@Composable
private fun NumberTile(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    decimal: Boolean,
    isError: Boolean,
    supportingText: String?,
    imeAction: ImeAction,
    onDone: () -> Unit,
    filterNumericInput: Boolean,
    errorSemantics: String?,
    valueStyle: TextStyle
) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val accentRing = accentText()
    val tileFill = tonalFill()
    val ring = when {
        isError -> colors.error
        focused -> accentRing
        else -> Color.Transparent
    }
    // The caller's modifier (tag, focus, weight) goes on the field itself, so it is the node that takes text.
    run {
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = { new -> onValueChange(if (filterNumericInput)
                new.filter { it.isDigit() || (decimal && (it == '.' || it == ',')) } else new) },
            singleLine = true,
            textStyle = valueStyle.copy(color = colors.onSurface),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(accentRing),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
                imeAction = imeAction
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = modifier
                .heightIn(min = 72.dp)
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    contentDescription = label
                    if (isError && errorSemantics != null) error(errorSemantics)
                },
            decorationBox = { inner ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(if (focused) colors.surfaceContainerLowest else tileFill)
                        .border(2.dp, ring, MaterialTheme.shapes.small)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    // The label is always the overline, so empty and filled tiles share one anatomy.
                    Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Box {
                        if (value.isEmpty() && !focused) Text("—", style = valueStyle, color = colors.onSurfaceVariant.copy(alpha = 0.5f))
                        inner()
                    }
                }
            }
        )
    }
}

/**
 * The amber family as text, lines and chart marks: amber-ink on light surfaces, full signal amber on dark ones (not
 * dark's softened primaryContainer, which is only for fills). Never used as a fill.
 */
@Composable
internal fun accentText(): Color = accentTextFor(MaterialTheme.colorScheme)

internal fun accentTextFor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) SignalAmber else scheme.secondary

/** Surface tone of a neutral floating instrument card (skipped rest, stopwatch): crisp paper in light, elevated charcoal in dark. */
@Composable
internal fun floatingCardFill(): Color = floatingCardFillFor(MaterialTheme.colorScheme)

internal fun floatingCardFillFor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) scheme.surfaceContainerHighest else scheme.surfaceContainerLowest

/** Calm tonal pill fill inside a neutral floating instrument card (Undo, Open). */
@Composable
internal fun floatingCardPillFill(): Color = floatingCardPillFillFor(MaterialTheme.colorScheme)

internal fun floatingCardPillFillFor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) scheme.onSurface.copy(alpha = 0.12f) else scheme.surfaceContainerHigh

/** Physical hover lift when a neutral floating card sits above scrolled page glass rather than inside the workout dock. */
internal fun floatingCardElevation(floatingOverPage: Boolean): Dp = if (floatingOverPage) 4.dp else 0.dp

/** Active rest instrument card fill: warm sunlit amber-wash in light, warm ember-bronze in dark (no drop shadow needed). */
@Composable
internal fun restCardFill(): Color = restCardFillFor(MaterialTheme.colorScheme)

internal fun restCardFillFor(scheme: ColorScheme): Color = scheme.secondaryContainer

/** Primary numeral & headline ink on the active rest card. */
@Composable
internal fun restCardInk(): Color = restCardInkFor(MaterialTheme.colorScheme)

internal fun restCardInkFor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) scheme.onSurface else scheme.onSecondaryContainer

/** Harmonized muted ink for alert limitations and utility icons on the active rest card. */
@Composable
internal fun restCardMutedInk(): Color = restCardMutedInkFor(MaterialTheme.colorScheme)

internal fun restCardMutedInkFor(scheme: ColorScheme): Color =
    scheme.onSecondaryContainer.copy(alpha = 0.78f)

/** Tactile tonal keycap fill & ink carved from the active rest card for the `+30 s` pill button. */
@Composable
internal fun restAddPillFill(): Color = restAddPillFillFor(MaterialTheme.colorScheme)

internal fun restAddPillFillFor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) scheme.onSecondaryContainer.copy(alpha = 0.16f)
    else scheme.onSecondaryContainer.copy(alpha = 0.11f)

@Composable
internal fun restAddPillContent(): Color = restAddPillContentFor(MaterialTheme.colorScheme)

internal fun restAddPillContentFor(scheme: ColorScheme): Color = scheme.onSecondaryContainer

/** Deep ink tactile keycap fill & ink for the active rest bar's `Skip` pill button (mirrors RestAlarmBar's ink Stop). */
@Composable
internal fun restSkipPillFill(): Color = restSkipPillFillFor(MaterialTheme.colorScheme)

internal fun restSkipPillFillFor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) scheme.surfaceContainerLow else scheme.onSecondaryContainer

@Composable
internal fun restSkipPillContent(): Color = restSkipPillContentFor(MaterialTheme.colorScheme)

internal fun restSkipPillContentFor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) scheme.onSurface else scheme.secondaryContainer

/** Active rest card's 4 dp inset progress rail fill (>= 3:1 graphical contrast on secondaryContainer in both themes). */
@Composable
internal fun restRailFill(): Color = restRailFillFor(MaterialTheme.colorScheme)

internal fun restRailFillFor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) SignalAmber else Color(0xFFB56E00)

/** Quiet regular-weight eyebrow for floating timer bars ("Rest · alerts may be late", "Rest over", stopwatch name). */
@Composable
internal fun instrumentEyebrowStyle(): TextStyle =
    MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Normal,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    )

/** Track behind the active rest card's 4 dp inset progress rail. */
@Composable
internal fun restRailTrack(): Color = restRailTrackFor(MaterialTheme.colorScheme)

internal fun restRailTrackFor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) scheme.onSecondaryContainer.copy(alpha = 0.22f)
    else scheme.onSecondaryContainer.copy(alpha = 0.16f)

/** A logged set's value in the ledger: condensed and large, the same for single sets and sets with drops. */
@Composable
internal fun ledgerValueStyle(): TextStyle = MaterialTheme.typography.displaySmall.copy(fontSize = 24.sp, lineHeight = 28.sp)

/**
 * A ledger value on one line: at [style] when it fits, otherwise a step smaller, down to [minScale] of its size. Only
 * if even that won't fit does it wrap, so nothing is ever cut off. "42.5 kg/DB × 10" in a half-width cell, or at a
 * larger font size, reads as one value instead of breaking into "42.5 kg/DB" over "× 10".
 */
@Composable
internal fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    color: Color = Color.Unspecified,
    minScale: Float = 0.6f
) = FitText(androidx.compose.ui.text.AnnotatedString(text), style, modifier, fontWeight, color, minScale)

@Composable
internal fun FitText(
    text: androidx.compose.ui.text.AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    color: Color = Color.Unspecified,
    minScale: Float = 0.6f
) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val fontScale = LocalDensity.current.fontScale
    val styled = if (fontWeight != null) style.copy(fontWeight = fontWeight) else style
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val fitted = remember(text, styled, width, minScale, measurer, fontScale) {
            if (!constraints.hasBoundedWidth) return@remember styled
            var scale = 1f
            while (scale > minScale &&
                measurer.measure(text, styled.scaled(scale), maxLines = 1, softWrap = false).size.width > width) {
                scale -= 0.05f
            }
            styled.scaled(scale.coerceAtLeast(minScale))
        }
        Text(text, style = fitted, color = color)
    }
}

private fun TextStyle.scaled(scale: Float): TextStyle =
    if (scale >= 1f) this else copy(fontSize = fontSize * scale, lineHeight = lineHeight * scale)

/**
 * The container every logged row in the ledger shares: a card-toned rounded row whose edit action is a pencil in a
 * tonal circle at the end.
 */
@Composable
internal fun LoggedRowEditMark() {
    Box(Modifier.testTag("edit-mark").size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center) {
        RebuildIcon(R.drawable.ic_pencil, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp))
    }
}

/** Where a [TextButton] is drawn decides its look: dialog actions are pills, screen text buttons stay text. */
internal enum class DialogSlot { NONE, BODY, DISMISS, CONFIRM }

/**
 * The fill of a tonal control (a number field, a secondary button, a chip): one step up from what it sits on. A dialog
 * is itself surfaceContainerHigh, so inside one the control steps up to surfaceContainerHighest instead of matching
 * the dialog and vanishing until it's touched.
 */
@Composable
internal fun tonalFill(): Color =
    if (LocalDialogSlot.current != DialogSlot.NONE) MaterialTheme.colorScheme.surfaceContainerHighest
    else MaterialTheme.colorScheme.surfaceContainerHigh

/** An empty field's edge, so where to type shows before it's touched; focus and errors draw their own ring. */
@Composable
internal fun idleFieldEdge(): Color = MaterialTheme.colorScheme.outlineVariant
internal val LocalDialogSlot = androidx.compose.runtime.staticCompositionLocalOf { DialogSlot.NONE }

/**
 * The app's text button. On screens it is Material's text button. In a dialog the confirm action is a filled amber
 * pill (red when the caller colours it as an error), and dismiss and in-dialog actions are tonal pills, so every
 * modal uses the same button language as the screens. A red action that isn't the confirm (Delete set, Remove from
 * plan) is an outlined pill with red text: it opens a confirmation, so it stays quiet beside the amber Save instead
 * of being a second, muddy-red fill.
 */
@Composable
internal fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: androidx.compose.material3.ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val destructive = colors.contentColor == scheme.error
    when (LocalDialogSlot.current) {
        // Material's default text colour is primary, an amber fill colour here; on screens it reads as accent text.
        DialogSlot.NONE -> androidx.compose.material3.TextButton(onClick = onClick, modifier = modifier,
            enabled = enabled,
            colors = if (colors.contentColor == scheme.primary) ButtonDefaults.textButtonColors(contentColor = accentText())
                else colors,
            contentPadding = contentPadding, content = content)
        DialogSlot.CONFIRM -> InkPress { androidx.compose.material3.Button(
            onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled,
            colors = if (destructive) ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError)
                else signalButtonColors(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), content = content) }
        DialogSlot.DISMISS, DialogSlot.BODY -> if (destructive) androidx.compose.material3.OutlinedButton(
            onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
            // Full red: a softened edge fell under 3:1 on the light dialog surface, and it's what shows the target.
            border = androidx.compose.foundation.BorderStroke(1.dp,
                if (enabled) scheme.error else scheme.onSurface.copy(alpha = 0.12f)),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
        ) {
            // A label that wraps at large text stays centred in the pill.
            androidx.compose.material3.ProvideTextStyle(androidx.compose.material3.LocalTextStyle.current.copy(
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)) { content() }
        } else FilledTonalButton(
            onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled,
            colors = ButtonDefaults.filledTonalButtonColors(
                // One step above the dialog's own surfaceContainerHigh, so the pill is visible on it.
                containerColor = scheme.surfaceContainerHighest,
                contentColor = scheme.onSurface),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), content = content)
    }
}

/** Main actions: signal amber with ink labels, in both themes. */
@Composable
internal fun signalButtonColors() = ButtonDefaults.buttonColors(
    // Fill: softened on dark.
    containerColor = MaterialTheme.colorScheme.primaryContainer,
    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
)

/**
 * The app's filled button: every main action (Log set, Next, Resume, Start…) is a signal-amber pill with an ink
 * label. Callers that pass their own colours (a destructive red, say) keep them.
 */
@Composable
internal fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: androidx.compose.material3.ButtonColors = signalButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) = InkPress { // a filled pill: an ember press would vanish into the amber
    androidx.compose.material3.Button(onClick = onClick, modifier = modifier, enabled = enabled, colors = colors,
        contentPadding = contentPadding, content = content)
}

/** A row of a grouped list: card tone, 20/4 dp corners from [groupShape], a 2 dp gap above all but the first. */
@Composable
internal fun Modifier.groupedRow(index: Int, lastIndex: Int): Modifier =
    // A shaped background, not a clip: clipping registers the shape as an accessibility node of its own, which on a
    // row scrolled to a sliver is an unnamed strip. Content sits 16 dp in, so nothing needs clipping.
    padding(top = if (index == 0) 0.dp else 2.dp)
        .background(MaterialTheme.colorScheme.surfaceContainerLowest, groupShape(index, lastIndex)).padding(horizontal = 16.dp)


/**
 * A tab inside a pill track (History's Workouts / Exercises / Body). Material's Tab paints its press over the whole
 * cell, a rectangle in its label colour. Here the press is a capsule inset like the selection pill, in the app's
 * ember, and an unselected segment gives a little under the finger, as current segmented controls do. The full cell, at least
 * 48 dp tall, still takes the tap.
 */
@Composable
internal fun PillTab(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    selectedContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    /** Tab for pages; [PillChoice] passes RadioButton for a choice that applies a value. */
    role: Role = Role.Tab,
    enabled: Boolean = true,
    /** More than one line only where the label may wrap (large text in a narrow segment). */
    maxLines: Int = 1,
    /** The label's style: [fittedTabStyle] for a row whose labels must all fit on one line. */
    style: TextStyle = MaterialTheme.typography.titleSmall,
    labelPadding: Dp = 16.dp
) {
    val presses = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by presses.collectIsPressedAsState()
    // Only a tab you're moving to gives under the finger; the selected one keeps its pill's size.
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed && !selected) com.rebuild.ui.theme.Motion.PressScale else 1f,
        com.rebuild.ui.theme.Motion.press(),
        label = "tab-press")
    Box(
        modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, onClick = onClick, enabled = enabled, role = role,
                interactionSource = presses, indication = com.rebuild.ui.theme.FocusHighlight),
        contentAlignment = Alignment.Center
    ) {
        // No press flash: the selection pill already shows the choice; the squish is the only feedback.
        Text(label, style = style, maxLines = maxLines, softWrap = maxLines > 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = if (selected) selectedContentColor else unselectedContentColor,
            modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
                .padding(horizontal = labelPadding, vertical = 8.dp))
    }
}

/**
 * One label style for a row of tabs sharing [width] px equally, each label [padding] in from both sides: [base]
 * when every label fits its share, otherwise all stepped down together (to half at most) so each stays whole on one
 * line and the tabs still match. Line height scales with the size, so the row is as tall as the labels it holds.
 */
@Composable
internal fun fittedTabStyle(labels: List<String>, width: Int, padding: Dp,
    base: TextStyle = MaterialTheme.typography.titleSmall): TextStyle {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val pad = with(density) { (padding * 2).roundToPx() }
    return remember(labels, width, base, pad, measurer, density.fontScale) {
        val room = width / labels.size - pad
        fun widest(scale: Float) = labels.maxOf {
            measurer.measure(it, base.scaled(scale), maxLines = 1, softWrap = false).size.width
        }
        var scale = 1f
        while (scale > 0.5f && widest(scale) > room) scale -= 0.05f
        base.scaled(scale.coerceAtLeast(0.5f))
    }
}

/**
 * A small single choice that applies at once (a set's type), drawn like History's tabs: a tonal pill track with the
 * chosen option as a pill inside it, the same press and the same squish. Options share the width equally; at large
 * text a label wraps to a second line rather than being cut off.
 */
@Composable
internal fun <T> PillChoice(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tag: (T) -> String = { "" }
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(CircleShape)
            .background(tonalFill())
            .selectableGroup()
    ) {
        options.forEach { option ->
            val chosen = option == selected
            // The choice moves by colour in place (no sliding pill: labels wrap at large text), by the Colour rule.
            val pill by androidx.compose.animation.animateColorAsState(
                if (chosen) colors.secondaryContainer else colors.secondaryContainer.copy(alpha = 0f),
                com.rebuild.ui.theme.Motion.colourSpec(), label = "choice-pill")
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.matchParentSize().padding(4.dp).clip(CircleShape).background(pill))
                PillTab(
                    selected = chosen,
                    onClick = { if (!chosen) onSelect(option) },
                    label = label(option),
                    role = Role.RadioButton,
                    enabled = enabled,
                    maxLines = 2,
                    modifier = Modifier.fillMaxSize().testTag(tag(option))
                )
            }
        }
    }
}
