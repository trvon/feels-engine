package dev.fengine.wallpaper.ui.design

import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.LruCache
import android.util.Size as AndroidSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import dev.fengine.wallpaper.smart.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * The component vocabulary. Every screen is composed from these and nothing else at the layout
 * level; Material 3 controls are used directly only inside them. See docs/design-system.md.
 */

/** A scrolling editorial page: page gutter, top breathing room, bottom overscroll space. */
@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) {
    val spec = currentLayoutSpec()
    val focus = LocalFocusManager.current
    CompositionLocalProvider(LocalLayout provides spec) {
        Scaffold { padding ->
            // A tap on empty page space ends editing, which also puts the keyboard away.
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { focus.clearFocus() })
                        },
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier =
                        Modifier.widthIn(max = spec.maxContentWidth)
                            .fillMaxWidth()
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = spec.pageMargin)
                ) {
                    Spacer(Modifier.height(Space.xl))
                    content()
                    Spacer(Modifier.height(Space.xxxl))
                }
            }
        }
    }
}

/** Small caps label above a section. */
@Composable
fun Eyebrow(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.secondary,
        modifier = modifier,
    )
}

/** Section = eyebrow, fixed gap, content, section gap after. */
@Composable
fun Section(
    eyebrow: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (trailing == null) {
            Eyebrow(eyebrow)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Eyebrow(eyebrow)
                trailing()
            }
        }
        Spacer(Modifier.height(Space.eyebrow))
        content()
        Spacer(Modifier.height(Space.section))
    }
}

/** The page's one serif headline, with an optional one-line caption under it. */
@Composable
fun Headline(
    text: String,
    caption: String? = null,
) {
    Text(text, style = MaterialTheme.typography.displaySmall)
    caption?.let {
        Spacer(Modifier.height(Space.sm))
        Caption(it)
    }
}

@Composable
fun Caption(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
fun BodyMuted(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Text-only action; the page has at most one filled button, everything else is this. */
@Composable
fun TextAction(
    label: String,
    onClick: () -> Unit,
) = TextAction(label, enabled = true, onClick = onClick)

@Composable
fun TextAction(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, enabled = enabled) { Text(label) }
}

/** A labelled switch on one line: title on the left, the control on the right. */
@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    /** Why the row is disabled, announced with it ("Needs Motion"). */
    note: String? = null,
) {
    // The whole row is the tap target (label included), announced as one switch.
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = Size.touchTarget)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onChange,
                )
                .then(
                    if (note != null)
                        Modifier.semantics {
                            stateDescription = (if (checked) "On" else "Off") + ", $note"
                        }
                    else Modifier
                )
                .padding(vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f).padding(end = Space.md),
        )
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** One accessibility node per option; the label and supporting text are part of the target. */
@Composable
fun ChoiceRow(
    label: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = Size.touchTarget)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Caption(description)
        }
    }
}

/** Back on the left, a destructive or secondary action on the right. */
@Composable
fun ActionBar(
    leading: Pair<String, () -> Unit>,
    trailing: Pair<String, () -> Unit>? = null,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextAction(leading.first, leading.second)
        trailing?.let { TextAction(it.first, it.second) }
    }
}

/**
 * A group of related actions (e.g. confirm/dismiss pairs). Keeps buttons on one start-aligned row
 * when they fit and wraps cleanly at large text scales without squeezing labels.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActionGroup(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        content()
    }
}

/** A row of single-choice chips; wraps on narrow screens instead of clipping. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChipRow(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = selected == value,
                onClick = { onSelect(value) },
                label = { Text(label) },
            )
        }
    }
}

/**
 * Rounded surface with a title, a body and up to two text actions. Used for status and guidance.
 */
@Composable
fun StatusCard(
    title: String,
    body: String,
    tone: Color = MaterialTheme.colorScheme.surfaceVariant,
    action: Pair<String, () -> Unit>? = null,
    secondaryAction: Pair<String, () -> Unit>? = null,
) {
    Surface(
        color = tone,
        shape = RoundedCornerShape(Radius.card),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(Space.lg)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Space.xs))
            Text(body, style = MaterialTheme.typography.bodyMedium)
            if (action != null || secondaryAction != null) {
                Spacer(Modifier.height(Space.sm))
                ActionGroup {
                    action?.let { TextAction(it.first, it.second) }
                    secondaryAction?.let { TextAction(it.first, it.second) }
                }
            }
        }
    }
}

