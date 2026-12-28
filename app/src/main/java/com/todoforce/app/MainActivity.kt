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

    override fun onResume() {
        super.onResume()
        // N3：App 内改动（新建/完成/删除）后把桌面小组件刷新到最新
        TodayWidgetProvider.requestRefresh(this)
    }
}
