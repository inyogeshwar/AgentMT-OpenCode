package com.inyogeshwar.agentmt.desktop

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.inyogeshwar.agentmt.desktop.ui.App

const val DESKTOP_VERSION = "1.0.0"

fun main(args: Array<String>) {
    val container = DesktopContainer()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "AgentMT",
            icon = painterResource("agentmt-icon.png"),
            state = rememberWindowState(size = DpSize(1240.dp, 820.dp)),
        ) {
            window.minimumSize = java.awt.Dimension(880, 560)
            App(container)
        }
    }
}
