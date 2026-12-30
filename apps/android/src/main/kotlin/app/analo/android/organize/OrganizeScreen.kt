package app.analo.android.organize

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.AnaloTextField
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import app.analo.domain.layout.CatalogKind
import kotlinx.coroutines.delay

/**
 * "Organize": the administrator's global layer over the catalog. Tabs for Live / Movies / Series; a list of categories
 * (OK toggles show/hide, "Open" enters it); inside a category its channels or titles can be hidden, moved and (live)
 * renumbered. Hidden content disappears for every profile. Everything is D-pad driven; moving uses OK to pick up,
 * UP/DOWN to move and OK to drop. The list is lazy, so thousands of rows stay cheap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrganizeScreen(vm: OrganizeViewModel, onExit: () -> Unit, modifier: Modifier = Modifier) {
    val s by vm.state.collectAsState()
    val inside = s.category != null
    val dialogOpen = s.numberEdit != null || s.pendingSwap != null
    BackHandler(enabled = true) { if (!vm.back()) onExit() }

    // The row that had focus is remembered so closing a dialog puts the user back where they were.
    var focusedRaw by remember { mutableStateOf<String?>(null) }
    var restoreRaw by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(dialogOpen) { if (dialogOpen) restoreRaw = focusedRaw }

    val listState = rememberLazyListState()
    LaunchedEffect(s.kind, s.category?.id) { listState.scrollToItem(0) }

    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp, vertical = 8.dp)
            .onPreviewKeyEvent { e ->
                val moving = s.moving
                if (moving == null || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> { vm.moveBy(-1); true }
                    Key.DirectionDown -> { vm.moveBy(1); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { vm.stopMove(); true }
                    else -> false
                }
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Nothing behind a dialog may take focus, so the header is not composed while one is open.
        if (!dialogOpen) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(stringResource(R.string.organize_title), style = AnaloTheme.typography.sectionTitle)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Tab(CatalogKind.Live, s.kind, R.string.nav_live_tv, vm)
                Tab(CatalogKind.Movies, s.kind, R.string.menu_movies, vm)
                Tab(CatalogKind.Series, s.kind, R.string.menu_series, vm)
            }
        }
        }

        if (s.moving != null) {
            BasicText(stringResource(R.string.organize_moving_hint), style = AnaloTheme.typography.body.copy(color = AnaloTheme.colors.accent))
        }

        if (s.loading) {
            BasicText(stringResource(R.string.organize_loading), style = AnaloTheme.typography.bodySecondary)
        } else if (dialogOpen) {
            // The list is not composed while a dialog is open, so focus cannot leak behind it. Its scroll state is kept.
            Box(Modifier.fillMaxSize())
        } else {
            val restore = remember { FocusRequester() }
            val first = remember { FocusRequester() }
            LaunchedEffect(restoreRaw, s.kind, s.category?.id) {
                val target = restoreRaw
                repeat(10) {
                    val ok = runCatching { (if (target != null) restore else first).requestFocus() }.getOrDefault(false)
                    if (ok) { if (target != null) restoreRaw = null; return@LaunchedEffect }
                    delay(100)
                }
            }
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
                // The controls scroll with the list, so the rows get the whole screen once the user moves down.
                item(key = "controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (s.category == null) {
                            BasicText(stringResource(R.string.organize_intro), style = AnaloTheme.typography.bodySecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ConfirmButton(stringResource(R.string.organize_reset_order), stringResource(R.string.organize_confirm_again), vm::resetOrder)
                                ConfirmButton(stringResource(R.string.organize_reset_all), stringResource(R.string.organize_confirm_again), vm::resetSection)
                            }
                        } else {
                            BasicText(s.category!!.name, style = AnaloTheme.typography.screenTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AnaloButton(stringResource(R.string.organize_all_categories), vm::closeCategory, minHeight = 48.dp)
                                AnaloButton(stringResource(R.string.organize_show_all), { vm.setAllInCategory(false) }, minHeight = 48.dp)
                                AnaloButton(stringResource(R.string.organize_hide_all), { vm.setAllInCategory(true) }, minHeight = 48.dp)
                                if (s.kind == CatalogKind.Live) AnaloButton(stringResource(R.string.organize_sort_number), vm::sortOpenCategoryByNumber, minHeight = 48.dp)
                                ConfirmButton(stringResource(R.string.organize_reset_category), stringResource(R.string.organize_confirm_again), vm::resetOrder)
                            }
                            AnaloTextField(stringResource(R.string.organize_filter), s.filter, vm::setFilter, keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
                        }
                    }
                }
                if (!inside) {
                    items(s.categories, key = { it.id.value }) { row ->
                        val raw = row.id.value
                        val mine = Modifier
                            .let { if (raw == restoreRaw) it.focusRequester(restore) else it }
                            .let { if (row == s.categories.first() && restoreRaw == null) it.focusRequester(first) else it }
                        OrganizeRow(
                            title = row.name,
                            detail = stringResource(R.string.organize_count, row.shown, row.total),
                            check = row.check,
                            moving = s.moving == raw,
                            onToggle = { vm.toggleCategory(row.id) },
                            mainModifier = mine.onFocusChanged { if (it.isFocused) focusedRaw = raw },
                            actions = {
                                AnaloButton(stringResource(R.string.organize_open), { vm.openCategory(row.id) }, minHeight = 48.dp, modifier = Modifier.onFocusChanged { if (it.isFocused) focusedRaw = raw })
                                if (s.moving == null || s.moving == raw) MoveButton(s.moving == raw, { vm.startMove(raw) }, { vm.stopMove() }) { focusedRaw = raw }
                            },
                        )
                    }
                } else {
                    items(s.items, key = { it.id.value }) { row ->
                        val raw = row.id.value
                        val mine = Modifier
                            .let { if (raw == restoreRaw) it.focusRequester(restore) else it }
                            .let { if (row == s.items.first() && restoreRaw == null) it.focusRequester(first) else it }
                        OrganizeRow(
                            title = row.title,
                            detail = row.number?.let { stringResource(R.string.channel_number_format, it) }.orEmpty(),
                            check = if (row.hidden) CheckState.None else CheckState.All,
                            moving = s.moving == raw,
                            onToggle = { vm.toggleItem(row.id) },
                            onDetailTap = if (s.kind == CatalogKind.Live) ({ vm.editNumber(row.id) }) else null,
                            mainModifier = mine.onFocusChanged { if (it.isFocused) focusedRaw = raw },
                            actions = {
                                if (s.kind == CatalogKind.Live) {
                                    AnaloButton(stringResource(R.string.organize_number), { vm.editNumber(row.id) }, minHeight = 48.dp, modifier = Modifier.onFocusChanged { if (it.isFocused) focusedRaw = raw })
                                }
                                if (s.filter.isEmpty() && (s.moving == null || s.moving == raw)) MoveButton(s.moving == raw, { vm.startMove(raw) }, { vm.stopMove() }) { focusedRaw = raw }
                            },
                        )
                    }
                }
            }
        }
    }

    s.numberEdit?.let { NumberDialog(it, onSubmit = vm::submitNumber, onClear = vm::clearNumber, onCancel = { vm.back() }) }
    s.pendingSwap?.let { SwapDialog(it, onConfirm = vm::confirmSwap, onCancel = { vm.back() }) }
}

@Composable
private fun Tab(kind: CatalogKind, current: CatalogKind, label: Int, vm: OrganizeViewModel) {
    AnaloButton(stringResource(label), { vm.selectKind(kind) }, selected = kind == current, minHeight = 48.dp)
}

/** A destructive button that needs a second press: the label changes to ask, and focus moving away cancels. */
@Composable
private fun ConfirmButton(label: String, confirmLabel: String, onConfirm: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    AnaloButton(
        if (armed) confirmLabel else label,
        { if (armed) { armed = false; onConfirm() } else armed = true },
        Modifier.onFocusChanged { if (!it.isFocused) armed = false },
        minHeight = 48.dp,
    )
}

