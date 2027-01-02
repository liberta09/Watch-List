package com.kaan.watchlist.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.GroupListRules
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.domain.model.OwnListItem
import com.kaan.watchlist.domain.model.OwnListRules
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.CheckMark
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.LocalUpdateRequired
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Yeni liste ve yeniden adlandırma. */
@Composable
internal fun ListNameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val name = OwnListRules.cleanName(text)
    val saveFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    RequestTvFocus(fieldFocus)
    val save = { if (name != null) onSave(name) }
    WlDialog(
        onDismissRequest = onDismiss, title = title,
        buttons = { DialogButtons(confirm, save, stringResource(R.string.general_cancel), onDismiss, confirmEnabled = name != null, confirmFocus = saveFocus) }
    ) {
        WlTextField(
            text, { text = it.take(OwnListRules.NAME_MAX) }, stringResource(R.string.lists_name), Modifier.fillMaxWidth(),
            imeAction = ImeAction.Done, onImeAction = save, focusRequester = fieldFocus, onDown = saveFocus
        )
        Spacer(Modifier.height(8.dp))
        Text(pluralStringResource(R.plurals.lists_name_limit, OwnListRules.NAME_MAX, OwnListRules.NAME_MAX), color = TextMuted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun TitleRow(posterUrl: String, title: String, subtitle: String, checked: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.55f).tvFocusable(shape = Shapes.chip, scaleOnFocus = 1f, onClick = { if (enabled) onClick() })
            .semantics(mergeDescendants = true) { role = Role.Checkbox; toggleableState = ToggleableState(checked) }.padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(posterUrl, title, Modifier.size(46.dp, 69.dp), RoundedCornerShape(9.dp), showTitle = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp))
            Text(subtitle, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        CheckMark(checked)
    }
}

/** Seçilenler ekran dönünce kaybolmasın diye yazıya çevrilir. */
private fun encode(item: OwnListItem) = "${item.key}|${item.posterPath.orEmpty()}|${item.title}"
private fun decode(text: String): OwnListItem? {
    val (key, poster, title) = text.split("|", limit = 3).takeIf { it.size == 3 } ?: return null
    val (type, id) = OwnListRules.parseKey(key) ?: return null
    return OwnListItem(id, type, title, poster.ifEmpty { null })
}

