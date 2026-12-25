package com.dreamcast.nativeapp.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button as TvButton
import androidx.tv.material3.ButtonDefaults as TvButtonDefaults
import coil.compose.AsyncImage
import com.dreamcast.nativeapp.*
import com.dreamcast.nativeapp.data.*

/** Reserve the maximum focused bounds even while unfocused, including an antialiasing margin. */
internal fun Modifier.reserveFocusScale(scale: Float): Modifier = layout { measurable, constraints ->
    val edge = 1.dp.roundToPx()
    fun shrink(value: Int) =
        if (value == Constraints.Infinity) value
        else ((value - edge * 2).coerceAtLeast(0) / scale).toInt()
    val child =
        measurable.measure(
            Constraints(
                minWidth = shrink(constraints.minWidth),
                maxWidth = shrink(constraints.maxWidth),
                minHeight = shrink(constraints.minHeight),
                maxHeight = shrink(constraints.maxHeight),
            )
        )
    val width = constraints.constrainWidth(kotlin.math.ceil(child.width * scale).toInt() + edge * 2)
    val height =
        constraints.constrainHeight(kotlin.math.ceil(child.height * scale).toInt() + edge * 2)
    layout(width, height) {
        child.placeRelative((width - child.width) / 2, (height - child.height) / 2)
    }
}

/** Shared shape, palette and focus treatment for every text action in the TV UI. */
@Composable
internal fun GuiButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    /** The main action of a screen: larger and filled with the accent. */
    primary: Boolean = false,
    iconOnly: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val foreground = colors.onSurface
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Expressive shape morph: a pill at rest, squarer when selected or focused.
    // Both animations are read only inside the layer block below: a frame of the morph redraws
    // the button without recomposing it.
    val radius =
        animateDpAsState(
            when {
                pressed -> Expressive.PressedRadius
                focused || selected -> Expressive.FocusRadius
                else -> Expressive.RestRadius
            },
            Expressive.spatialSpring(),
            label = "buttonShape",
        )
    val grow = if (primary) 1.08f else 1.05f
    val scale =
        animateFloatAsState(
            if (pressed) 1.02f else if (focused) grow else 1f,
            Expressive.spatialSpring(),
            label = "buttonScale",
        )
    val accented = primary || selected
    TvButton(
        onClick = onClick,
        modifier =
            modifier
                .onFocusChanged { focused = it.hasFocus }
                // Room for the spring's overshoot, so the neighbours and the edge never cut it.
                .reserveFocusScale(grow + 0.02f)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    shape = RoundedCornerShape(radius.value.coerceAtLeast(0.dp))
                    clip = true
                }
                .heightIn(min = if (primary) 56.dp else 44.dp),
        enabled = enabled,
        interactionSource = interaction,
        contentPadding = contentPadding,
        // The layer above clips to the animated shape.
        shape =
            TvButtonDefaults.shape(
                shape = RectangleShape,
                focusedShape = RectangleShape,
                pressedShape = RectangleShape,
                disabledShape = RectangleShape,
                focusedDisabledShape = RectangleShape,
            ),
        colors =
            TvButtonDefaults.colors(
                containerColor =
                    if (accented) colors.primary
                    else foreground.copy(alpha = if (iconOnly) 0f else 0.14f),
                contentColor = if (accented) colors.onPrimary else foreground,
                focusedContainerColor = foreground,
                focusedContentColor = colors.surface,
            ),
        // The spring above does the scaling.
        scale =
            TvButtonDefaults.scale(focusedScale = 1f, pressedScale = 1f, focusedDisabledScale = 1f),
        content = content,
    )
}

/**
 * A check mark inside a [GuiButton]. It takes the button's text colour, so it stays visible on
 * the light fill of a focused button, where the theme's grey outline would almost vanish.
 */
@Composable
internal fun GuiCheckbox(checked: Boolean) {
    val mark = androidx.tv.material3.LocalContentColor.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    // The tick is the button's fill: the surface colour on a focused button, else onSurface's.
    val tick = if (mark == onSurface) MaterialTheme.colorScheme.surface else onSurface
    Checkbox(
        checked = checked,
        onCheckedChange = null,
        colors =
            CheckboxDefaults.colors(
                checkedColor = mark,
                uncheckedColor = mark,
                checkmarkColor = tick,
            ),
    )
}