/**
 * Tiles a page shows before "and N more": a described group can hold thousands, the page scrolls as
 * a column.
 */
const val PhotoGridLimit = 60

/**
 * The photo grid: [LayoutSpec.columns] square tiles per row, every tile the same width. Rows are
 * explicit so a loaded thumbnail's intrinsic size can never change how many tiles share a row
 * (FlowRow breaks lines on intrinsic width, which made a four-photo grid render two half-width
 * tiles). The last row is padded so its tiles stay the same width as a full row.
 */
@Composable
fun PhotoGrid(
    uris: List<String>,
    badge: ((String) -> String?)? = null,
    onRemove: ((String) -> Unit)? = null,
    onClick: ((String) -> Unit)? = null,
    limit: Int = PhotoGridLimit,
) {
    val columns = LocalLayout.current.columns
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Grid.gap),
    ) {
        uris.take(limit).chunked(columns).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Grid.gap),
            ) {
                row.forEach { uri ->
                    PhotoTile(
                        uri = uri,
                        badge = badge?.invoke(uri),
                        onRemove = onRemove?.let { f -> { f(uri) } },
                        onClick = onClick?.let { f -> { f(uri) } },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** One square photo tile with an optional corner badge and remove button. */
@Composable
fun PhotoTile(
    uri: String,
    modifier: Modifier = Modifier,
    badge: String? = null,
    onRemove: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Box(
        modifier =
            modifier
                .aspectRatio(1f)
                .clip(RoundedCornerShape(Radius.tile))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        PhotoImage(uri, Modifier.fillMaxSize(), contentDescription = "Photo")
        badge?.let { Badge(it, Modifier.align(Alignment.BottomStart).padding(Space.sm)) }
        onRemove?.let {
            // A small disc the eye reads as "x", inside a tap target that still meets the 44 dp
            // minimum.
            Box(
                modifier =
                    Modifier.align(Alignment.TopEnd).size(Size.tileAction).clickable(onClick = it),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier.size(Size.tileActionDisc)
                            .background(
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f),
                                CircleShape,
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Remove photo",
                        tint = Color.White,
                        modifier = Modifier.size(Size.tileIcon),
                    )
                }
            }
        }
    }
}

/**
 * A transient choice. COMPACT lane: a bottom sheet. WIDE lane: a centred card of at most
 * [Size.sheetCardWidth], so an unfolded phone never shows a choice stretched across the hinge.
 * Content lays itself out in a column with the page gutter; it must not add its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spec = currentLayoutSpec()
    when (spec.lane) {
        Lane.COMPACT -> {
            ModalBottomSheet(onDismissRequest = onDismiss) {
                Column(
                    modifier =
                        Modifier.verticalScroll(rememberScrollState())
                            .padding(horizontal = spec.pageMargin)
                ) {
                    content()
                    Spacer(Modifier.height(Space.xl))
                }
            }
        }

        Lane.WIDE -> {
            Dialog(onDismissRequest = onDismiss) {
                Surface(
                    shape = RoundedCornerShape(Radius.card),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.widthIn(max = Size.sheetCardWidth).fillMaxWidth(),
                ) {
                    Column(
                        modifier =
                            Modifier.verticalScroll(rememberScrollState())
                                .padding(horizontal = spec.pageMargin, vertical = Space.xl)
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

/** Pill label over imagery. Always white on a scrim so it reads on any photo. */
@Composable
fun Badge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier =
            modifier
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f), CircleShape)
                .padding(horizontal = Space.md, vertical = Space.xs),
    )
}

