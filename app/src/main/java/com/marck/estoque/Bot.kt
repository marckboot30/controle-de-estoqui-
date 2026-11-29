package com.marck.estoque

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import java.io.File
import java.util.Locale

/** Liga/desliga o "Bot" (chamar pelo nome com o app fechado). */
object Bot {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("bot", Context.MODE_PRIVATE)

    fun ligado(ctx: Context) = prefs(ctx).getBoolean("ligado", false)

    /** Como chamar o Bot (dá pra trocar). */
    fun nome(ctx: Context): String = prefs(ctx).getString("nome", null)?.takeIf { it.isNotBlank() } ?: "Bot"

    fun mudarNome(ctx: Context, novo: String) {
        prefs(ctx).edit().putString("nome", novo.trim()).remove("aprendidas").apply()
    }

    /** Como a voz offline escreveu o nome quando você treinou (ex.: "body"). */
    fun aprendidas(ctx: Context): Set<String> = prefs(ctx).getStringSet("aprendidas", emptySet()).orEmpty()

    fun salvarAprendidas(ctx: Context, formas: Set<String>) {
        prefs(ctx).edit().putStringSet("aprendidas", aprendidas(ctx) + formas).apply()
    }

    fun limparAprendidas(ctx: Context) {
        prefs(ctx).edit().remove("aprendidas").apply()
    }

    /** Todas as formas que acordam o Bot. */
    fun formas(ctx: Context): Set<String> {
        val n = Interprete.preparar(nome(ctx))
        val padrao = if (n == "bot") FORMAS_BOT else emptySet()
        return padrao + n + aprendidas(ctx)
    }

    private val FORMAS_BOT = setOf("bot", "bote", "boti", "botte", "boto", "bots", "both", "body", "bode")

    /** Palavras comuns demais para servir de nome (acordaria à toa). */
    val COMUNS = setOf(
        "o", "a", "e", "de", "da", "do", "que", "pode", "boa", "bom", "vai", "nao", "sim", "ok", "ta", "eu",
        "um", "uma", "isso", "aqui", "ali", "la", "so", "mas", "pra", "para", "com", "se", "ja", "tem",
    )

    fun temMicrofone(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun ligar(ctx: Context) {
        prefs(ctx).edit().putBoolean("ligado", true).apply()
        iniciarSeLigado(ctx)
    }

    fun desligar(ctx: Context) {
        prefs(ctx).edit().putBoolean("ligado", false).apply()
        ctx.stopService(Intent(ctx, BotServico::class.java))
    }

    /** Chamado quando o app abre: o Android só deixa ligar o microfone em segundo plano a partir do app aberto. */
    fun iniciarSeLigado(ctx: Context) {
        if (!ligado(ctx) || !temMicrofone(ctx)) return
        try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, BotServico::class.java))
        } catch (_: Exception) {}
    }
}

/**
 * Fica ouvindo a palavra "Bot" (offline, com o Vosk). Quando ouve: fala "Oi", escuta o comando
 * com o reconhecimento do Google, responde falando e, se for mudar o estoque, pergunta "Confirma?".
 */