@Composable
internal fun Action(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    autofocus: Boolean = false,
    selected: Boolean = false,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(enabled) { if (autofocus && enabled) focus.requestFocus() }
    GuiButton(
        onClick = onClick,
        modifier = modifier.focusRequester(focus),
        enabled = enabled,
        selected = selected,
        primary = primary,
        contentPadding =
            if (primary) PaddingValues(horizontal = 32.dp, vertical = 14.dp)
            else PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        androidx.tv.material3.Text(
            text,
            fontSize = if (primary) 20.sp else 16.sp,
            fontWeight = if (primary) FontWeight.ExtraBold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ErrorState(message: String, retry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(message)
        Action("Повторить", onClick = retry)
    }
}

@Composable
internal fun Loading() {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
internal fun Stale() {
    Text(
        "Нет свежих данных. Показана сохранённая версия.",
        modifier =
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.secondaryContainer, Expressive.CoverShape)
                .padding(12.dp),
    )
}

@Composable
internal fun ChoiceDialog(
    title: String,
    items: List<String>,
    onDismiss: () -> Unit,
    header: (@Composable () -> Unit)? = null,
    /** The current value: marked with ✓ and focused, as in the player menus. */
    selected: Int = -1,
    onSelect: (Int) -> Unit,
) {
    val current = selected.takeIf { it in items.indices }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = current ?: 0)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                header?.invoke()
                FadingLazyColumn(
                    Modifier.heightIn(max = 330.dp),
                    state = list,
                    contentPadding = PaddingValues(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items.size) { index ->
                        Action(
                            if (index == current) "✓  ${items[index]}" else items[index],
                            Modifier.fillMaxWidth(),
                            autofocus = index == (current ?: 0),
                        ) {
                            onSelect(index)
                        }
                    }
                }
            }
        },
        confirmButton = {},
    )
}

/**
 * [ChoiceDialog] over values: each option is a value and its label, [selected] is marked and
 * focused, and the chosen value is passed back, so callers keep no index arithmetic.
 */
@Composable
internal fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) =
    ChoiceDialog(
        title,
        options.map { it.second },
        onDismiss,
        selected = options.indexOfFirst { it.first == selected },
    ) {
        onSelect(options[it].first)
    }

