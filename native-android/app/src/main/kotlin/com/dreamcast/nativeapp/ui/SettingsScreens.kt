package com.dreamcast.nativeapp.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp
import com.dreamcast.nativeapp.*
import com.dreamcast.nativeapp.R
import com.dreamcast.nativeapp.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Settings(model: AppViewModel) {
    var dialog by remember { mutableStateOf("") }
    // An unknown stored value reads as the default: the dark theme, the system accent.
    val theme = THEMES.firstOrNull { it.first == model.ui.theme } ?: THEMES.last()
    val accent = ACCENTS.firstOrNull { it.first == model.ui.accent } ?: ACCENTS.first()
    // The button the screen was left from (Профиль, Кэш, О приложении…) gets the focus back on
    // return; the first visit starts on the first button. Kept on press, not on every focus
    // move, since only leaving the screen needs it.
    var focused by rememberSaveable { mutableStateOf("profile") }
    @Composable
    fun Item(key: String, label: String, icon: Int, enabled: Boolean = true, onClick: () -> Unit) =
        AboutAction(label, icon, enabled, restoreFocus = focused == key) {
            focused = key
            onClick()
        }
    val page = rememberLazyListState()
    FadingLazyColumn(
        state = page,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
    ) {
        item {
            AboutPanel("Профиль") {
                Item(
                    "profile",
                    "Профиль: ${model.ui.profile.ifBlank { "Не задан" }}",
                    R.drawable.ic_about_groups,
                ) {
                    model.navigate(Route("profile"))
                }
            }
        }
        item {
            AboutPanel("Оформление") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Item("theme", "Тема: ${theme.second}", R.drawable.ic_nav_settings) {
                        dialog = "theme"
                    }
                    Item("accent", "Акцент: ${accent.second}", R.drawable.ic_about_heart) {
                        dialog = "accent"
                    }
                    // System colours apply only to the system accent on Android 12 and later.
                    Item(
                        "dynamic",
                        "Цвета системы: ${if (model.ui.dynamicColor) "включены" else "выключены"}",
                        R.drawable.ic_about_tv,
                        enabled = android.os.Build.VERSION.SDK_INT >= 31 && model.ui.accent == "system",
                    ) {
                        model.mutateLocal(UiSection.SETTINGS) {
                            put("settings.dynamic_color", !boolean("settings.dynamic_color", true))
                        }
                    }
                    // The release screen background. The poster colour fill sends nothing to
                    // AniList.
                    Item(
                        "banners",
                        "Фон релиза: ${if (model.ui.releaseBanners) "баннер тайтла" else "заливка цветами обложки"}",
                        R.drawable.ic_about_document,
                    ) {
                        model.mutateLocal(UiSection.SETTINGS) {
                            put("settings.release_banners", !boolean("settings.release_banners", true))
                        }
                    }
                }
            }
        }
        item {
            AboutPanel("Воспроизведение") {
                Item(
                    "player",
                    "Поток по умолчанию: ${if (model.ui.streamTechnology == "none") "выбирать вручную" else model.ui.streamTechnology.uppercase()}",
                    R.drawable.ic_about_play,
                ) {
                    dialog = "player"
                }
            }
        }
        item {
            AboutPanel("Приложение") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Item(
                        "watchnext",
                        "Ряд на главном экране ТВ: ${if (model.ui.watchNext) "включён" else "выключен"}",
                        R.drawable.ic_about_tv,
                    ) {
                        model.mutateLocal(
                            UiSection.SETTINGS,
                            after = { model.application.syncWatchNext() },
                        ) {
                            put(WATCH_NEXT_SETTING, !boolean(WATCH_NEXT_SETTING, true))
                        }
                    }
                    Item("cache", "Кэш", R.drawable.ic_about_document) {
                        model.navigate(Route("cache"))
                    }
                    Item("about", "О приложении", R.drawable.ic_about_tv) {
                        model.navigate(Route("about"))
                    }
                    Item("updates", "Проверить обновления", R.drawable.ic_about_send) {
                        model.updates.checkManually()
                    }
                    Item(
                        "autocheck",
                        "Автопроверка обновлений: ${if (model.updates.autoCheck) "включена" else "выключена"}",
                        R.drawable.ic_nav_notifications,
                    ) {
                        model.updates.setAutoCheckEnabled(!model.updates.autoCheck)
                    }
                }
            }
        }
    }
    when (dialog) {
        "theme" ->
            ChoiceDialog("Тема", THEMES, theme.first, { dialog = "" }) { value ->
                model.mutateLocal(UiSection.SETTINGS) { put("settings.theme_mode", value) }
                dialog = ""
            }
        "accent" ->
            ChoiceDialog("Акцент", ACCENTS, accent.first, { dialog = "" }) { value ->
                model.mutateLocal(UiSection.SETTINGS) { put("settings.accent", value) }
                dialog = ""
            }
        "player" ->
            ChoiceDialog("Поток по умолчанию", STREAMS, model.ui.streamTechnology, { dialog = "" }) {
                value ->
                model.mutateLocal(UiSection.SETTINGS) { put("player.preferred_stream_technology", value) }
                dialog = ""
            }
    }
}