/** Uygulamanın aramasıyla listeye yapım ekleme. Yazı yokken Listem önerilir; aramada da ondakiler üsttedir. */
@Composable
internal fun AddTitlesDialog(viewModel: MediaViewModel, list: OwnList, onDismiss: () -> Unit) {
    if (LocalUpdateRequired.current) return
    val window = rememberWindowSize()
    val myList by viewModel.myList.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var results by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    val searched = query.trim()
    val searching = searched.length >= 3

    LaunchedEffect(searched, attempt) {
        results = emptyList()
        failed = false
        loading = searching
        if (!searching) return@LaunchedEffect
        delay(400)
        try {
            results = viewModel.findTitles(searched)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
        loading = false
    }

    val mine = remember(myList, searched) {
        myList.filter { searched.isEmpty() || it.title.contains(searched, ignoreCase = true) || it.originalTitle?.contains(searched, ignoreCase = true) == true }.sortedByDescending { it.addedAt ?: 0 }
    }
    val others = remember(mine, results) { results.distinctBy { it.mediaKey }.filter { found -> mine.none { it.mediaKey == found.mediaKey } } }
    val already = remember(list) { list.items.mapTo(mutableSetOf()) { it.mediaKey } }
    val pickedItems = remember(picked) { picked.mapNotNull(::decode) }
    val full = list.items.size + picked.size >= OwnListRules.MAX_ITEMS

    val fieldFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    RequestTvFocus(fieldFocus)
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !window.isPhone)) {
        val frame = if (window.isPhone) Modifier.fillMaxSize().background(SurfaceColor).statusBarsPadding().navigationBarsPadding()
        else Modifier.padding(vertical = if (window.isShort) 8.dp else 28.dp).width(620.dp).fillMaxHeight().clip(Shapes.dialog).background(SurfaceColor)
        Column(frame.imePadding().padding(horizontal = if (window.isPhone) 14.dp else 22.dp, vertical = if (window.isShort) 8.dp else 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.lists_add_titles), color = TextPrimary, style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f).padding(start = 6.dp)
                )
                RoundIconButton(R.drawable.ic_wl_close, stringResource(R.string.general_close), onDismiss)
            }
            Spacer(Modifier.height(if (window.isShort) 4.dp else 10.dp))
            WlTextField(
                query, { query = it }, stringResource(R.string.search_placeholder), Modifier.fillMaxWidth(), leadingIcon = R.drawable.ic_wl_search,
                imeAction = ImeAction.Search, onImeAction = { keyboard?.hide() }, focusRequester = fieldFocus, minHeight = if (window.isShort) 46 else 56,
                trailing = if (query.isEmpty()) null else ({ RoundIconButton(R.drawable.ic_wl_close, stringResource(R.string.search_clear), { query = "" }, tint = TextMuted) })
            )
            Spacer(Modifier.height(8.dp))
            // Kumanda: uzun listenin sonuna inmeden sağ tuşuyla "Ekle"ye gidilir.
            val toConfirm = Modifier.onPreviewKeyEvent { event ->
                (event.key == Key.DirectionRight && event.type == KeyEventType.KeyDown && picked.isNotEmpty()).also { if (it) runCatching { addFocus.requestFocus() } }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().then(toConfirm).scrollWithDpad(listState), state = listState) {
                fun rows(titles: List<MediaItem>) = items(titles, key = { "${it.type}_${it.id}" }) { media ->
                    val item = OwnListItem(media.id, media.type, media.title, media.posterPath)
                    val there = media.mediaKey in already
                    val checked = there || pickedItems.any { it.key == item.key }
                    TitleRow(
                        media.posterUrl, media.title, if (there) stringResource(R.string.lists_already) else UiText.typeAndYear(media), checked, enabled = !there && (checked || !full)
                    ) { picked = if (checked) picked.filterNot { decode(it)?.key == item.key } else picked + encode(item) }
                }
                if (mine.isNotEmpty()) {
                    item(key = "mine") { Heading(R.string.lists_from_mine) }
                    rows(mine)
                }
                if (others.isNotEmpty()) {
                    item(key = "others") { Heading(R.string.lists_from_search) }
                    rows(others)
                }
                when {
                    loading -> item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = WarmAccent) }
                    }
                    failed -> item(key = "failed") {
                        Column(Modifier.padding(6.dp)) {
                            DialogText(stringResource(R.string.lists_search_failed))
                            TextAction(stringResource(R.string.general_retry), { attempt++ })
                        }
                    }
                    mine.isEmpty() && others.isEmpty() -> item(key = "none") {
                        Box(Modifier.padding(6.dp)) { DialogText(stringResource(if (searching) R.string.err_no_results else R.string.search_hint)) }
                    }
                }
            }
            if (full) Text(
                pluralStringResource(R.plurals.lists_items_limit, OwnListRules.MAX_ITEMS, OwnListRules.MAX_ITEMS), color = ErrorText,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp)
            )
            Spacer(Modifier.height(10.dp))
            DialogButtons(
                if (picked.isEmpty()) stringResource(R.string.lists_add) else pluralStringResource(R.plurals.lists_add_count, picked.size, picked.size),
                onConfirm = {
                    viewModel.addToOwnList(list.id, pickedItems)
                    onDismiss()
                },
                dismissText = stringResource(R.string.general_cancel), onDismiss = onDismiss, confirmEnabled = picked.isNotEmpty(), confirmFocus = addFocus
            )
        }
    }
}

