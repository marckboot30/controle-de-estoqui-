package com.marck.estoque

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel

object Cores {
    val Verde = Color(0xFF2E7D32)
    val VerdeClaro = Color(0xFFE8F5E9)
    val Laranja = Color(0xFFEF6C00)
    val LaranjaClaro = Color(0xFFFFF3E0)
    val Cinza = Color(0xFF757575)
    val CinzaClaro = Color(0xFFEEEEEE)
    val Vermelho = Color(0xFFC62828)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Cores.Verde,
                    primaryContainer = Cores.VerdeClaro,
                    onPrimaryContainer = Cores.Verde,
                    secondary = Cores.Laranja,
                    secondaryContainer = Cores.VerdeClaro,
                    onSecondaryContainer = Cores.Verde,
                    background = Color(0xFFF7F7F7),
                    surface = Color.White,
                )
            ) {
                App(viewModel())
            }
        }
    }
}