@Composable
internal fun Profile(model: AppViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    var edited by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model.ui.profile) { if (!edited) name = model.ui.profile }
    var saved by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Локальный профиль")
        // Without a profile the name field takes the focus (and opens the keyboard); with one,
        // "Сохранить" does, so just looking at the profile does not open the keyboard.
        val field = remember { FocusRequester() }
        val hasProfile = model.ui.profile.isNotBlank()
        LaunchedEffect(Unit) { if (!hasProfile) field.requestFocus() }
        OutlinedTextField(
            name,
            {
                if (it.length <= 32) {
                    name = it
                    edited = true
                    saved = false
                }
            },
            label = { Text("Имя") },
            singleLine = true,
            modifier = Modifier.focusRequester(field),
        )
        Action("Сохранить", enabled = name.trim().isNotEmpty(), autofocus = hasProfile) {
            val updatedName = name
            model.mutateLocal(
                UiSection.PROFILE,
                after = { if (name == updatedName) saved = true },
            ) {
                saveProfile(updatedName)
            }
        }
        if (saved) Text("Профиль сохранён")
    }
}

@Composable
internal fun Cache(model: AppViewModel) {
    var retentionDialog by remember { mutableStateOf(false) }
    var clearDialog by remember { mutableStateOf(false) }
    val stats by
        produceState<Pair<Long, Long>?>(null, model.revision) {
            value = withContext(Dispatchers.IO) { model.storage.cacheStats() }
        }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stats?.let { "Записей: ${it.first} • ${it.second/1024} КБ" } ?: "Подсчёт кэша…")
        Text("Срок хранения: ${model.ui.retentionHours.let{if(it==0L)"бессрочно" else "$it ч."}}")
        Text(
            "Кэш очищается автоматически при заполнении. Библиотека и история просмотра сохраняются."
        )
        Action("Срок хранения", autofocus = true) { retentionDialog = true }
        Action("Очистить просроченные") { model.mutateLocal(UiSection.CACHE) { clearExpired() } }
        Action("Очистить весь кэш") { clearDialog = true }
    }
    if (retentionDialog)
        ChoiceDialog("Срок хранения", RETENTION, model.ui.retentionHours, { retentionDialog = false }) {
            hours ->
            model.mutateLocal(UiSection.CACHE) { retention(hours) }
            retentionDialog = false
        }
    // "Отмена" comes first and takes the focus, so one extra OK does not wipe the cache.
    if (clearDialog)
        ChoiceDialog(
            "Очистить кэш?",
            listOf("Отмена", "Очистить"),
            onDismiss = { clearDialog = false },
            header = { Text("Библиотека и история просмотра сохранятся.") },
        ) { index ->
            clearDialog = false
            if (index == 1) model.mutateLocal(UiSection.CACHE) { clearCache() }
        }
}

