// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.domain.settings.menuModels
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Menu
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.state.App
import yuphy.engine.llm.Provider

/** An address, a key and a model of one provider. [key] is null while it is being read. */
@Composable
internal fun ConnectionForm(
    app: App,
    all: Settings,
    one: Connection,
    change: (Connection) -> Unit,
    key: String?,
    setKey: (String) -> Unit,
    reloadKey: (Connection) -> Unit,
) {
    val now by rememberUpdatedState(ConnectionCheckInput(all.config(one), key?.trim() ?: "", one))
    val apply by rememberUpdatedState(change)
    val check =
        remember(
            one.id,
            one.baseUrl,
            one.responses,
            one.model,
            one.effort.takeUnless { one.codex },
        ) {
            ProviderCheck(app, { now }) { apply(it) }
        }
    DisposableEffect(check, one.effort) { onDispose { check.cancelCodex() } }
    if (all.more.isNotEmpty())
        Item(tr("Name in the list", "Название в списке")) {
            Field(
                one.name,
                { change(one.copy(name = it)) },
                Modifier.fillMaxWidth(),
                one.copy(name = "").title,
            )
        }
    var load by remember(one.id) { mutableStateOf(false) }
    ProviderFields(
        one,
        { next ->
            if (!one.codex && next.codex) load = true
            change(
                if (next.baseUrl != one.baseUrl) next.copy(pdfModel = "", pdfGraphics = false)
                else next
            )
        },
        reloadKey,
    )
    LaunchedEffect(one.codex, load) {
        if (load && one.codex) {
            load = false
            check.loadCodex(openPicker = false)
        }
    }
    if (!one.codex) {
        ProtocolField(one, change)
        KeyField(one, key, setKey)
    }
    ModelField(one, check, change)
    if (!one.codex && one.responses) PdfCapabilities(one, change)
    ConnectionCapabilities(all, one)
    if (one.codex) {
        Note(app.codexChecks.discovery())
        Note(app.codexChecks.response(one))
        Note(
            tr(
                "The check uses your quota. The CLI does not confirm the exact model behind the selection.",
                "Проверка расходует лимит. CLI не подтверждает точное имя модели, которая ответила.",
            )
        )
    }
    if (check.checkingCodex)
        Action(tr("Stop check", "Остановить проверку"), Look.SOFT) { check.cancelCodex() }
    else
        Action(
            tr("Check the connection", "Проверить подключение"),
            Look.SOFT,
            enabled = !check.busy && one.model.isNotBlank(),
        ) {
            check.run()
        }
    Said(check.verdict)
    ThinkingField(one) {
        check.clearLevelNotice()
        change(it)
    }
    if (one.codex && one.model.trim() == Provider.CODEX_DEFAULT)
        Note(
            tr(
                "With default, Codex selects the model and reasoning. Choose a specific model for its levels.",
                "При default модель и размышление выбирает Codex. Для выбора уровня укажите конкретную модель.",
            )
        )
    Item(
        tr("More models of this provider", "Ещё модели этого провайдера"),
        if (one.codex)
            tr("One Codex model name per line.", "По одному имени модели Codex в строке.")
        else
            tr(
                "With the same address and key. One per line: name, or name | label",
                "С тем же адресом и ключом. По одной в строке: имя или имя | подпись",
            ),
    ) {
        Field(
            one.extraModels,
            { change(one.copy(extraModels = it)) },
            Modifier.fillMaxWidth(),
            lines = 3,
            code = true,
        )
    }
    if (!one.codex) LimitsAndExtras(one, change)
}

@Composable
private fun ProviderFields(
    one: Connection,
    change: (Connection) -> Unit,
    reloadKey: (Connection) -> Unit,
) {
    val preset = presetOf(one)
    Item(tr("Provider", "Провайдер")) {
        Dropdown(
            preset?.label() ?: "",
            {
                Provider.PRESETS.map { x ->
                    Choice(
                        x.label(),
                        if (x.baseUrl() == Provider.CODEX)
                            tr("Read models from the CLI", "Загрузить модели из CLI")
                        else x.baseUrl(),
                        x.id() == preset?.id(),
                    ) {
                        val next =
                            when {
                                x.baseUrl() == one.baseUrl -> one
                                x.baseUrl() == Provider.CODEX ->
                                    Connection(
                                        one.id,
                                        one.name,
                                        Provider.CODEX,
                                        Provider.CODEX_DEFAULT,
                                    )
                                one.codex -> Connection(one.id, one.name, x.baseUrl())
                                else -> one.copy(baseUrl = x.baseUrl())
                            }
                        next.let {
                            change(it)
                            reloadKey(it)
                        }
                    }
                }
            },
            Modifier.fillMaxWidth(),
            framed = true,
        )
    }
    if (one.codex) {
        Label(preset?.note().orEmpty())
        return
    }
    Item(
        tr("Address", "Адрес"),
        if (one.responses)
            tr("Base address. The IDE adds /responses.", "Базовый адрес. IDE добавит /responses.")
        else preset?.note() ?: "",
    ) {
        Field(
            one.baseUrl,
            { change(one.copy(baseUrl = it)) },
            Modifier.fillMaxWidth(),
            "https://host/v1",
            code = true,
        )
    }
}

private fun presetOf(one: Connection) = Provider.byUrl(one.baseUrl) ?: Provider.preset("custom")