@Composable
private fun Heading(text: Int) {
    Text(
        stringResource(text), color = TextSecondary, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp)
    )
}

/** Detaydan: yapımın hangi kendi listelerinde duracağı. Kaydedince uygulanır. */
@Composable
internal fun ChooseListsDialog(viewModel: MediaViewModel, media: MediaItem, onDismiss: () -> Unit) {
    val lists by viewModel.ownLists.collectAsState()
    val me by viewModel.accountId.collectAsState()
    val block by viewModel.groups.block.collectAsState()
    val item = remember(media) { OwnListItem(media.id, media.type, media.title, media.posterPath) }
    val before = remember(lists) { lists.filter { list -> list.items.any { it.key == item.key } }.map { it.id } }
    // Yalnızca bu pencerede değiştirilenler; gerisi listelerin güncel halini izler.
    var changed by rememberSaveable { mutableStateOf(listOf<String>()) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val done = stringResource(R.string.lists_updated)
    val limit = pluralStringResource(R.plurals.lists_limit, OwnListRules.MAX_LISTS, OwnListRules.MAX_LISTS)
    val focus = remember { FocusRequester() }
    val newFocus = remember { FocusRequester() }
    RequestTvFocus(if (lists.isEmpty()) newFocus else focus)

    if (naming) {
        ListNameDialog(stringResource(R.string.lists_new), "", stringResource(R.string.lists_create), { naming = false }) { name ->
            naming = false
            viewModel.createList(name)?.let { changed = changed + it }
        }
        return
    }
    WlDialog(
        onDismissRequest = onDismiss, title = stringResource(R.string.lists_add_title),
        buttons = {
            if (lists.isNotEmpty()) DialogButtons(
                stringResource(R.string.general_save),
                {
                    for (list in lists.filter { it.id in changed }) {
                        if (list.id in before) viewModel.removeFromOwnList(list.id, item, undo = false) else viewModel.addToOwnList(list.id, listOf(item))
                    }
                    onDismiss()
                    viewModel.showMessage(done)
                },
                stringResource(R.string.general_cancel), onDismiss, confirmEnabled = changed.isNotEmpty()
            )
        }
    ) {
        if (lists.isEmpty()) DialogText(stringResource(R.string.lists_choose_empty))
        lists.forEachIndexed { index, list ->
            val checked = (list.id in before) != (list.id in changed)
            // Ortak listede başkasının eklediği çıkarılamaz; internetsizken hiçbir şey değişmez.
            val closed = block?.takeIf { list.group != null }?.let(::blockText) ?: R.string.group_not_yours.takeIf { list.id in before && list.group != null && !GroupListRules.canRemove(list.group, item.key, me) }
            val enabled = closed == null && (checked || list.id in before || list.items.size < OwnListRules.MAX_ITEMS)
            Row(
                Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.55f)
                    .tvFocusable(
                        shape = Shapes.chip, scaleOnFocus = 1f, focusRequester = if (index == 0) focus else null,
                        onClick = { if (enabled) changed = if (list.id in changed) changed - list.id else changed + list.id }
                    )
                    .semantics(mergeDescendants = true) { role = Role.Checkbox; toggleableState = ToggleableState(checked) }.heightIn(min = 56.dp).padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(list.name, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp))
                    Text(
                        when {
                            closed != null -> stringResource(closed)
                            !enabled -> stringResource(R.string.lists_full)
                            else -> listOfNotNull(pluralStringResource(R.plurals.lists_count, list.items.size, list.items.size), list.group?.let { sharedWith(it, me) }).joinToString(", ")
                        },
                        color = TextSecondary, style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.width(12.dp))
                CheckMark(checked)
            }
        }
        TextAction(
            stringResource(R.string.lists_new_plus), { if (lists.size >= OwnListRules.MAX_LISTS) { onDismiss(); viewModel.showMessage(limit) } else naming = true },
            focusRequester = newFocus
        )
    }
}