class BotServico : Service() {
    private lateinit var vm: EstoqueViewModel
    private val principal = Handler(Looper.getMainLooper())
    private var modelo: Model? = null
    private var vosk: SpeechService? = null
    private var google: SpeechRecognizer? = null
    private var pendente: Acao? = null
    /** O Bot fez uma pergunta ("De qual material?"): a próxima fala completa o comando. */
    private var prefixo: String? = null
    private var repeticoes = 0
    private var tentativas = 0
    private var trava: PowerManager.WakeLock? = null
    private var carregando = false
    private var ativo = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        vm = EstoqueViewModel(application).also { it.semTela = true }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CANAL, "Bot (chamar pelo nome)", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == PARAR) {
            Bot.desligar(this)
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(ID, notificacao("Diga \"${Bot.nome(this)}\" e espere o \"Oi\""), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(ID, notificacao("Diga \"${Bot.nome(this)}\" e espere o \"Oi\""))
            }
        } catch (e: Exception) {
            // O Android não deixou ligar o microfone agora (ex.: app fechado depois de reiniciar)
            stopSelf()
            return START_NOT_STICKY
        }
        if (trava == null) {
            trava = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "estoque:bot").apply { setReferenceCounted(false); acquire() }
        }
        if (modelo == null) carregarModelo() else if (vosk == null && google == null) ouvirNome()
        return START_STICKY
    }

    override fun onDestroy() {
        ativo = false
        pararVosk()
        pararGoogle()
        try { modelo?.close() } catch (_: Exception) {}
        modelo = null
        trava?.let { if (it.isHeld) it.release() }
        trava = null
        super.onDestroy()
    }

    // ---------- Modelo de voz offline ----------

    private fun carregarModelo() {
        if (carregando) return
        carregando = true
        avisar("Preparando o Bot…")
        Thread {
            val m = try {
                Model(copiarModelo().absolutePath)
            } catch (e: Throwable) {
                null
            }
            principal.post {
                carregando = false
                if (!ativo) { try { m?.close() } catch (_: Exception) {}; return@post }
                if (m == null) {
                    avisar("Não consegui carregar a voz do Bot")
                } else {
                    modelo = m
                    ouvirNome()
                }
            }
        }.start()
    }

    /** O modelo vem dentro do app (assets/model-pt); o Vosk precisa dele como pasta comum. */
    private fun copiarModelo(): File {
        val destino = File(filesDir, "model-pt")
        val versao = try { assets.open("model-pt/versao").bufferedReader().readText().trim() } catch (_: Exception) { "?" }
        val marca = File(destino, ".versao")
        if (marca.exists() && marca.readText().trim() == versao) return destino
        destino.deleteRecursively()
        fun copiar(caminho: String, alvo: File) {
            val filhos = assets.list(caminho).orEmpty()
            if (filhos.isEmpty()) {
                alvo.parentFile?.mkdirs()
                assets.open(caminho).use { i -> alvo.outputStream().use { o -> i.copyTo(o) } }
            } else {
                alvo.mkdirs()
                filhos.forEach { copiar("$caminho/$it", File(alvo, it)) }
            }
        }
        copiar("model-pt", destino)
        marca.writeText(versao)
        return destino
    }

    // ---------- 1) Esperando o nome ----------

    private fun ouvirNome() {
        if (!ativo) return
        val m = modelo ?: return
        pararGoogle()
        pararVosk()
        pendente = null
        prefixo = null
        try {
            val rec = Recognizer(m, 16000f).apply { setWords(true) }
            vosk = SpeechService(rec, 16000f).also { it.startListening(ouvinteNome) }
            avisar("Diga \"${Bot.nome(this)}\" e espere o \"Oi\"")
        } catch (e: Exception) {
            avisar("Microfone ocupado. Tentando de novo…")
            principal.postDelayed({ ouvirNome() }, 5000)
        }
    }

    private val ouvinteNome = object : org.vosk.android.RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {}
        override fun onResult(hypothesis: String?) {
            if (hypothesis == null) return
            val bruto = try { JSONObject(hypothesis).optString("text") } catch (_: Exception) { "" }
            val texto = Interprete.preparar(bruto)
            if (texto.isBlank()) return
            // Tela "Ensinar minha voz" aberta: só anota o que ouviu
            treino?.let { t -> principal.post { t(texto) }; return }
            if (chamou(texto)) {
                principal.post { acordou() }
            } else {
                // Mostra o que ouviu, para ajustar o nome se ele não acordar
                principal.post { avisar("Diga \"${Bot.nome(this@BotServico)}\" · ouvi: \"${texto.take(40)}\"") }
            }
        }
        override fun onFinalResult(hypothesis: String?) {}
        override fun onError(exception: Exception?) {
            principal.post { pararVosk(); principal.postDelayed({ ouvirNome() }, 3000) }
        }
        override fun onTimeout() {}
    }

    /**
     * "Bot" falado sozinho (com uma pausa depois). Frases compridas com "bote" no meio
     * ("bote isso ali") não contam, para não acordar à toa.
     */
    private fun chamou(texto: String): Boolean {
        val palavras = texto.split(" ").filter { it.isNotBlank() }
        if (palavras.isEmpty() || palavras.size > 3) return false
        val frase = " ${palavras.joinToString(" ")} "
        return Bot.formas(this).any { f -> f.isNotBlank() && frase.contains(" $f ") }
    }

    private fun acordou() {
        pararVosk()
        vm.fala.falar("Oi") { ouvirComando() }
    }

    // ---------- 2) Ouvindo o comando ----------

    private fun ouvirComando() {
        if (!ativo) return
        pararGoogle()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            vm.fala.falar("Este celular não tem reconhecimento de voz.") { ouvirNome() }
            return
        }
        avisar(
            when {
                pendente != null -> "Fale \"sim\" ou \"não\""
                prefixo != null -> "Ouvindo a resposta…"
                else -> "Ouvindo…"
            }
        )
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        google = sr
        sr.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onResults(results: Bundle?) {
                val alts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                pararGoogle()
                if (alts.isEmpty()) naoOuviu() else tratar(alts)
            }
            override fun onError(error: Int) {
                pararGoogle()
                naoOuviu()
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        try {
            sr.startListening(intent)
        } catch (e: Exception) {
            pararGoogle()
            ouvirNome()
        }
    }

    private fun naoOuviu() {
        if (pendente != null && ++tentativas < 2) {
            vm.fala.falar("Não ouvi. Confirma? Sim ou não?") { ouvirComando() }
        } else if (pendente != null) {
            pendente = null
            vm.fala.falar("Cancelado.") { ouvirNome() }
        } else if (prefixo != null) {
            prefixo = null
            vm.fala.falar("Não ouvi. Me chame de novo.") { ouvirNome() }
        } else {
            ouvirNome()
        }
    }

    private fun tratar(alts: List<String>) {
        val p = pendente
        if (p != null) {
            when (Interprete.simOuNao(alts)) {
                true -> { pendente = null; vm.executarVoz(p) { ouvirNome() } }
                false -> { pendente = null; vm.fala.falar("Cancelado.") { ouvirNome() } }
                null -> naoOuviu()
            }
            return
        }
        val pre = prefixo
        prefixo = null
        if (pre != null && Interprete.recusou(alts)) {
            vm.fala.falar("Tá bom.") { ouvirNome() }
            return
        }
        when (val r = Interprete.interpretar(alts, vm.dados, null, vm.ultimaMistura, prefixo = pre)) {
            is Resultado.Ok -> when (val a = r.acao) {
                is Acao.Responder -> vm.fala.falar(a.descricao) { ouvirNome() }
                is Acao.Navegar -> vm.fala.falar("Pra isso, abra o app.") { ouvirNome() }
                else -> {
                    pendente = a
                    tentativas = 0
                    vm.fala.falar(a.descricao + ". Confirma?") { ouvirComando() }
                }
            }
            is Resultado.Duvida -> vm.fala.falar(r.mensagem) { ouvirNome() }
            is Resultado.Pergunta -> {
                if (pre != null && r.prefixo == pre && ++repeticoes >= 2) {
                    repeticoes = 0
                    vm.fala.falar("Não entendi. Me chame de novo.") { ouvirNome() }
                } else {
                    if (pre == null) repeticoes = 0
                    prefixo = r.prefixo
                    vm.fala.falar(r.mensagem) { ouvirComando() }
                }
            }
            Resultado.NaoEntendi -> vm.fala.falar("Não entendi. Me chame de novo.") { ouvirNome() }
        }
    }

    // ---------- Ajudantes ----------

    private fun pararVosk() {
        vosk?.let { try { it.stop(); it.shutdown() } catch (_: Exception) {} }
        vosk = null
    }

    private fun pararGoogle() {
        google?.let { try { it.destroy() } catch (_: Exception) {} }
        google = null
    }

    private fun notificacao(texto: String): Notification {
        val abrir = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val parar = PendingIntent.getService(
            this, 1, Intent(this, BotServico::class.java).setAction(PARAR), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Bot do Estoque")
            .setContentText(texto)
            .setOngoing(true)
            .setContentIntent(abrir)
            .addAction(0, "Desligar", parar)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun avisar(texto: String) {
        try {
            getSystemService(NotificationManager::class.java).notify(ID, notificacao(texto))
        } catch (_: Exception) {}
    }

    companion object {
        private const val CANAL = "bot"
        private const val ID = 7
        private const val PARAR = "parar"
        /** Quando a tela "Ensinar minha voz" está aberta, recebe tudo o que o Bot ouve. */
        @Volatile var treino: ((String) -> Unit)? = null
    }
}

/** Botão "Bot" na tela inicial: toca, fala, ele responde. Não precisa abrir o app. */
class BotWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pi = PendingIntent.getActivity(
            ctx, 2,
            Intent(ctx, VozActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        ids.forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_bot)
            v.setOnClickPendingIntent(R.id.botao, pi)
            mgr.updateAppWidget(id, v)
        }
    }
}

