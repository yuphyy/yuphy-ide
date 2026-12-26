// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.CopyButton
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.VERSION
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.theme.c

@Composable
internal fun BbServerForm(app: App, server: BbServer, change: (BbServer) -> Unit) {
    val now by rememberUpdatedState(server)
    val apply by rememberUpdatedState(change)
    val check =
        remember(server.ssh, server.address, server.host, server.program) {
            BbServerCheck(app, { now }) { apply(it) }
        }
    LaunchedEffect(check) { check.lookForSignIn() }
    Item(tr("Name in the list", "Название в списке")) {
        Field(
            server.name,
            { change(server.copy(name = it.take(60))) },
            Modifier.fillMaxWidth(),
            server.copy(name = "").title,
        )
    }
    Item(tr("How to reach it", "Как подключаться")) {
        Pick(
            listOf("ssh" to tr("Over SSH", "По SSH"), "own" to tr("By its address", "По адресу")),
            if (server.ssh) "ssh" else "own",
        ) {
            change(server.copy(ssh = it == "ssh"))
            check.forget()
        }
    }
    if (server.ssh) SshFields(app, server, change)
    else {
        AddressField(server, change)
        if (server.web != null) SignIn(server, check)
    }
    WrapRow {
        Action(
            tr("Check the connection", "Проверить подключение"),
            Look.SOFT,
            enabled = !check.busy && server.ready,
        ) {
            check.connect()
        }
        // the window with limits knows only what is saved
        if (server in app.settings.bb)
            Action(tr("Usage of providers", "Использование провайдеров"), enabled = server.ready) {
                app.settingsPage = null
                app.showUsage(server)
            }
    }
    Said(check.verdict)
    check.diagnostics?.let { diagnostics ->
        if (check.options != null)
            Label(diagnostics.summary(), color = if (diagnostics.mismatch) c.warn else c.mute)
        CopyButton(tr("Copy diagnostic report", "Скопировать отчёт диагностики")) {
            SystemClipboard.copy(diagnostics.report(VERSION))
        }
    }
    BbWorkFields(server, check, change)
}

@Composable
private fun SshFields(app: App, server: BbServer, change: (BbServer) -> Unit) {
    val hosts = remember { app.services.bb.knownHosts() }
    Item(
        tr("Server", "Сервер"),
        tr(
            "The same as after the word “ssh” in a terminal. The program uses your own key of ssh; a password is not needed and not asked.",
            "То же, что вы пишете после слова ssh в терминале. Программа берёт ваш ключ ssh, пароль не нужен и не спрашивается.",
        ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Field(
                server.host,
                { change(server.copy(host = it)) },
                Modifier.weight(1f),
                "dev@bb.example.com",
                code = true,
            )
            if (hosts.isNotEmpty())
                Dropdown(
                    tr("From ~/.ssh/config", "Из ~/.ssh/config"),
                    {
                        hosts.map { h ->
                            Choice(h, chosen = h == server.host) { change(server.copy(host = h)) }
                        }
                    },
                    Modifier.width(190.dp),
                    framed = true,
                )
        }
    }
    Item(
        tr("Address in a browser", "Адрес в браузере"),
        tr(
            "Not necessary: with it a chat has the button “Open in bb”.",
            "Не обязателен: с ним в чате есть кнопка «Открыть в bb».",
        ),
    ) {
        Field(
            server.address,
            { change(server.copy(address = it)) },
            Modifier.fillMaxWidth(),
            "https://bb.example.com",
            code = true,
        )
    }
    Item(
        tr("Command of bb on the server", "Команда bb на сервере"),
        tr(
            "Only when bb is not found by itself: a full path or, for a container, “docker exec -i bb bb”.",
            "Только если bb сам не нашёлся: полный путь, а для контейнера «docker exec -i bb bb».",
        ),
    ) {
        Field(
            server.program,
            { change(server.copy(program = it)) },
            Modifier.fillMaxWidth(),
            "bb",
            code = true,
        )
    }
}

@Composable
private fun AddressField(server: BbServer, change: (BbServer) -> Unit) {
    Item(
        tr("Address of the server", "Адрес сервера"),
        tr(
            "The one you open in a browser, for example https://me.getbb.app. Needs bb on this computer: npm install -g bb-app. Empty: bb works on this computer itself.",
            "Тот, что вы открываете в браузере, например https://me.getbb.app. Нужен bb на этом компьютере: npm install -g bb-app. Пусто: bb работает прямо на этом компьютере.",
        ),
    ) {
        Field(
            server.address,
            { change(server.copy(address = it)) },
            Modifier.fillMaxWidth(),
            "https://bb.example.com",
            code = true,
        )
    }
}

@Composable
private fun SignIn(server: BbServer, check: BbServerCheck) {
    var code by remember { mutableStateOf("") }
    val gate = server.gate?.substringAfter("://")
    val site = server.web?.substringAfter("://") ?: ""
    Item(
        tr("Sign in", "Вход"),
        if (gate != null)
            tr(
                "Open $site in a browser → Settings → Mobile → Add mobile device and copy the code from there. Or run “bb connect machine-code” on the server. The code from the page of $gate does not fit: it is for the server itself. The program will stand among your devices on $gate, you can revoke it there.",
                "Откройте $site в браузере → Settings → Mobile → Add mobile device и скопируйте код оттуда. Или выполните на сервере bb connect machine-code. Код со страницы $gate не подходит: он для самого сервера. Программа появится среди ваших устройств на $gate, там её можно отключить.",
            )
        else
            tr(
                "The owner of the server runs “bb access pair” on it and gives you the code; it lives ten minutes. bb of this computer remembers the sign-in by itself.",
                "Владелец сервера выполняет на нём bb access pair и даёт вам код, он живёт десять минут. Вход запомнит сам bb на этом компьютере.",
            ),
    ) {
        if (gate != null && check.signedIn == true)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Label(tr("Signed in", "Вход выполнен"), color = c.ok)
                Action(tr("Sign out here", "Выйти здесь"), small = true) { check.signOut() }
            }
        else
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Field(
                    code,
                    { code = it.trim().take(40) },
                    Modifier.width(220.dp),
                    if (gate != null) "XXXX-XXXX" else "XXXXX-XXXXX",
                    code = true,
                )
                Action(
                    tr("Sign in", "Войти"),
                    Look.SOFT,
                    enabled = !check.busy && code.length >= 6,
                ) {
                    check.signIn(code) { code = "" }
                }
            }
    }
}
