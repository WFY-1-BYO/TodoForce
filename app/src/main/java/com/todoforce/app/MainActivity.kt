package com.todoforce.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.todoforce.app.ui.AppRoot
import com.todoforce.app.ui.theme.TodoForceTheme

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
}