/** Janela transparente aberta pelo botão da tela inicial: abre o microfone, responde e fecha. */
class VozActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Cores.Verde, secondary = Cores.Laranja)) {
                val vm: EstoqueViewModel = viewModel()
                vm.semTela = true
                ControleVoz(vm, mostrarBotao = false, abrirAoIniciar = true, aoTerminar = {
                    vm.destinoExterno?.let { d ->
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .putExtra(MainActivity.EXTRA_DESTINO, d.name)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        )
                    }
                    finish()
                })
            }
        }
    }
}

// =====================================================================
// Tela de configuração
// =====================================================================

@Composable
internal fun TelaConfigBot(vm: EstoqueViewModel) {
    val ctx = LocalContext.current
    var ligado by remember { mutableStateOf(Bot.ligado(ctx)) }
    val permissoes = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.RECORD_AUDIO] == true || Bot.temMicrofone(ctx)) {
            Bot.ligar(ctx)
            ligado = true
            vm.aviso = "Bot ligado. Diga \"${Bot.nome(ctx)}\" e espere o \"Oi\"."
        } else {
            vm.aviso = "Sem permissão do microfone o Bot não funciona"
        }
    }

    fun ligar() {
        val pedir = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) pedir += Manifest.permission.POST_NOTIFICATIONS
        permissoes.launch(pedir.toTypedArray())
    }

    Pagina {
        Cabecalho("Bot", voltar = { vm.voltar() })

        CartaoBot("Botão na tela inicial") {
            Text(
                "Um botão de microfone na tela inicial do celular. Toque, fale (ex.: \"quanto tem de PP preto?\") " +
                    "e ele responde, sem abrir o app. Não gasta bateria.",
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(10.dp))
            BotaoGrande("Adicionar na tela inicial") {
                val mgr = ctx.getSystemService(AppWidgetManager::class.java)
                val ok = try {
                    mgr != null && mgr.isRequestPinAppWidgetSupported &&
                        mgr.requestPinAppWidget(ComponentName(ctx, BotWidget::class.java), null, null)
                } catch (_: Exception) { false }
                if (!ok) vm.aviso = "Segure o dedo num espaço vazio da tela inicial → Widgets → Estoque → Bot"
            }
            Text(
                "Se não aparecer: segure o dedo num espaço vazio da tela inicial → Widgets → Estoque → Bot.",
                color = Cores.Cinza, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
            )
        }

        CartaoBot("Chamar pelo nome") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ouvir \"Bot\" com o app fechado", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(if (ligado) "Ligado" else "Desligado", color = if (ligado) Cores.Verde else Cores.Cinza, fontSize = 14.sp)
                }
                Switch(checked = ligado, onCheckedChange = { quer ->
                    if (quer) ligar() else { Bot.desligar(ctx); ligado = false }
                })
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Como usar: fale \"Bot\", espere ele responder \"Oi\" e aí fale o comando. " +
                    "Ex.: \"quanto tem de margarina?\" ou \"sobrou 300 do pallet 2 da margarina da Vitaciclo\". " +
                    "Para mudar o estoque ele pergunta \"Confirma?\" e você responde \"sim\" ou \"não\".",
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "• Gasta mais bateria (o microfone fica ligado).\n" +
                    "• Fica uma notificação \"Bot do Estoque\"; dá pra desligar por ela.\n" +
                    "• Se o celular reiniciar, abra o app uma vez para o Bot voltar.\n" +
                    "• Com muito barulho ou conversa perto ele pode acordar à toa ou não ouvir.",
                color = Cores.Cinza, fontSize = 14.sp,
            )
        }

        CartaoTreino(vm, ligado)

        CartaoBot("Celular Xiaomi / Redmi / Poco") {
            Text(
                "Esses celulares fecham apps em segundo plano. Para o Bot não parar sozinho:\n" +
                    "1. Toque em \"Bateria\" abaixo e escolha \"Sem restrições\".\n" +
                    "2. Em Configurações do app, ative \"Inicialização automática\".",
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(10.dp))
            BotaoSecundario("Bateria (sem restrições)") {
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                try { ctx.startActivity(i) } catch (_: Exception) {
                    try { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) {}
                }
            }
            Spacer(Modifier.height(8.dp))
            BotaoSecundario("Configurações do app") {
                try {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                } catch (_: Exception) {}
            }
        }
    }
}

