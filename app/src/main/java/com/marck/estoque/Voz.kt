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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Dados do estoque, um só para o app inteiro (telas, botão da tela inicial e Bot). */
object Banco {
    private var armazem: Armazem? = null
    private val estado = mutableStateOf(Dados())
    val dados: Dados get() = estado.value

    @Synchronized
    fun iniciar(ctx: Context) {
        if (armazem != null) return
        val a = Armazem(File(ctx.applicationContext.filesDir, "estoque.json"))
        armazem = a
        estado.value = a.carregar()
    }

    @Synchronized
    fun salvar(novo: Dados) {
        estado.value = novo
        armazem?.salvar(novo)
    }
}

/** Fala em voz alta (voz do próprio celular, funciona sem internet). Uma só para o app inteiro. */
class Fala private constructor(ctx: Context) {
    private var pronto = false
    private var falhou = false
    private var pendente: Pair<String, String>? = null
    private val principal = Handler(Looper.getMainLooper())
    private val aoTerminar = ConcurrentHashMap<String, () -> Unit>()
    private var contador = 0

    private lateinit var tts: TextToSpeech

    // ---- Volume: na fábrica tem barulho, então a voz sobe o volume de mídia enquanto fala ----
    private val audio = ctx.applicationContext.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
    private var volumeAntes: Int? = null
    @Volatile private var ultimaFala: String? = null

    private fun aumentarVolume() {
        try {
            val st = android.media.AudioManager.STREAM_MUSIC
            val max = audio.getStreamMaxVolume(st)
            val alvo = (max * 0.9).toInt().coerceAtLeast(1)
            val atual = audio.getStreamVolume(st)
            if (atual < alvo) {
                if (volumeAntes == null) volumeAntes = atual
                audio.setStreamVolume(st, alvo, 0)
            }
        } catch (_: Exception) {}
    }

    private fun restaurarVolume() {
        try {
            volumeAntes?.let { audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, it, 0) }
        } catch (_: Exception) {}
        volumeAntes = null
    }

    init {
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val br = Locale("pt", "BR")
                tts.language = br
                // A melhor voz em português do Brasil que funciona sem internet
                try {
                    tts.voices
                        ?.filter { it.locale.language == "pt" && it.locale.country == "BR" && !it.isNetworkConnectionRequired }
                        ?.maxByOrNull { it.quality }
                        ?.let { tts.voice = it }
                } catch (_: Exception) {}
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == ultimaFala) principal.postDelayed({ if (!tts.isSpeaking) restaurarVolume() }, 400)
                        terminou(utteranceId)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = terminou(utteranceId)
                    override fun onError(utteranceId: String?, errorCode: Int) = terminou(utteranceId)
                })
                pronto = true
                pendente?.let { (texto, id) -> ultimaFala = id; aumentarVolume(); tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, id) }
                pendente = null
            } else {
                falhou = true
                pendente?.let { terminou(it.second) }
                pendente = null
            }
        }
    }

    private fun terminou(id: String?) {
        val f = id?.let { aoTerminar.remove(it) } ?: return
        principal.post { f() }
    }

    /** Fala o texto. [depois] é chamado quando terminar de falar. */
    fun falar(texto: String, depois: (() -> Unit)? = null) {
        val limpo = texto.replace("–", ",").replace("nº", "número")
        val id = "fala${contador++}"
        if (depois != null) aoTerminar[id] = depois
        when {
            falhou -> terminou(id)
            !pronto -> {
                pendente?.let { terminou(it.second) }
                pendente = limpo to id
            }
            else -> {
                // O que estava falando é cortado: libera quem esperava por ele
                aoTerminar.keys.filter { it != id }.forEach { terminou(it) }
                ultimaFala = id
                aumentarVolume()
                tts.speak(limpo, TextToSpeech.QUEUE_FLUSH, null, id)
            }
        }
    }

    fun parar() {
        if (pronto) tts.stop()
        restaurarVolume()
    }

    companion object {
        @Volatile private var instancia: Fala? = null
        fun de(ctx: Context): Fala = instancia ?: synchronized(this) {
            instancia ?: Fala(ctx.applicationContext).also { instancia = it }
        }
    }
}

/** Botão do microfone + janelas de confirmação e resposta. Fica por cima de todas as telas. */
@Composable
fun ControleVoz(
    vm: EstoqueViewModel,
    mostrarBotao: Boolean,
    modifier: Modifier = Modifier,
    /** Abre o microfone assim que aparece (botão da tela inicial). */
    abrirAoIniciar: Boolean = false,
    /** Chamado quando não tem mais nada para ouvir nem mostrar (fecha a janela do botão). */
    aoTerminar: (() -> Unit)? = null,
) {
    var ouvindo by remember { mutableStateOf(false) }
    var iniciou by remember { mutableStateOf(false) }
    val ouvir = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        ouvindo = false
        val alternativas = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        if (r.resultCode == Activity.RESULT_OK && alternativas.isNotEmpty()) vm.ouviu(alternativas)
    }

    fun abrirMicrofone(dica: String) {
        vm.fala.parar()
        iniciou = true
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PROMPT, dica)
        }
        try {
            ouvindo = true
            ouvir.launch(intent)
        } catch (e: ActivityNotFoundException) {
            ouvindo = false
            vm.aviso = "Este celular não tem reconhecimento de voz. Instale ou atualize o app Google."
        }
    }

    LaunchedEffect(Unit) {
        if (abrirAoIniciar) abrirMicrofone(dicaDaTela(vm))
    }

    // Janela do botão da tela inicial: fecha quando não sobrou nada para fazer
    LaunchedEffect(iniciou, ouvindo, vm.vozPendente, vm.vozResposta, vm.pedirEscuta) {
        if (aoTerminar != null && iniciou && !ouvindo && vm.vozPendente == null && vm.vozResposta == null && !vm.pedirEscuta) {
            aoTerminar()
        }
    }

    // Depois de perguntar "Confirma?", já abre o microfone para ouvir "sim" ou "não"
    LaunchedEffect(vm.pedirEscuta) {
        if (vm.pedirEscuta) {
            vm.pedirEscuta = false
            abrirMicrofone(if (vm.prefixoPergunta != null) (vm.vozResposta ?: "Responda") else "Fale \"sim\" ou \"não\"")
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
            confirmButton = {
                TextButton(onClick = { vm.fecharResposta() }) { Text(if (vm.prefixoPergunta != null) "Fechar" else "OK") }
            },
            dismissButton = {
                val respondendo = vm.prefixoPergunta != null
                TextButton(onClick = {
                    if (!respondendo) vm.fecharResposta()
                    abrirMicrofone(if (respondendo) resposta else dicaDaTela(vm))
                }) {
                    Icon(Icons.Filled.Mic, null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (respondendo) "Responder" else "Falar de novo")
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
            "Se faltar alguma coisa no que você falou, ele pergunta só o que falta (ex.: \"De qual fornecedor?\") " +
                "e já abre o microfone para a resposta.",
            fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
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
            "\"Quanto tem de PP preto da RG?\"",
            "\"Quanto tem?\" → ele pergunta \"De qual material?\" e você responde",
            "Produto com vários fornecedores: fala o total e pergunta qual (responda o fornecedor ou \"não\")",
            "\"O que está faltando?\" · \"O que tem na mistura?\" (fala até 5)",
            "\"Resumo geral\" (tudo do estoque)",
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
