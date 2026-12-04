package app.nooklings.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import app.nooklings.ui.art.pic
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.nooklings.R
import app.nooklings.ui.theme.C
import app.nooklings.ui.theme.T
import kotlin.math.roundToInt

/** A rounded paper or wood plate with a soft rim and a soft shadow under it. */
fun Modifier.plate(fill: Color, radius: Dp = 14.dp, rim: Color = Color(0x33000000), shadow: Boolean = true, pressed: Boolean = false): Modifier = drawBehind {
    val r = CornerRadius(radius.toPx())
    if (shadow && !pressed) drawRoundRect(Color(0x40000000), Offset(0f, 2.dp.toPx()), size, r)
    drawRoundRect(fill, cornerRadius = r)
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .14f), Color.Transparent, Color.Black.copy(alpha = .06f))), cornerRadius = r)
    drawRoundRect(rim, cornerRadius = r, style = Stroke(1.dp.toPx()))
}

/** The painted boards behind every screen, tiled and dimmed to the evening. */
@Composable
fun Modifier.planks(dark: Float = .45f): Modifier {
    val img = pic(R.drawable.bg_planks)
    val brush = remember(img) { ShaderBrush(ImageShader(img, TileMode.Repeated, TileMode.Repeated)) }
    return drawBehind {
        drawRect(C.wood)
        drawRect(brush, alpha = .9f)
        drawRect(C.night, alpha = dark)
    }
}

/** A note on paper: cream with a thin lingonberry line inside. */
fun Modifier.sayBox(fill: Color = C.paper): Modifier = drawBehind {
    val r = CornerRadius(14.dp.toPx())
    drawRoundRect(Color(0x40000000), Offset(0f, 2.dp.toPx()), size, r)
    drawRoundRect(fill, cornerRadius = r)
    val i = 4.dp.toPx()
    drawRoundRect(C.crim.copy(alpha = .55f), Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i), CornerRadius(10.dp.toPx()), style = Stroke(1.dp.toPx()))
}

/** A dark wooden tray for slots and tiles. */
fun Modifier.tray(edge: Color = Color(0x26FFFFFF)): Modifier = drawBehind {
    val r = CornerRadius(16.dp.toPx())
    drawRoundRect(C.woodD.copy(alpha = .86f), cornerRadius = r)
    drawRoundRect(edge, cornerRadius = r, style = Stroke(1.dp.toPx()))
}

@Composable
fun Panel(modifier: Modifier = Modifier, fill: Color = C.paper, onClick: (() -> Unit)? = null, padding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp), content: @Composable ColumnScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        modifier.plate(fill, pressed = pressed && onClick != null)
            .then(if (onClick != null) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** A lodger says something. */
@Composable
fun Says(text: String, modifier: Modifier = Modifier, who: String? = null) {
    Column(modifier.fillMaxWidth().sayBox().padding(horizontal = 14.dp, vertical = 10.dp)) {
        if (who != null) Text(who, style = T.Small.copy(color = C.crim))
        Text(text, style = T.Say)
    }
}

enum class Kind { BRASS, CRIM, PALE, WOOD }

@Composable
fun NookButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: Kind = Kind.BRASS, enabled: Boolean = true, small: Boolean = false, icon: Int? = null) {
    val (fill, ink) = when (kind) {
        Kind.BRASS -> C.brass to C.ink
        Kind.CRIM -> C.crim to C.paper
        Kind.PALE -> C.paper to C.ink
        Kind.WOOD -> C.woodL to C.paper
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val a = if (enabled) 1f else .45f
    Row(
        modifier
            .graphicsLayer { val k = if (pressed) .97f else 1f; scaleX = k; scaleY = k; alpha = a }
            .plate(fill, radius = if (small) 12.dp else 16.dp, pressed = pressed)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .heightIn(min = if (small) 38.dp else 50.dp)
            .padding(horizontal = if (small) 12.dp else 16.dp, vertical = if (small) 6.dp else 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, if (small) 22.dp else 28.dp); Spacer(Modifier.width(8.dp)) }
        Text(text, style = (if (small) T.Small.copy(fontWeight = FontWeight.SemiBold) else T.Button).copy(color = ink), textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** A painted icon from the sheet. */
@Composable
fun Icon(id: Int, size: Dp = 28.dp, modifier: Modifier = Modifier) =
    Image(pic(id), null, modifier.size(size), filterQuality = FilterQuality.High)

/** A choice chip; [color] paints it as a genre plate when on. */
@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color? = null, dark: Boolean = false) {
    val fill = when { on -> color ?: C.brass; dark -> C.woodL; else -> C.paperD }
    val ink = when { on && color != null -> C.paper; on -> C.ink; dark -> C.paper; else -> C.ink }
    Text(text, style = T.Small.copy(color = ink), maxLines = 1,
        modifier = modifier.plate(fill, radius = 18.dp, shadow = false).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp))
}

/** A small plate with a label. */
@Composable
fun Plate(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(text, style = T.Small.copy(color = C.paper), modifier = modifier.plate(color, radius = 10.dp, shadow = false).padding(horizontal = 8.dp, vertical = 3.dp))
}

/** A status pill on tiles. */
@Composable
fun Pill(text: String, fill: Color, ink: Color) {
    Text(text, style = T.Small.copy(color = ink), modifier = Modifier.plate(fill, radius = 8.dp, shadow = false).padding(horizontal = 6.dp, vertical = 1.dp), maxLines = 1)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Flow(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) =
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)

/** A text field on paper. */
@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, style: TextStyle = T.Body, single: Boolean = true, onDone: (() -> Unit)? = null) {
    BasicTextField(value, onChange, modifier.fillMaxWidth().plate(C.paper, shadow = false), textStyle = style, singleLine = single, minLines = if (single) 1 else 4, cursorBrush = SolidColor(C.ink),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = if (onDone != null) ImeAction.Search else ImeAction.Default),
        keyboardActions = KeyboardActions(onSearch = { onDone?.invoke() }),
        decorationBox = { inner -> Box(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) { if (value.isEmpty()) Text(hint, style = style.copy(color = C.muted)); inner() } })
}