@Composable
private fun CartaoBot(titulo: String, conteudo: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(titulo, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))
            conteudo()
        }
    }
}

/** Trocar o nome e ensinar como a voz offline escreve o nome falado por você. */
@Composable
private fun CartaoTreino(vm: EstoqueViewModel, ligado: Boolean) {
    val ctx = LocalContext.current
    var nome by remember { mutableStateOf(Bot.nome(ctx)) }
    var aprendidas by remember { mutableStateOf(Bot.aprendidas(ctx)) }
    var gravando by remember { mutableStateOf(false) }
    val ouvidas = remember { mutableStateListOf<String>() }

    // Ao sair da tela, para de gravar
    DisposableEffect(Unit) { onDispose { BotServico.treino = null } }

    CartaoBot("Ensinar minha voz") {
        Text(
            "Fale o nome algumas vezes e o Bot aprende como ele escuta a sua voz. " +
                "Nomes de 2 ou 3 sílabas, diferentes de palavras do dia a dia, funcionam melhor (ex.: Jarvis, Galpão).",
            fontSize = 15.sp,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = nome, onValueChange = { nome = it.take(20) },
            label = { Text("Nome do Bot") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (nome.trim() != Bot.nome(ctx) && nome.isNotBlank()) {
            TextButton(onClick = {
                Bot.mudarNome(ctx, nome)
                aprendidas = emptySet()
                vm.aviso = "Agora chame de \"${nome.trim()}\". Ensine sua voz de novo."
            }) { Text("Salvar nome") }
        }
        Spacer(Modifier.height(10.dp))

        if (!gravando) {
            BotaoGrande("Gravar minha voz", habilitado = ligado) {
                ouvidas.clear()
                BotServico.treino = { t -> if (ouvidas.size < 12) ouvidas += t }
                gravando = true
            }
            if (!ligado) {
                Text("Ligue \"Chamar pelo nome\" acima para gravar.", color = Cores.Cinza, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 6.dp))
            }
        } else {
            Text(
                "Fale \"${Bot.nome(ctx)}\" agora, umas 5 vezes, com uma pausa de 2 segundos entre cada.",
                fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Cores.Laranja,
            )
            Spacer(Modifier.height(8.dp))
            if (ouvidas.isEmpty()) Text("Esperando…", color = Cores.Cinza)
            ouvidas.forEachIndexed { i, t ->
                val comum = t.split(" ").all { it in Bot.COMUNS }
                Text(
                    "${i + 1}. \"$t\"" + if (comum) "  (comum demais, não vou usar)" else "",
                    fontSize = 15.sp, color = if (comum) Cores.Cinza else Color.Unspecified,
                )
            }
            Spacer(Modifier.height(10.dp))
            BotaoGrande("Pronto, salvar") {
                BotServico.treino = null
                gravando = false
                val boas = ouvidas.filter { t -> t.split(" ").size <= 3 && !t.split(" ").all { it in Bot.COMUNS } }.toSet()
                Bot.salvarAprendidas(ctx, boas)
                aprendidas = Bot.aprendidas(ctx)
                vm.aviso = if (boas.isEmpty()) "Não aprendi nada. Tente de novo mais perto do celular."
                else "Aprendi: ${boas.joinToString(", ")}"
            }
            Spacer(Modifier.height(6.dp))
            BotaoSecundario("Cancelar") { BotServico.treino = null; gravando = false }
        }

        if (aprendidas.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Ele acorda com: ${aprendidas.joinToString(", ") { "\"$it\"" }}", fontSize = 14.sp)
            TextButton(onClick = { Bot.limparAprendidas(ctx); aprendidas = emptySet() }) {
                Text("Esquecer o que aprendeu", color = Cores.Vermelho)
            }
        }
    }
}
