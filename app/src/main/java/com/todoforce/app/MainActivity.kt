package com.todoforce.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.todoforce.app.ui.AppRoot
import com.todoforce.app.ui.theme.TodoForceTheme
import com.todoforce.app.widget.TodayWidgetProvider

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TodoForceTheme {
                AppRoot()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // V2.2：App 在前台时保持本机互传 / MCP 服务就绪，任一端点「一键同步」即可互相发现
        com.todoforce.app.net.LanSyncHost.ensureStarted(this)
    }

    override fun onResume() {
        super.onResume()
        // N3：App 内改动（新建/完成/删除）后把桌面小组件刷新到最新
        TodayWidgetProvider.requestRefresh(this)
    }
}
