package com.deepai.remote

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deepai.remote.ui.AppRoot
import com.deepai.remote.ui.AppViewModel
import com.deepai.remote.ui.theme.DeepAiRemoteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            DeepAiRemoteTheme(darkTheme = true) {
                val appViewModel: AppViewModel = viewModel()
                AppRoot(viewModel = appViewModel)
            }
        }
    }
}