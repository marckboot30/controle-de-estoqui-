package com.marck.estoque

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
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
    /** Tela pedida pelo botão da tela inicial ("abre o histórico"). */
    private val destino = mutableStateOf<Destino?>(null)

    private fun lerDestino(i: Intent?) {
        val nome = i?.getStringExtra(EXTRA_DESTINO) ?: return
        destino.value = Destino.entries.firstOrNull { it.name == nome }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        lerDestino(intent)
    }

    override fun onResume() {
        super.onResume()
        // O Bot só pode ligar o microfone em segundo plano a partir do app aberto
        Bot.iniciarSeLigado(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lerDestino(intent)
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
                val vm: EstoqueViewModel = viewModel()
                val d = destino.value
                LaunchedEffect(d) {
                    if (d != null) { vm.irPara(d); destino.value = null }
                }
                App(vm)
            }
        }
    }

    companion object {
        const val EXTRA_DESTINO = "destino"
    }
}
