package com.marck.estoque

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Fala em voz alta (voz do próprio celular, funciona sem internet). */
class Fala(ctx: Context) {
    private var pronto = false
    private var pendente: Pair<String, String>? = null
    private val principal = Handler(Looper.getMainLooper())

    /** Chamado quando termina de falar uma pergunta de confirmação. */
    var aoTerminarPergunta: (() -> Unit)? = null

    private lateinit var tts: TextToSpeech

    init {
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts.language = Locale("pt", "BR")
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == PERGUNTA) principal.post { aoTerminarPergunta?.invoke() }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {}
                })
                pronto = true
                pendente?.let { (texto, id) -> falar(texto, id) }
                pendente = null
            }
        }
    }

    fun falar(texto: String, id: String = AVISO) {
        val limpo = texto.replace("–", ",").replace("nº", "número")
        if (!pronto) { pendente = limpo to id; return }
        tts.speak(limpo, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    fun perguntar(texto: String) = falar(texto, PERGUNTA)

    fun parar() {
        if (pronto) tts.stop()
    }

    fun fechar() {
        try { tts.shutdown() } catch (_: Exception) {}
    }

    companion object {
        const val AVISO = "aviso"
        const val PERGUNTA = "pergunta"
    }
}

/** Botão do microfone + janelas de confirmação e resposta. Fica por cima de todas as telas. */
@Composable
fun ControleVoz(vm: EstoqueViewModel, mostrarBotao: Boolean, modifier: Modifier = Modifier) {
    val ouvir = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val alternativas = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        if (r.resultCode == Activity.RESULT_OK && alternativas.isNotEmpty()) vm.ouviu(alternativas)
    }

    fun abrirMicrofone(dica: String) {
        vm.fala.parar()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PROMPT, dica)
        }
        try {
            ouvir.launch(intent)
        } catch (e: ActivityNotFoundException) {
            vm.aviso = "Este celular não tem reconhecimento de voz. Instale ou atualize o app Google."
        }
    }

    // Depois de perguntar "Confirma?", já abre o microfone para ouvir "sim" ou "não"
    LaunchedEffect(vm.pedirEscuta) {
        if (vm.pedirEscuta) {
            vm.pedirEscuta = false
            abrirMicrofone("Fale \"sim\" ou \"não\"")
        }
    }

    if (mostrarBotao && vm.vozPendente == null && vm.vozResposta == null) {
        FloatingActionButton(
            onClick = { abrirMicrofone(dicaDaTela(vm)) },
            containerColor = Cores.Laranja,
            contentColor = Color.White,
            modifier = modifier,
        ) {
            Icon(Icons.Filled.Mic, contentDescription = "Falar um comando")
        }
    }

    vm.vozPendente?.let { acao ->
        AlertDialog(
            onDismissRequest = { vm.cancelarVoz() },
            title = { Text("Confirma?") },
            text = {
                Column {
                    Text(acao.descricao, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    if (vm.vozOuvido.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Você falou: \"${vm.vozOuvido}\"", color = Cores.Cinza, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.executarVoz(acao) }) { Text("Confirmar", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { abrirMicrofone("Fale \"sim\" ou \"não\"") }) {
                        Icon(Icons.Filled.Mic, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Falar")
                    }
                    TextButton(onClick = { vm.cancelarVoz() }) { Text("Cancelar", color = Cores.Vermelho) }
                }
            },
        )
    }

    vm.vozResposta?.let { resposta ->
        AlertDialog(
            onDismissRequest = { vm.fecharResposta() },
            title = { Text("Estoque") },
            text = {
                Column {
                    Text(resposta, fontSize = 17.sp)
                    if (vm.vozOuvido.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Você falou: \"${vm.vozOuvido}\"", color = Cores.Cinza, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.fecharResposta() }) { Text("OK") } },
            dismissButton = {
                TextButton(onClick = { vm.fecharResposta(); abrirMicrofone(dicaDaTela(vm)) }) {
                    Icon(Icons.Filled.Mic, null)
                    Spacer(Modifier.width(4.dp))
                    Text("Falar de novo")
                }
            },
        )
    }
}

/** Exemplo que aparece na janela do microfone, conforme a tela aberta. */
private fun dicaDaTela(vm: EstoqueViewModel): String {
    val p = (vm.tela as? Tela.DetalhePallet)?.let { vm.pallet(it.palletId) }
    return when (p?.status) {
        Status.ESTOQUE -> "Ex.: \"tira pra mistura\", \"mistura OP 45\", \"recontagem 780\""
        Status.RETIRADO -> "Ex.: \"sobrou 500\" ou \"usou tudo\""
        else -> "Ex.: \"entrada de 800 quilos de PP preto da RG\" ou \"quanto tem de margarina?\""
    }
}

@Composable
internal fun TelaAjudaVoz(vm: EstoqueViewModel) {
    Pagina {
        Cabecalho("Comandos de voz", voltar = { vm.voltar() })
        Text(
            "Toque no microfone laranja e fale. Antes de mudar o estoque, o app repete o que entendeu e pergunta " +
                "\"Confirma?\". Responda \"sim\" ou \"não\", falando ou tocando.",
            fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        GrupoAjuda(
            "Chegou material",
            "\"Entrada de 800 quilos de PP preto da RG\"",
            "\"Chegaram 32 sacos de margarina da Vitaciclo\" (conta 25 kg por saco)",
            "Depois de confirmar, já abre a etiqueta para imprimir.",
        )
        GrupoAjuda(
            "Tirar para a mistura",
            "Escaneie a etiqueta, toque no microfone e fale \"tira pra mistura\" ou \"mistura OP 45\"",
            "Sem escanear: \"tira o PP preto da RG pra mistura\" (pega o mais antigo)",
            "\"Tira o pallet 3 do PP preto da RG\"",
        )
        GrupoAjuda(
            "Voltou da mistura",
            "Com o pallet aberto: \"sobrou 500\" ou só \"500\"",
            "\"Sobrou 300 do pallet 2 da margarina da Vitaciclo\"",
            "\"Usou tudo\" · \"acabou\"",
        )
        GrupoAjuda(
            "Corrigir",
            "\"Recontagem 780\" (com o pallet aberto)",
            "\"Desfaz\" (cancela a última retirada, volta ou finalização)",
        )
        GrupoAjuda(
            "Perguntar (só responde, não muda nada)",
            "\"Quanto tem de PP preto?\"",
            "\"O que está faltando?\" · \"O que tem na mistura?\"",
            "\"Quanto tem no estoque?\"",
        )
        GrupoAjuda(
            "Abrir telas",
            "\"Abre a câmera\" · \"Mostra o histórico\" · \"Abre o relatório\"",
        )
        Text(
            "Dica: fale o nome do produto e do fornecedor do jeito que está cadastrado. " +
                "Para funcionar sem internet, baixe o idioma Português (Brasil) para uso offline nas configurações de voz do Google.",
            color = Cores.Cinza, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun GrupoAjuda(titulo: String, vararg exemplos: String) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Mic, null, tint = Cores.Laranja)
                Spacer(Modifier.width(6.dp))
                Text(titulo, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Spacer(Modifier.height(4.dp))
            exemplos.forEach { Text("• $it", fontSize = 14.sp, modifier = Modifier.padding(vertical = 2.dp)) }
        }
    }
}