@Composable
internal fun Notifications(model: AppViewModel) {
    val entries = model.ui.notifications
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    // The last focused card, restored when returning from its release.
    var focused by rememberSaveable { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Before any card had focus, the screen starts on its first button.
        Action("Прочитать все", autofocus = focused.isEmpty()) {
            model.mutateLocal(UiSection.NOTIFICATIONS) {
                entries.forEach { entry ->
                    put(
                        entry.key,
                        org.json
                            .JSONObject(entry.raw)
                            .put("readAt", Instant.now().toString())
                            .toString(),
                    )
                }
            }
        }
        Action("Очистить историю") { if (entries.isNotEmpty()) confirmClear = true }
    }
    // One OK on the wrong button used to wipe the history: ask first, with "Отмена" focused.
    if (confirmClear)
        ChoiceDialog(
            "Очистить историю уведомлений?",
            listOf("Отмена", "Очистить"),
            onDismiss = { confirmClear = false },
            header = { Text("Уведомлений: ${entries.size}. Вернуть их будет нельзя.") },
        ) { index ->
            confirmClear = false
            if (index == 1)
                model.mutateLocal(UiSection.NOTIFICATIONS) { entries.forEach { remove(it.key) } }
        }
    Spacer(Modifier.height(16.dp))
    val shown = entries.filter { it.release != null }
    if (shown.isEmpty()) Text("Уведомлений пока нет")
    // Poster cards as in the library; an unread notification carries the "new episode" mark.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(shown, key = { it.key }) { entry ->
            val release = entry.release!!
            Poster(
                release,
                restoreFocus = focused == entry.key,
                onFocused = { focused = entry.key },
                isNew = entry.unread,
                caption = notificationCaption(entry.message, entry.createdAt),
            ) {
                model.mutateLocal(UiSection.NOTIFICATIONS) {
                    put(
                        entry.key,
                        org.json
                            .JSONObject(entry.raw)
                            .put("readAt", Instant.now().toString())
                            .toString(),
                    )
                }
                model.navigate(Route("detail", release))
            }
        }
    }
}

/** Setting values with their labels, for the labels on the buttons and the choice dialogs. */
private val THEMES = listOf("system" to "Системная", "light" to "Светлая", "dark" to "Тёмная")
private val ACCENTS =
    listOf(
        "system" to "Системный",
        "blue" to "Синий",
        "green" to "Зелёный",
        "violet" to "Фиолетовый",
        "rose" to "Розовый",
    )
private val STREAMS = listOf("none" to "Выбирать вручную", "hls" to "HLS", "dash" to "DASH")
/** Cache lifetime in hours; 0 keeps entries until the cache is full. */
private val RETENTION =
    listOf(
        8L to "8 часов",
        12L to "12 часов",
        24L to "1 день",
        72L to "3 дня",
        168L to "7 дней",
        720L to "30 дней",
        0L to "Бессрочно",
    )

private val EPISODE_COUNT = Regex("""Доступно серий: (\d+) \(было (\d+)\)""")
private val CAPTION_DATE = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru"))

/**
 * One line under a notification card: "Серий: 6 → 7 · 21 нояб.". Other messages are kept as
 * they are; the date is left out when [createdAt] is not an ISO instant.
 */
internal fun notificationCaption(
    message: String,
    createdAt: String,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val text =
        EPISODE_COUNT.find(message)?.let { "Серий: ${it.groupValues[2]} → ${it.groupValues[1]}" }
            ?: message
    val date = runCatching { CAPTION_DATE.format(Instant.parse(createdAt).atZone(zone)) }.getOrNull()
    return if (date == null) text else "$text · $date"
}
