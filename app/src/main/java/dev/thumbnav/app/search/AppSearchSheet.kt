package dev.thumbnav.app.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AppSearchSheet(
    directory: SearchDirectory?,
    usageAllowed: Boolean,
    pinned: Set<String>,
    onDismiss: () -> Unit,
    onUsage: () -> Unit,
    onLaunch: (String) -> Unit,
    onPin: (String) -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) darkColorScheme(
        primary = Color(0xFF9ADACA), surface = Color(0xFF202429), onSurface = Color(0xFFF3F5F3),
    ) else lightColorScheme(
        primary = Color(0xFF21695E), surface = Color(0xFFF8F9F9), onSurface = Color(0xFF22292D),
    )
    val corner = if (LocalConfiguration.current.smallestScreenWidthDp >= 720) 40.dp else 32.dp
    var query by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    BackHandler(onBack = onDismiss)

    MaterialTheme(colorScheme = colors) {
        BoxWithConstraints(Modifier.fillMaxSize().imePadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            val maxSheet = maxHeight * 0.86f
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (dark) .43f else .24f))
                .clickable(onClickLabel = "关闭应用搜索", onClick = onDismiss))
            AnimatedVisibility(
                shown, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(220)) { it },
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(max = maxSheet)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                waitForUpOrCancellation()
                            }
                        },
                    shape = RoundedCornerShape(topStart = corner, topEnd = corner),
                    color = colors.surface,
                ) {
                    Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.align(Alignment.CenterHorizontally).size(60.dp, 4.dp)
                            .background(colors.onSurface.copy(alpha = .23f), RoundedCornerShape(2.dp)))
                        SearchHeader(query, { query = it }, dark, onDismiss)
                        HorizontalDivider(color = colors.onSurface.copy(alpha = .07f))
                        SearchGrid(directory, usageAllowed, pinned, query, onUsage, onLaunch, onPin,
                            modifier = Modifier.weight(1f, fill = false))
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHeader(query: String, onQuery: (String) -> Unit, dark: Boolean, onDismiss: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicTextField(
            value = query, onValueChange = onQuery, modifier = Modifier.weight(1f)
                .semantics { contentDescription = "搜索应用" },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = color, fontSize = 16.sp),
            singleLine = true, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            decorationBox = { input ->
                Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().height(36.dp).background(
                        if (dark) Color.White.copy(.10f) else Color.Black.copy(.05f), RoundedCornerShape(8.dp),
                    ))
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(20.dp)) {
                            drawCircle(color.copy(.68f), size.minDimension * .30f, center * .8f, style = Stroke(1.7.dp.toPx()))
                            drawLine(color.copy(.68f), Offset(size.width * .61f, size.height * .61f),
                                Offset(size.width * .86f, size.height * .86f), 1.7.dp.toPx(), StrokeCap.Round)
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) Text("搜索应用", color = color.copy(alpha = .66f), fontSize = 16.sp)
                            input()
                        }
                        if (query.isNotEmpty()) TextButton(onClick = { onQuery("") }) { Text("清除") }
                        else Spacer(Modifier.width(12.dp))
                    }
                }
            },
        )
        TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("取消") }
    }
}

@Composable
private fun SearchGrid(
    directory: SearchDirectory?, usageAllowed: Boolean, pinned: Set<String>, query: String,
    onUsage: () -> Unit, onLaunch: (String) -> Unit, onPin: (String) -> Unit, modifier: Modifier = Modifier,
) {
    val items = directory?.apps.orEmpty()
    val byId = remember(items) { items.associateBy(SearchApp::packageName) }
    val matches = remember(items, query) {
        if (query.isBlank()) emptyList() else items.mapNotNull { app ->
            app.terms.score(query.trim())?.let { it to app }
        }.sortedBy { it.first }.map { it.second }
    }
    val gridState = rememberLazyGridState()
    LaunchedEffect(query) { gridState.scrollToItem(0) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = ((maxWidth - 32.dp) / 88.dp).toInt().coerceAtLeast(2)
        val rows = remember(items, pinned, directory?.used, usageAllowed, columns) {
            rankApps(items.map(SearchApp::packageName), pinned, directory?.used.takeIf { usageAllowed }.orEmpty(), columns)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (query.isBlank()) {
                if (rows.frequent.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SearchSection("常用应用") }
                    items(rows.frequent.mapNotNull(byId::get), key = { "frequent-${it.packageName}" }) {
                        SearchTile(it, it.packageName in pinned, onLaunch, onPin)
                    }
                }
                if (rows.recent.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SearchSection("最近使用") }
                    items(rows.recent.mapNotNull(byId::get), key = { "recent-${it.packageName}" }) {
                        SearchTile(it, false, onLaunch, onPin)
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text("长按应用可置顶或取消置顶", style = MaterialTheme.typography.bodySmall)
                        if (usageAllowed) {
                            Text("排序使用已读取的近七天记录。系统保留不足七天时，结果可能不完整。",
                                style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text("开启使用情况访问后，可在本机显示常用和最近使用的应用。",
                                style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = onUsage) { Text("开启使用情况访问") }
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { SearchSection("全部应用") }
            }
            val display = if (query.isBlank()) items else matches
            if (display.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(when {
                    directory == null -> "正在读取应用"
                    query.isNotBlank() -> "没有匹配的应用"
                    else -> "没有可启动的应用"
                }, Modifier.fillMaxWidth().padding(vertical = 28.dp), textAlign = TextAlign.Center)
            }
            items(display, key = { "app-${it.packageName}" }) {
                SearchTile(it, it.packageName in pinned, onLaunch, onPin)
            }
        }
    }
}

@Composable
private fun SearchSection(name: String) {
    Text(name, Modifier.padding(start = 8.dp, top = 8.dp, bottom = 5.dp), style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun SearchTile(app: SearchApp, pinned: Boolean, launch: (String) -> Unit, pin: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 92.dp).combinedClickable(
            onClick = { launch(app.packageName) },
            onLongClickLabel = if (pinned) "取消置顶" else "置顶",
            onLongClick = { pin(app.packageName) },
        ).padding(horizontal = 5.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            Image(app.icon, contentDescription = null, modifier = Modifier.size(44.dp))
            if (pinned) Box(Modifier.align(Alignment.TopEnd).size(8.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                .semantics { contentDescription = "已置顶" })
        }
        Text(app.label, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