@Composable
internal fun Poster(
    release: Release,
    restoreFocus: Boolean = false,
    onFocused: () -> Unit = {},
    progress: Float? = null,
    isNew: Boolean = false,
    /** An extra line under the card, inside its focus frame (e.g. the episode to continue). */
    caption: String? = null,
    onClick: () -> Unit,
) {
    val artwork = rememberPosterArtwork(release.posterUrl)
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val scale by
        animateFloatAsState(
            if (focused) 1.05f else 1f,
            animationSpec = Expressive.spatialSpring(),
            label = "posterFocus",
        )
    val focusColor = MaterialTheme.colorScheme.onSurface
    LaunchedEffect(Unit) { if (restoreFocus) requester.requestFocus() }
    Column(
        Modifier.fillMaxWidth()
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
                    artwork.focus()
                    onFocused()
                }
            }
            // Focus and bring-into-view track the fixed reserved slot, not the animated layer.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .reserveFocusScale(1.065f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusFrame(focused, focusColor, Expressive.ContainerRadius)
            // The frame's corners are large: keep the cover and the text clear of them.
            .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 10.dp)
    ) {
        Box(
            Modifier.fillMaxWidth()
                .aspectRatio(0.70f)
                .clip(Expressive.CoverShape)
        ) {
            AsyncImage(
                release.posterUrl,
                release.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { artwork.loaded(it.result.drawable) },
                onError = { artwork.failed() },
            )
            if (isNew)
                Text(
                    "Новая серия",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier =
                        Modifier.align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            progress?.let { value ->
                // Watched part of the episode in progress, along the bottom of the cover, inset so
                // the rounded corners do not cut a short bar away.
                Box(
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Box(
                        Modifier.fillMaxHeight()
                            .fillMaxWidth(value.coerceIn(0f, 1f))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
        Column(Modifier.padding(horizontal = 4.dp)) {
            PosterTitle(release.title, focused)
            val details =
                listOfNotNull(
                        release.type.takeIf(String::isNotEmpty),
                        release.year.takeIf { it > 0 }?.toString(),
                        release.currentEpisodes.takeIf { it > 0 }?.let { "$it сер." },
                    )
                    .joinToString(" • ")
            // Watch history keeps only the title and cover; no empty line under them.
            if (details.isNotEmpty())
                Text(
                    details,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                )
            caption?.let {
                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/**
 * The card title in a two-line slot, so the cards in a row stay aligned. A title longer than two
 * lines ends with an ellipsis; while the card has focus it becomes one line that scrolls, so the
 * whole title can be read without the card changing size.
 */
@Composable
private fun PosterTitle(title: String, focused: Boolean) {
    val style = MaterialTheme.typography.titleSmall
    var overflows by remember(title) { mutableStateOf(false) }
    val slot = with(LocalDensity.current) { (style.lineHeight * 2).toDp() }
    Box(Modifier.padding(top = 6.dp).fillMaxWidth().heightIn(min = slot)) {
        if (focused && overflows)
            Text(
                title,
                maxLines = 1,
                style = style,
                modifier =
                    Modifier.basicMarquee(
                        iterations = Int.MAX_VALUE,
                        initialDelayMillis = 700,
                        repeatDelayMillis = 1500,
                    ),
            )
        else
            Text(
                title,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = style,
                onTextLayout = { if (!focused) overflows = it.hasVisualOverflow },
            )
    }
}

/**
 * The focus frame of image cards (posters, the home banner): drawn only while [focused], so the
 * other cards need no border or clip layer.
 */
internal fun Modifier.focusFrame(focused: Boolean, color: Color, radius: Dp): Modifier =
    drawWithContent {
        drawContent()
        if (focused) {
            val stroke = 3.dp.toPx()
            drawRoundRect(
                color,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(radius.toPx() - stroke / 2),
                style = Stroke(stroke),
            )
        }
    }

/**
 * A menu list whose edges fade while there is more beyond them. Scrolling keeps the focused row
 * clear of the fade, so it is never dimmed.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FadingLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: LazyListScope.() -> Unit,
) {
    val density = LocalDensity.current
    val spec = remember(density) { VisibleItemScrollSpec(with(density) { (FADE + 4.dp).toPx() }) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyColumn(
            modifier.fadingEdges(state, FADE),
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}

private val FADE = 28.dp

/**
 * Fades the edge of a scrolling menu while there is more beyond it, so a partly shown row reads
 * as "scroll on" and not as a button cut in half.
 */
private fun Modifier.fadingEdges(state: ScrollableState, length: Dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val edge = length.toPx()
            if (state.canScrollBackward)
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black),
                        startY = 0f,
                        endY = edge,
                    ),
                    size = Size(size.width, edge),
                    blendMode = BlendMode.DstIn,
                )
            if (state.canScrollForward)
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Black, Color.Transparent),
                        startY = size.height - edge,
                        endY = size.height,
                    ),
                    topLeft = Offset(0f, size.height - edge),
                    size = Size(size.width, edge),
                    blendMode = BlendMode.DstIn,
                )
        }

/**
 * A horizontal row whose cards are sized so exactly [perScreen] fit the screen width: the last
 * visible card is never cut off at the edge, the rest come into view whole while scrolling.
 */
@Composable
internal fun <T> FittedRow(
    items: List<T>,
    perScreen: Int,
    key: (T) -> Any,
    content: @Composable (T) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 16.dp
        val edge = 6.dp
        val width = (maxWidth - edge * 2 - gap * (perScreen - 1)) / perScreen
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(gap),
            contentPadding = PaddingValues(edge),
        ) {
            items(items, key = key) { item -> Box(Modifier.width(width)) { content(item) } }
        }
    }
}
