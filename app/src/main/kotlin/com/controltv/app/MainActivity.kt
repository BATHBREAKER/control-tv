package com.controltv.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.controltv.app.ui.App
import com.controltv.app.ui.ControlTheme

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        super.onCreate(savedInstanceState)
        setContent { ControlTheme { App(model) } }
    }

    override fun onStart() {
        super.onStart()
        model.onStart()
    }

    override fun onStop() {
        model.onStop()
        super.onStop()
    }
}