@Composable
private fun MoveButton(active: Boolean, onStart: () -> Unit, onStop: () -> Unit, onFocused: () -> Unit) {
    AnaloButton(
        stringResource(if (active) R.string.organize_drop else R.string.organize_move),
        { if (active) onStop() else onStart() },
        Modifier.onFocusChanged { if (it.isFocused) onFocused() },
        selected = active,
        minHeight = 48.dp,
    )
}

/** One row: a wide toggle (check box, title, detail) plus secondary actions. Focus = fill and ring, never color alone. */
@Composable
private fun OrganizeRow(
    title: String,
    detail: String,
    check: CheckState,
    moving: Boolean,
    onToggle: () -> Unit,
    mainModifier: Modifier,
    actions: @Composable RowScope.() -> Unit,
    onDetailTap: (() -> Unit)? = null,
) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(16.dp)
    val stateText = stringResource(
        when (check) { CheckState.All -> R.string.organize_state_shown; CheckState.Some -> R.string.organize_state_partial; CheckState.None -> R.string.organize_state_hidden },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .then(mainModifier)
                .background(if (focused) c.accent else c.surfaceElevated, shape)
                .border(if (focused || moving) 3.dp else 1.dp, if (focused) c.focusRing else if (moving) c.accent else c.outline, shape)
                .clickable(interactionSource = source, indication = null, role = Role.Checkbox, onClick = onToggle)
                .semantics { stateDescription = stateText; contentDescription = title }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CheckBox(check, focused)
            val text = if (focused) c.onAccent else if (check == CheckState.None) c.textMuted else c.textPrimary
            BasicText(title, Modifier.weight(1f), style = AnaloTheme.typography.body.copy(color = text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) {
                // Touch shortcut to edit the number; the remote uses the "Number" button beside the row.
                val tap = if (onDetailTap == null) Modifier else Modifier.pointerInput(onDetailTap) { detectTapGestures { onDetailTap() } }.padding(horizontal = 16.dp, vertical = 8.dp)
                BasicText(detail, tap, style = AnaloTheme.typography.metadata.copy(color = if (focused) c.onAccent else c.textSecondary), maxLines = 1)
            }
        }
        actions()
    }
}