/** Portrait cover with title and caption, for the group rail. */
@Composable
fun CoverCard(
    title: String,
    caption: String,
    coverUri: String?,
    badge: String?,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.width(LocalLayout.current.coverWidth).clickable(onClick = onClick)) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .aspectRatio(Size.coverAspect)
                    .clip(RoundedCornerShape(Radius.card))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            coverUri?.let { PhotoImage(it, Modifier.fillMaxSize(), contentDescription = null) }
            badge?.let { Badge(it, Modifier.align(Alignment.BottomStart).padding(Space.md)) }
        }
        Spacer(Modifier.height(Space.sm))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Caption(caption)
    }
}

/** The "+" cover that ends the rail. */
@Composable
fun NewCoverCard(
    title: String,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.width(LocalLayout.current.coverWidth).clickable(onClick = onClick)) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .aspectRatio(Size.coverAspect)
                    .clip(RoundedCornerShape(Radius.card))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "+",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Spacer(Modifier.height(Space.sm))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

/** Horizontal rail padding so the last card can scroll clear of the responsive page gutter. */
@Composable fun railPadding(): PaddingValues = PaddingValues(end = LocalLayout.current.pageMargin)

private const val THUMB_CACHE_MAX_BYTES = 16 * 1024 * 1024

private val thumbnailCache =
    object : LruCache<String, ImageBitmap>(THUMB_CACHE_MAX_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.width * value.height * 4).coerceAtLeast(1)
    }

/**
 * Thumbnail loader shared by tiles and covers: ContentResolver.loadThumbnail (API 29+), which the
 * picker and media providers serve without a full decode, backed by a bounded in-memory LRU cache
 * so scrolling and Home <-> Group navigation avoid redundant decodes. A lost grant renders as a
 * plain surface instead of crashing.
 */
@Composable
fun PhotoImage(
    uri: String,
    modifier: Modifier = Modifier,
    contentDescription: String?,
) {
    val context = LocalContext.current
    val cached = thumbnailCache.get(uri)
    val bitmap by
        produceState(initialValue = cached, key1 = uri) {
            if (value != null) return@produceState
            value =
                withContext(Dispatchers.IO) {
                    thumbnailCache.get(uri)
                        ?: run {
                            // The system thumbnail road fails for Google Photos cloud items; decode
                            // a small copy instead.
                            val parsed = uri.toUri()
                            val loaded =
                                loadThumbnail(context.contentResolver, parsed)
                                    ?: runCatching {
                                        Images.decode(context, parsed, THUMB_EDGE).asImageBitmap()
                                    }
                                        .onFailure {
                                            Log.w("PhotoImage", "no thumbnail for $uri", it)
                                        }
                                        .getOrNull()
                            if (loaded != null) thumbnailCache.put(uri, loaded)
                            loaded
                        }
                }
        }
    bitmap?.let {
        Image(
            bitmap = it,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}

private const val THUMB_EDGE = 320

private fun loadThumbnail(
    resolver: ContentResolver,
    uri: Uri,
): ImageBitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q)
        return null // Android 9: the decode fallback below handles it
    return runCatching {
        resolver.loadThumbnail(uri, AndroidSize(THUMB_EDGE, THUMB_EDGE), null).asImageBitmap()
    }
        .getOrNull()
}

/**
 * Single-choice control that respects the compact segment ceiling (at most 3 segments on compact
 * widths so labels never wrap or clip). Uses [ChipRow] for 4+ options in the compact lane and
 * [Segmented] otherwise.
 */
@Composable
fun <T> ChoiceControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.size > 3 && LocalLayout.current.lane == Lane.COMPACT) {
        ChipRow(options = options, selected = selected, onSelect = onSelect, modifier = modifier)
    } else {
        Segmented(options = options, selected = selected, onSelect = onSelect, modifier = modifier)
    }
}

/**
 * One choice out of 2 to 5, as a single-select segmented button row (Material 3: segmented buttons
 * for 2-5 options, short labels that never wrap, not full width on large screens). Material's newer
 * connected button group is not in the stable library yet (material3 1.4.0).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(
        modifier = modifier.fillMaxWidth().widthIn(max = Size.segmentedMaxWidth)
    ) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                modifier = Modifier.heightIn(min = Size.touchTarget),
                // No check icon and tighter letters: three options fit 360 dp; long labels wrap.
                icon = {},
                label = {
                    Text(
                        label,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.1.sp),
                    )
                },
            )
        }
    }
}