@Composable
private fun KeyField(one: Connection, key: String?, setKey: (String) -> Unit) {
    Item(
        tr("API key", "API-ключ"),
        if (Provider.exposesKey(one.baseUrl))
            tr(
                "The address starts with http://: the key will travel unprotected.",
                "Адрес начинается с http://: ключ пойдёт по сети без защиты.",
            )
        else
            tr(
                "Kept in the protected storage of your system, separately for every model in the list.",
                "Хранится в защищённом хранилище системы, у каждой модели в списке свой.",
            ),
    ) {
        Field(
            key ?: "",
            setKey,
            Modifier.fillMaxWidth(),
            if (key == null) tr("reading…", "читаю…")
            else
                tr(
                    "not needed for a model on this computer",
                    "для модели на этом компьютере не нужен",
                ),
            code = true,
            secret = true,
        )
    }
}

@Composable
private fun ModelField(one: Connection, check: ProviderCheck, change: (Connection) -> Unit) {
    val note =
        when {
            !one.codex -> ""
            one.codexModels.isEmpty() ->
                tr(
                    "Load the list from Codex CLI without sending a prompt, or enter a model ID.",
                    "Загрузите список из Codex CLI без запроса к модели или введите ID вручную.",
                )
            else -> {
                val number =
                    count(one.codexModels.size, "model", "models", "модель", "модели", "моделей")
                tr(
                    "Codex CLI lists $number. Save to choose them in chat.",
                    "В списке Codex CLI $number. Сохраните настройки для выбора в чате.",
                )
            }
        }
    Item(tr("Model", "Модель"), note) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Field(
                one.model,
                {
                    change(
                        if (one.codex) one.copy(model = it, effort = "") else one.copy(model = it)
                    )
                },
                Modifier.weight(1f),
                presetOf(one)?.modelHint() ?: "",
                code = true,
            )
            if (one.codex) CodexModelPicker(one, check, change)
            else
                Box {
                    Action(tr("Choose from the list", "Выбрать из списка"), enabled = !check.busy) {
                        check.loadModels()
                    }
                    val list = check.models ?: emptyList()
                    Menu(
                        list.isNotEmpty(),
                        { check.closeModels() },
                        list.map { m ->
                            Choice(m, chosen = m == one.model) { change(one.copy(model = m)) }
                        },
                        toRight = true,
                    )
                }
        }
    }
}

@Composable
private fun CodexModelPicker(one: Connection, check: ProviderCheck, change: (Connection) -> Unit) {
    if (check.loadingCodex) {
        Action(tr("Cancel", "Отмена")) { check.cancelCodex() }
        return
    }
    if (one.codexModels.isEmpty()) {
        Action(tr("Load models", "Загрузить модели"), enabled = !check.busy) { check.loadCodex() }
        return
    }
    Box {
        Action(tr("Choose from the list", "Выбрать из списка"), enabled = !check.busy) {
            check.pickingCodex = true
        }
        Menu(
            check.pickingCodex,
            { check.pickingCodex = false },
            one.menuModels(one.model.trim()).map { option ->
                Choice(option.label(), option.id(), option.id() == one.model.trim()) {
                    change(one.pickCodex(option.id()))
                }
            },
            toRight = true,
        )
    }
    Action(tr("Refresh", "Обновить"), enabled = !check.busy) { check.loadCodex() }
}

@Composable
private fun ThinkingField(one: Connection, change: (Connection) -> Unit) {
    val efforts = one.efforts(fromSettings = "")
    if (efforts.size > 1 || one.codex && one.effort.isNotBlank())
        Item(
            tr("Thinking", "Размышление"),
            if (one.manual(one.model.trim()))
                tr(
                    "This ID is not in the catalog. The CLI may reject a manual level.",
                    "Этого ID нет в каталоге. CLI может отклонить уровень, указанный вручную.",
                )
            else
                tr(
                    "The levels this model has. A chat can have its own.",
                    "Уровни, которые есть у этой модели. В чате можно выбрать другой.",
                ),
        ) {
            Dropdown(
                efforts.firstOrNull { it.value() == one.effort }?.label()
                    ?: tr("Choose again", "Выберите заново"),
                {
                    efforts.map { e ->
                        Choice(e.label(), chosen = e.value() == one.effort) {
                            change(one.copy(effort = e.value()))
                        }
                    }
                },
                Modifier.width(280.dp),
                framed = true,
            )
        }
}

@Composable
private fun LimitsAndExtras(one: Connection, change: (Connection) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Item(tr("Context, tokens", "Контекст, токенов")) {
            NumberField(one.contextTokens, "128000") { change(one.copy(contextTokens = it)) }
        }
        Item(tr("Limit of one answer", "Предел одного ответа")) {
            NumberField(one.maxTokens, tr("chosen by the provider", "решает провайдер")) {
                change(one.copy(maxTokens = it))
            }
        }
    }
    Tick(one.vision, tr("The model understands images", "Модель понимает изображения")) {
        change(one.copy(vision = it))
    }
    Item(
        tr("Additional headers", "Дополнительные заголовки"),
        tr("One “Name: value” per line", "По одному «Имя: значение» в строке"),
    ) {
        Field(
            one.extraHeaders,
            { change(one.copy(extraHeaders = it)) },
            Modifier.fillMaxWidth(),
            lines = 2,
            code = true,
        )
    }
    Item(
        tr("Additional request fields", "Дополнительные поля запроса"),
        tr(
            "A JSON object, for example {\"temperature\": 0.3}",
            "JSON-объект, например {\"temperature\": 0.3}",
        ),
    ) {
        Field(
            one.extraParams,
            { change(one.copy(extraParams = it)) },
            Modifier.fillMaxWidth(),
            lines = 2,
            code = true,
        )
    }
}