/**
 * A paper sheet from the bottom over a dim layer: a grab bar and a close cross on top; tap outside,
 * swipe down, or back closes it.
 */
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onDismiss)
    val closeLabel = stringResource(R.string.close)
    Box(Modifier.fillMaxSize().background(Color(0xB00A0C1C)).clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss).imePadding(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().widthIn(max = 560.dp).heightIn(max = 760.dp)
                .drawBehind { val r = CornerRadius(24.dp.toPx()); drawRoundRect(C.paper, size = Size(size.width, size.height + r.x), cornerRadius = r) }
                .clickable(remember { MutableInteractionSource() }, null) {}
                .pointerInput(Unit) { var dy = 0f; detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = { if (dy > 120) onDismiss() }) { _, d -> dy += d } }
                .navigationBarsPadding(),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Box(Modifier.align(Alignment.TopCenter).width(44.dp).height(5.dp).plate(C.paperD, radius = 3.dp, rim = Color.Transparent, shadow = false))
                Box(Modifier.align(Alignment.TopEnd).padding(end = 6.dp).size(40.dp).clickable(onClick = onDismiss).semantics { contentDescription = closeLabel }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(16.dp)) {
                        val w = 2.dp.toPx()
                        drawLine(C.muted, Offset.Zero, Offset(size.width, size.height), w, StrokeCap.Round)
                        drawLine(C.muted, Offset(size.width, 0f), Offset(0f, size.height), w, StrokeCap.Round)
                    }
                }
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

/** A full-screen page over the tabs with a back arrow. */
@Composable
fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().planks().clickable(remember { MutableInteractionSource() }, null) {}.imePadding()) {
        Row(Modifier.fillMaxWidth().background(C.woodD.copy(alpha = .7f)).statusBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(20.dp)) {
                    val w = 2.5.dp.toPx()
                    drawLine(C.brass, Offset(size.width * .65f, size.height * .15f), Offset(size.width * .3f, size.height * .5f), w, StrokeCap.Round)
                    drawLine(C.brass, Offset(size.width * .3f, size.height * .5f), Offset(size.width * .65f, size.height * .85f), w, StrokeCap.Round)
                }
            }
            Spacer(Modifier.width(4.dp))
            Text(title, style = T.Title.copy(color = C.brass), modifier = Modifier.weight(1f), maxLines = 1)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun Gap(h: Dp = 8.dp) = Spacer(Modifier.height(h))

/** A section label on wood. */
@Composable
fun Section(text: String, note: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
        Text(text, style = T.Heading.copy(color = C.brass))
        if (note != null) Text("  $note", style = T.Small.copy(color = C.paperD))
    }
}

