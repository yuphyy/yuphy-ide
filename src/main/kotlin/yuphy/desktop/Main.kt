// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop

import java.nio.file.Path
import javax.swing.UIManager
import kotlin.system.exitProcess
import yuphy.desktop.common.MAC
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.infrastructure.system.HomeFolder
import yuphy.desktop.infrastructure.system.InstanceLock
import yuphy.desktop.infrastructure.system.StartRequests
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.window.WindowStart
import yuphy.desktop.ui.window.showWindow
import yuphy.engine.AgentEngine
import yuphy.engine.common.Product

/** Puts the parts of the program together and opens the window. Nothing else knows all of them. */
fun main(args: Array<String>) {
    val options = StartOptions(args)
    if (options.invalidFolder) {
        System.err.println(
            "Cannot decode the project path. Use a UTF-8 locale and open the folder again."
        )
    }
    prepareSystem()
    val home = HomeFolder.find(System.getenv(), Path.of(System.getProperty("user.home")))
    val services = DesktopServices(home)
    Thread.setDefaultUncaughtExceptionHandler { _, e -> services.log("Unexpected error", e) }
    val requests = StartRequests(home)
    if (!InstanceLock(home).also { instance = it }.first) {
        // the second one hands its folder over to the first and leaves
        if (!options.invalidFolder) requests.send(options.request)
        exitProcess(0)
    }
    requests.take() // what nobody has read in time is not for this start
    val app = App(services, AgentEngine(services))
    try {
        app.start()
    } catch (e: Exception) {
        services.log("The program did not start", e)
        System.err.println("${Product.NAME} did not start: $e")
        exitProcess(1)
    }
    showWindow(
        app,
        WindowStart(if (options.invalidFolder) "" else options.folder, options.chat, options.check),
        requests::take,
    )
}

/** Must live as long as the program does. */
private var instance: InstanceLock? = null

/** The settings of Java that must be there before the first window and the first connection. */
private fun prepareSystem() {
    System.setProperty("java.net.useSystemProxies", "true")
    System.setProperty("apple.awt.application.name", Product.NAME)
    System.setProperty("apple.awt.application.appearance", "system")
    runCatching {
        if (WINDOWS || MAC) UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
    }
}
