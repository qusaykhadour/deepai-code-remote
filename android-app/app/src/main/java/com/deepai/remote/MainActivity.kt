package com.deepai.remote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deepai.remote.ui.AppRoot
import com.deepai.remote.ui.AppViewModel
import com.deepai.remote.ui.theme.DeepAiRemoteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DeepAiRemoteTheme {
                val appViewModel: AppViewModel = viewModel()
                AppRoot(viewModel = appViewModel)
            }
        }
    }
}
