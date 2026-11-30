package com.marck.estoque

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// =====================================================================
// Menu "Mais"
// =====================================================================

@Composable
internal fun TelaMais(vm: EstoqueViewModel) {
    Pagina {
        Cabecalho("Mais opções", voltar = { vm.voltar() })
        ItemMenu(Icons.Filled.Assessment, "Relatório de consumo", "Quanto foi para a mistura por dia, semana ou mês") {
            vm.ir(Tela.Relatorio)
        }
        ItemMenu(Icons.Filled.FactCheck, "Conferência do estoque", "Escaneie os pallets do galpão e veja o que falta") {
            vm.ir(Tela.Conferencia)
        }
        ItemMenu(Icons.Filled.Mic, "Comandos de voz", "O que falar no microfone laranja") {
            vm.ir(Tela.AjudaVoz)
        }
        ItemMenu(Icons.Filled.SmartToy, "Bot", "Botão na tela inicial e chamar pelo nome com o app fechado") {
            vm.ir(Tela.ConfigBot)
        }
        ItemMenu(Icons.Filled.Save, "Backup", "Salvar ou restaurar os dados do estoque") {
            vm.ir(Tela.Backup)
        }
        val ultimo = vm.dados.ultimoBackupAuto
        Text(
            if (ultimo > 0) "Último backup automático: ${dataHora(ultimo)}" else "Backup automático: ainda não foi feito",
            color = Cores.Cinza, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun ItemMenu(icone: ImageVector, titulo: String, descricao: String, aoClicar: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable { aoClicar() },
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icone, null, tint = Cores.Verde, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(titulo, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(descricao, color = Cores.Cinza, fontSize = 14.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Cores.Cinza)
        }
    }
}

// =====================================================================
// Estoque mínimo (na tela do produto)
// =====================================================================

@Composable
internal fun LinhaMinimo(vm: EstoqueViewModel, nome: String) {
    var editar by remember { mutableStateOf(false) }
    val min = vm.minimoDe(nome)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Estoque mínimo de $nome", fontSize = 14.sp, color = Cores.Cinza)
            Text(if (min > 0) kg(min) + " (todos os fornecedores)" else "Sem mínimo", fontWeight = FontWeight.SemiBold)
        }
        TextButton(onClick = { editar = true }) { Text("Alterar") }
    }
    if (editar) {
        var valor by remember { mutableStateOf(if (min > 0) numeroCampo(min) else "") }
        AlertDialog(
            onDismissRequest = { editar = false },
            title = { Text("Estoque mínimo") },
            text = {
                Column {
                    Text("Quando $nome (somando todos os fornecedores) ficar abaixo disso, o app avisa na tela inicial. Deixe vazio para tirar o aviso.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = valor,
                        onValueChange = { v -> valor = v.filter { it.isDigit() || it == ',' || it == '.' } },
                        label = { Text("Mínimo (kg)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.definirMinimo(nome, lerNumero(valor) ?: 0.0)
                    editar = false
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { editar = false }) { Text("Cancelar") } },
        )
    }
}

// =====================================================================
// Relatório de consumo
// =====================================================================

private enum class Periodo(val rotulo: String) { HOJE("Hoje"), SEMANA("7 dias"), MES("30 dias"), ESTE_MES("Este mês") }

private fun inicioDe(p: Periodo): Long {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    when (p) {
        Periodo.HOJE -> {}
        Periodo.SEMANA -> c.add(Calendar.DAY_OF_YEAR, -6)
        Periodo.MES -> c.add(Calendar.DAY_OF_YEAR, -29)
        Periodo.ESTE_MES -> c.set(Calendar.DAY_OF_MONTH, 1)
    }
    return c.timeInMillis
}

@Composable
internal fun TelaRelatorio(vm: EstoqueViewModel) {
    val ctx = LocalContext.current
    var periodo by remember { mutableStateOf(Periodo.SEMANA) }
    val desde = inicioDe(periodo)
    val d = vm.dados
    val matDe = d.materiais.associateBy { it.id }
    val filtro = vm.filtroCategoria
    fun naArea(materialId: Long) = filtro == null || matDe[materialId]?.categoria == filtro

    val usos = vm.usos().filter { it.data >= desde && naArea(it.materialId) }
    val entradas = d.movimentos.filter {
        it.data >= desde && (it.tipo == TipoMov.ENTRADA || it.tipo == TipoMov.IMPORTADO) &&
            vm.pallet(it.palletId)?.let { p -> naArea(p.materialId) } == true
    }
    val naMistura = ativosFiltrados(vm).filter { it.status == Status.RETIRADO }

    // Consumo por produto -> fornecedor
    val porProduto = usos.groupBy { matDe[it.materialId]?.nome?.trim()?.lowercase() ?: "" }
        .map { (_, lista) -> lista }
        .sortedByDescending { l -> l.sumOf { it.kg } }
    val porMistura = usos.filter { it.mistura.isNotBlank() }.groupBy { it.mistura }

    Pagina {
        Cabecalho("Relatório de consumo", voltar = { vm.voltar() })
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Periodo.entries.forEach { p -> Chip(p.rotulo, periodo == p) { periodo = p } }
        }
        Spacer(Modifier.height(8.dp))
        FiltroAreas(vm)
        Spacer(Modifier.height(12.dp))

        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CaixaNumero("Usado na mistura", kg(usos.sumOf { it.kg }), Cores.Laranja, Modifier.weight(1f))
            CaixaNumero("Entrou no estoque", kg(entradas.sumOf { it.peso }), Cores.Verde, Modifier.weight(1f))
        }
        if (naMistura.isNotEmpty()) {
            Text(
                "Ainda na mistura (sem volta registrada): ${kg(naMistura.sumOf { it.pesoAtual })} em ${plural(naMistura.size)}. " +
                    "Só entra no consumo quando voltar ou for finalizado.",
                color = Cores.Cinza, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        Titulo("Consumo por produto")
        if (porProduto.isEmpty()) {
            Text("Nenhum consumo nesse período.", color = Cores.Cinza, modifier = Modifier.padding(horizontal = 16.dp))
        }
        porProduto.forEach { lista ->
            val nome = matDe[lista.first().materialId]?.nome ?: ""
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(nome, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        Text(kg(lista.sumOf { it.kg }), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Cores.Laranja)
                    }
                    lista.groupBy { matDe[it.materialId]?.fornecedor ?: "" }.forEach { (forn, us) ->
                        Row {
                            Text(forn, color = Cores.Cinza, modifier = Modifier.weight(1f))
                            Text(kg(us.sumOf { it.kg }), color = Cores.Cinza)
                        }
                    }
                }
            }
        }

        if (porMistura.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Titulo("Por mistura / OP")
            porMistura.forEach { (mis, us) ->
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row {
                            Text(mis, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(kg(us.sumOf { it.kg }), fontWeight = FontWeight.Bold)
                        }
                        us.forEach { u ->
                            val p = vm.pallet(u.palletId)
                            val m = matDe[u.materialId]
                            Text("${m?.titulo ?: ""} ${p?.rotulo ?: ""}${p?.lote?.takeIf { it.isNotBlank() }?.let { " (lote $it)" } ?: ""}: ${kg(u.kg)}", color = Cores.Cinza, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        BotaoGrande("Enviar resumo (WhatsApp)", Icons.Filled.Share) {
            val txt = buildString {
                append("Relatório da mistura – ${periodo.rotulo}")
                if (filtro != null) append(" – ${filtro.rotulo}")
                append("\n\nUsado na mistura: ${kg(usos.sumOf { it.kg })}\n")
                porProduto.forEach { l ->
                    append("• ${matDe[l.first().materialId]?.nome}: ${kg(l.sumOf { it.kg })}\n")
                }
                append("\nEntrou no estoque: ${kg(entradas.sumOf { it.peso })}\n")
                val est = ativosFiltrados(vm).filter { it.status == Status.ESTOQUE }
                append("Estoque atual: ${kg(est.sumOf { it.pesoAtual })}\n")
                if (naMistura.isNotEmpty()) append("Ainda na mistura: ${kg(naMistura.sumOf { it.pesoAtual })}\n")
                val faltas = vm.abaixoDoMinimo()
                if (faltas.isNotEmpty()) {
                    append("\nAbaixo do mínimo:\n")
                    faltas.forEach { append("• ${it.nome}: ${kg(it.temKg)} (mín. ${kg(it.minimoKg)})\n") }
                }
            }
            enviarTexto(ctx, txt)
        }
        Spacer(Modifier.height(8.dp))
        BotaoSecundario("Exportar planilha (CSV)", Icons.Filled.TableChart) {
            exportarCsv(ctx, vm, desde)
        }
    }
}

@Composable
private fun CaixaNumero(titulo: String, valor: String, cor: Color, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(14.dp)) {
            Text(titulo, color = Cores.Cinza, fontSize = 13.sp)
            Text(valor, color = cor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun enviarTexto(ctx: Context, texto: String) {
    val i = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, texto)
    }
    ctx.startActivity(Intent.createChooser(i, "Enviar relatório"))
}

private fun exportarCsv(ctx: Context, vm: EstoqueViewModel, desde: Long) {
    val d = vm.dados
    val matDe = d.materiais.associateBy { it.id }
    val sb = StringBuilder("Data;Código;Nº;Lote;Produto;Fornecedor;Área;Movimento;Peso (kg);Saldo (kg);Observação\n")
    fun num(v: Double) = numeroCampo(v)
    fun limpo(t: String) = t.replace(";", ",").replace("\n", " ")
    d.movimentos.filter { it.data >= desde }.sortedBy { it.data }.forEach { mv ->
        val p = vm.pallet(mv.palletId)
        val m = p?.let { matDe[it.materialId] }
        sb.append(
            listOf(
                dataHora(mv.data), p?.codigo ?: "", p?.numero?.toString() ?: "", p?.lote ?: "",
                m?.nome ?: "", m?.fornecedor ?: "", m?.categoria?.rotulo ?: "",
                mv.tipo.rotulo, num(mv.peso), num(mv.saldo), mv.obs,
            ).joinToString(";") { limpo(it) }
        ).append("\n")
    }
    val pasta = File(ctx.cacheDir, "backup").apply { mkdirs() }
    val nome = "estoque-movimentos-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".csv"
    val arq = File(pasta, nome)
    // BOM para o Excel abrir os acentos certos
    arq.writeText("﻿" + sb.toString())
    Etiquetas.enviarArquivo(ctx, arq, "text/csv", "Enviar planilha")
}

// =====================================================================
// Conferência do estoque
// =====================================================================

@Composable
internal fun TelaConferencia(vm: EstoqueViewModel) {
    val ctx = LocalContext.current
    var permitido by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitido = it }
    var camera by remember { mutableStateOf(false) }
    var zerar by remember { mutableStateOf(false) }

    val porCodigo = vm.dados.pallets.associateBy { it.codigo.uppercase() }
    val matDe = vm.dados.materiais.associateBy { it.id }
    val esperados = ativosFiltrados(vm).filter { it.status == Status.ESTOQUE }
    val lidos = vm.conferidos
    val ok = esperados.filter { it.codigo.uppercase() in lidos }
    val faltando = esperados.filter { it.codigo.uppercase() !in lidos }
    val estranhos = lidos.filter { c -> porCodigo[c]?.status != Status.ESTOQUE }

    Pagina {
        Cabecalho("Conferência", voltar = { vm.voltar() })
        Text(
            "Escaneie todos os pallets que estão no galpão. No fim, o app mostra o que está registrado " +
                "mas não foi encontrado, e o que foi encontrado mas não deveria estar no estoque.",
            color = Cores.Cinza, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        FiltroAreas(vm)
        Spacer(Modifier.height(12.dp))

        if (camera && permitido) {
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(260.dp)
                    .background(Color.Black, RoundedCornerShape(16.dp))
            ) {
                LeitorCamera(lanterna = false, modifier = Modifier.fillMaxWidth().height(260.dp)) { texto ->
                    val codigo = (CodigoQR.ler(texto)?.codigo ?: texto.trim()).uppercase()
                    if (codigo !in vm.conferidos) {
                        vm.conferidos = vm.conferidos + codigo
                        val p = porCodigo[codigo]
                        val m = p?.let { matDe[it.materialId] }
                        vm.aviso = if (p != null) "✓ ${m?.titulo ?: ""} ${p.rotulo}" else "Etiqueta desconhecida: $codigo"
                    }
                    false // continua lendo
                }
            }
            Spacer(Modifier.height(8.dp))
            BotaoSecundario("Parar câmera") { camera = false }
        } else {
            BotaoGrande("Escanear pallets", Icons.Filled.FactCheck) {
                if (permitido) camera = true else pedir.launch(Manifest.permission.CAMERA)
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CaixaNumero("Encontrados", "${ok.size} de ${esperados.size}", Cores.Verde, Modifier.weight(1f))
            CaixaNumero("Faltando", "${faltando.size}", if (faltando.isEmpty()) Cores.Verde else Cores.Vermelho, Modifier.weight(1f))
        }

        if (faltando.isNotEmpty()) {
            Titulo("Não encontrados (registrados no estoque)")
            faltando.sortedBy { matDe[it.materialId]?.titulo ?: "" }.forEach { p ->
                LinhaPallet(vm, p, matDe[p.materialId])
            }
        }
        if (estranhos.isNotEmpty()) {
            Titulo("Encontrados, mas o app diz que não estão no estoque")
            estranhos.forEach { c ->
                val p = porCodigo[c]
                if (p != null) {
                    LinhaPallet(vm, p, matDe[p.materialId], " · ${p.status.rotulo}")
                } else {
                    Text("$c – etiqueta que não está cadastrada", modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                }
            }
        }
        if (lidos.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = { zerar = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Começar nova conferência", color = Cores.Vermelho)
            }
        }
    }

    if (zerar) {
        AlertDialog(
            onDismissRequest = { zerar = false },
            title = { Text("Nova conferência?") },
            text = { Text("Os pallets já lidos nesta conferência serão esquecidos. O estoque não muda.") },
            confirmButton = { TextButton(onClick = { vm.conferidos = emptySet(); zerar = false }) { Text("Zerar") } },
            dismissButton = { TextButton(onClick = { zerar = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun LinhaPallet(vm: EstoqueViewModel, p: Pallet, m: Material?, extra: String = "") {
    Row(
        Modifier.fillMaxWidth().clickable { vm.ir(Tela.DetalhePallet(p.id)) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("${m?.titulo ?: ""} ${p.rotulo}", fontWeight = FontWeight.SemiBold)
            Text("${p.codigo}$extra", color = Cores.Cinza, fontSize = 13.sp)
        }
        Text(kg(p.pesoAtual), fontWeight = FontWeight.SemiBold)
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Cores.CinzaClaro)
}