/** Drawn, not a glyph: a square for All (filled), a bar for Some and an empty square for None. */
@Composable
private fun CheckBox(state: CheckState, focused: Boolean) {
    val c = AnaloTheme.colors
    val ink = if (focused) c.onAccent else c.textPrimary
    val fill = if (focused) c.onAccent else c.accent
    Box(Modifier.size(26.dp).border(2.dp, ink, RoundedCornerShape(6.dp)).padding(5.dp), contentAlignment = Alignment.Center) {
        when (state) {
            CheckState.All -> Box(Modifier.fillMaxSize().background(fill, RoundedCornerShape(2.dp)))
            CheckState.Some -> Box(Modifier.size(width = 12.dp, height = 4.dp).background(fill))
            CheckState.None -> Unit
        }
    }
}

/**
 * Channel number editor. With a remote: type digits, or use UP/DOWN (+/-1) and LEFT/RIGHT (+/-10); OK saves, BACK
 * cancels. By touch the number is an editable field with the numeric keyboard and on-screen Save, Reset and Cancel.
 * Saving an empty value removes the channel's own number (back to the provider's).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NumberDialog(edit: NumberEdit, onSubmit: (Int) -> Unit, onClear: () -> Unit, onCancel: () -> Unit) {
    var value by remember(edit.id) {
        val current = edit.current?.toString().orEmpty()
        // Selected as a whole, so the first digit typed replaces the old number.
        mutableStateOf(TextFieldValue(current, TextRange(0, current.length)))
    }
    val inputMode = LocalInputModeManager.current
    var typing by remember(edit.id) { mutableStateOf(inputMode.inputMode == InputMode.Touch) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(edit.id, typing) {
        repeat(10) {
            if (runCatching { focus.requestFocus() }.getOrDefault(false)) {
                if (typing) {
                    keyboard?.show()
                    // Taking focus moves the cursor, so select the old number again: the first digit replaces it.
                    delay(150)
                    value = value.copy(selection = TextRange(0, value.text.length))
                }
                return@LaunchedEffect
            }
            delay(50)
        }
    }
    val text = value.text
    fun set(next: String) { value = TextFieldValue(next, TextRange(next.length)) }
    fun bump(by: Int) = set(((text.toIntOrNull() ?: 0) + by).coerceIn(1, 9_999).toString())
    fun save() { val n = value.text.toIntOrNull(); if (n == null) onClear() else onSubmit(n) }
    val c = AnaloTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val field = Modifier.fillMaxWidth().background(c.surfaceElevated, shape).border(3.dp, c.focusRing, shape).padding(24.dp)
    // While typing, the panel moves up so the on-screen keyboard does not cover it.
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = if (typing) Alignment.TopCenter else Alignment.Center) {
        GlassPanel(Modifier.width(520.dp), tintAlpha = 0.92f) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.organize_number_title, edit.name), style = AnaloTheme.typography.sectionTitle, maxLines = 2)
                if (typing) {
                    BasicTextField(
                        value = value,
                        onValueChange = { next ->
                            val digits = next.text.filter { it in '0'..'9' }.trimStart('0').take(4)
                            value = if (digits == next.text) next else TextFieldValue(digits, TextRange(digits.length))
                        },
                        singleLine = true,
                        textStyle = AnaloTheme.typography.display.copy(textAlign = TextAlign.Center),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { save() }),
                        modifier = Modifier.focusRequester(focus).then(field),
                    )
                } else {
                    Box(
                        Modifier
                            .focusRequester(focus)
                            .onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                val digit = when (e.key) {
                                    Key.Zero, Key.NumPad0 -> 0; Key.One, Key.NumPad1 -> 1; Key.Two, Key.NumPad2 -> 2
                                    Key.Three, Key.NumPad3 -> 3; Key.Four, Key.NumPad4 -> 4; Key.Five, Key.NumPad5 -> 5
                                    Key.Six, Key.NumPad6 -> 6; Key.Seven, Key.NumPad7 -> 7; Key.Eight, Key.NumPad8 -> 8
                                    Key.Nine, Key.NumPad9 -> 9; else -> -1
                                }
                                when {
                                    // A still fully selected number is replaced by the first digit.
                                    digit >= 0 -> {
                                        val kept = if (value.selection.collapsed) text else ""
                                        if (kept.length < 4) set((kept + digit).trimStart('0'))
                                        true
                                    }
                                    e.key == Key.Backspace || e.key == Key.Delete -> { set(text.dropLast(1)); true }
                                    e.key == Key.DirectionUp -> { bump(1); true }
                                    e.key == Key.DirectionDown -> { bump(-1); true }
                                    e.key == Key.DirectionRight -> { bump(10); true }
                                    e.key == Key.DirectionLeft -> { bump(-10); true }
                                    e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter -> { save(); true }
                                    else -> false
                                }
                            }
                            // A tap turns the number into a text field; the remote's OK is handled above.
                            .clickable { typing = true }
                            .then(field),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(text.ifEmpty { "–" }, style = AnaloTheme.typography.display, modifier = Modifier.semantics { contentDescription = text })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnaloButton(stringResource(R.string.organize_number_save), { save() }, minHeight = 48.dp)
                    AnaloButton(stringResource(R.string.organize_number_reset), onClear, minHeight = 48.dp)
                    AnaloButton(stringResource(R.string.organize_cancel), onCancel, minHeight = 48.dp)
                }
                if (!typing) BasicText(stringResource(R.string.organize_number_hint), style = AnaloTheme.typography.bodySecondary)
            }
        }
    }
}

@Composable
private fun SwapDialog(p: PendingSwap, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(p) { repeat(10) { if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect; delay(50) } }
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(560.dp), tintAlpha = 0.92f) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.organize_swap_title, p.number), style = AnaloTheme.typography.sectionTitle)
                BasicText(stringResource(R.string.organize_swap_body, p.owner, p.number, p.channel), style = AnaloTheme.typography.body)
                AnaloButton(stringResource(R.string.organize_swap_confirm), onConfirm, Modifier.focusRequester(first))
                AnaloButton(stringResource(R.string.organize_cancel), onCancel)
            }
        }
    }
}
