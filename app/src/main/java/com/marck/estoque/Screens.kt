package com.marck.estoque

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// =====================================================================
// Estrutura geral
// =====================================================================

@Composable
fun App(vm: EstoqueViewModel) {
    val ctx = LocalContext.current
    val aviso = vm.aviso
    LaunchedEffect(aviso) {
        if (aviso != null) {
            Toast.makeText(ctx, aviso, Toast.LENGTH_LONG).show()
            vm.aviso = null
        }
    }
    BackHandler(enabled = vm.pilha.size > 1) { vm.voltar() }

    val aba = vm.pilha.first()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                ItemAba(aba is Tela.Estoque || aba is Tela.Backup || aba is Tela.Mais, Icons.Filled.Inventory2, "Estoque") {
                    vm.abrirAba(Tela.Estoque)
                }
                ItemAba(aba is Tela.Escanear, Icons.Filled.QrCodeScanner, "Escanear") {
                    vm.abrirAba(Tela.Escanear)
                }
                ItemAba(aba is Tela.NovoPallet, Icons.Filled.AddBox, "Novo pallet") {
                    vm.abrirAba(Tela.NovoPallet())
                }
                ItemAba(aba is Tela.Historico, Icons.Filled.History, "Histórico") {
                    vm.abrirAba(Tela.Historico)
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (val t = vm.tela) {
                Tela.Estoque -> TelaEstoque(vm)
                Tela.Escanear -> TelaEscanear(vm)
                is Tela.NovoPallet -> TelaNovoPallet(vm, t.materialId)
                Tela.Historico -> TelaHistorico(vm)
                Tela.Backup -> TelaBackup(vm)
                is Tela.ListaPallets -> TelaListaPallets(vm, t.materialId)
                is Tela.DetalhePallet -> TelaDetalhe(vm, t.palletId)
                is Tela.Etiqueta -> TelaEtiqueta(vm, t.palletId, t.nova)
                is Tela.Desconhecido -> TelaDesconhecido(vm, t.lido)
                is Tela.ListaStatus -> TelaListaStatus(vm, t.status)
                is Tela.Feito -> TelaFeito(vm, t.palletId, t.mensagem)
                is Tela.EtiquetasLote -> TelaEtiquetasLote(vm, t.palletIds)
                Tela.Mais -> TelaMais(vm)
                Tela.SaidasPigmento -> TelaSaidasPigmento(vm)
                Tela.Relatorio -> TelaRelatorio(vm)
                Tela.Conferencia -> TelaConferencia(vm)
                Tela.AjudaVoz -> TelaAjudaVoz(vm)
                Tela.ConfigBot -> TelaConfigBot(vm)
            }
            ControleVoz(
                vm,
                mostrarBotao = vm.tela !is Tela.Escanear && vm.tela !is Tela.Conferencia,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
}

@Composable
private fun RowScope.ItemAba(selecionado: Boolean, icone: ImageVector, rotulo: String, aoClicar: () -> Unit) {
    NavigationBarItem(
        selected = selecionado,
        onClick = aoClicar,
        icon = { Icon(icone, contentDescription = rotulo) },
        label = { Text(rotulo, fontSize = 12.sp) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = Cores.Verde,
            selectedTextColor = Cores.Verde,
            indicatorColor = Cores.VerdeClaro,
        ),
    )
}

@Composable
internal fun Cabecalho(titulo: String, voltar: (() -> Unit)? = null, acoes: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (voltar != null) {
            IconButton(onClick = voltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Text(
            titulo,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        acoes()
    }
}

@Composable
internal fun Pagina(conteudo: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 96.dp),
        content = conteudo,
    )
}

@Composable
internal fun StatusChip(s: Status) {
    val (fundo, texto) = when (s) {
        Status.ESTOQUE -> Cores.VerdeClaro to Cores.Verde
        Status.RETIRADO -> Cores.LaranjaClaro to Cores.Laranja
        Status.ACABOU -> Cores.CinzaClaro to Cores.Cinza
    }
    Surface(color = fundo, shape = RoundedCornerShape(50)) {
        Text(
            s.rotulo,
            color = texto,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
internal fun BotaoGrande(texto: String, icone: ImageVector? = null, cor: Color = Cores.Verde, habilitado: Boolean = true, aoClicar: () -> Unit) {
    Button(
        onClick = aoClicar,
        enabled = habilitado,
        colors = ButtonDefaults.buttonColors(containerColor = cor),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(58.dp),
    ) {
        if (icone != null) {
            Icon(icone, null)
            Spacer(Modifier.width(8.dp))
        }
        Text(texto, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun BotaoSecundario(texto: String, icone: ImageVector? = null, aoClicar: () -> Unit) {
    OutlinedButton(
        onClick = aoClicar,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(52.dp),
    ) {
        if (icone != null) {
            Icon(icone, null)
            Spacer(Modifier.width(8.dp))
        }
        Text(texto, fontSize = 16.sp)
    }
}

@Composable
internal fun CampoPeso(valor: String, rotulo: String, aoMudar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = { novo -> aoMudar(novo.filter { it.isDigit() || it == ',' || it == '.' }) },
        label = { Text(rotulo) },
        suffix = { Text("kg") },
        singleLine = true,
        textStyle = MaterialTheme.typography.headlineSmall,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
}

// =====================================================================
// Estoque (tela inicial)
// =====================================================================

@Composable
internal fun FiltroAreas(vm: EstoqueViewModel) {
    val filtro = vm.filtroCategoria
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Chip("Tudo", filtro == null) { vm.filtroCategoria = null }
        Categoria.entries.forEach { c -> Chip(c.rotulo, filtro == c) { vm.filtroCategoria = c } }
    }
}

/** Pallets ativos da área escolhida. */
internal fun ativosFiltrados(vm: EstoqueViewModel): List<Pallet> {
    val catDe = vm.dados.materiais.associate { it.id to it.categoria }
    val filtro = vm.filtroCategoria
    return vm.dados.pallets.filter { it.status != Status.ACABOU && (filtro == null || catDe[it.materialId] == filtro) }
}

internal fun plural(n: Int) = "$n pallet" + if (n == 1) "" else "s"

@Composable
private fun TelaEstoque(vm: EstoqueViewModel) {
    val d = vm.dados
    val ativos = ativosFiltrados(vm)
    val noEstoque = ativos.filter { it.status == Status.ESTOQUE }
    val naMistura = ativos.filter { it.status == Status.RETIRADO }
    val catDe = d.materiais.associate { it.id to it.categoria }

    Pagina {
        Cabecalho("Estoque") {
            IconButton(onClick = { vm.ir(Tela.Mais) }) { Icon(Icons.Filled.Menu, "Mais opções") }
        }
        OutlinedTextField(
            value = vm.buscaEstoque,
            onValueChange = { vm.buscaEstoque = it },
            placeholder = { Text("Buscar produto, fornecedor ou código") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (vm.buscaEstoque.isNotEmpty()) {
                    IconButton(onClick = { vm.buscaEstoque = "" }) { Icon(Icons.Filled.Close, "Limpar") }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (vm.buscaEstoque.isNotBlank()) {
            ResultadosBusca(vm, vm.buscaEstoque)
            return@Pagina
        }
        Spacer(Modifier.height(8.dp))
        val faltas = vm.abaixoDoMinimo()
        if (faltas.isNotEmpty()) {
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE)),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("Abaixo do mínimo", fontWeight = FontWeight.Bold, color = Cores.Vermelho)
                    faltas.forEach { f ->
                        Text("${f.nome}: ${kg(f.temKg)} (mínimo ${kg(f.minimoKg)})", fontSize = 15.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        FiltroAreas(vm)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CardResumo("No estoque", kg(noEstoque.sumOf { it.pesoAtual }), plural(noEstoque.size), Cores.Verde, Modifier.weight(1f)) {
                vm.ir(Tela.ListaStatus(Status.ESTOQUE))
            }
            if (vm.filtroCategoria == Categoria.PIGMENTO) {
                // Pigmento não sai em pallet: o quadro mostra as baixas de hoje
                val hoje = inicioDoDia()
                val pigIds = vm.dados.materiais.filter { it.categoria == Categoria.PIGMENTO }.map { it.id }.toSet()
                val palPig = vm.dados.pallets.filter { it.materialId in pigIds }.map { it.id }.toSet()
                val baixasHoje = vm.dados.movimentos.filter { it.tipo == TipoMov.CONSUMO && it.palletId in palPig && it.data >= hoje }
                CardResumo(
                    "Saídas de pigmento", kg(baixasHoje.sumOf { it.peso }),
                    "hoje · ${baixasHoje.size} saída" + if (baixasHoje.size == 1) "" else "s",
                    Cores.Laranja, Modifier.weight(1f),
                ) { vm.ir(Tela.SaidasPigmento) }
            } else {
                CardResumo("Removido p/ mistura", kg(naMistura.sumOf { it.pesoAtual }), plural(naMistura.size), Cores.Laranja, Modifier.weight(1f)) {
                    vm.ir(Tela.ListaStatus(Status.RETIRADO))
                }
            }
        }
        if (vm.filtroCategoria != Categoria.PIGMENTO) {
            TextButton(onClick = { vm.ir(Tela.SaidasPigmento) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Ver saídas em kg (baixas) →")
            }
        }
        Text(
            "Toque nos quadros para ver o que tem em cada um.",
            color = Cores.Cinza, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )

        if (d.pallets.none { it.status != Status.ACABOU }) {
            Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Inventory2, null, tint = Cores.Cinza, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    "Nenhum pallet no estoque ainda.\nCadastre o primeiro e cole a etiqueta.",
                    textAlign = TextAlign.Center, color = Cores.Cinza,
                )
            }
            BotaoGrande("Cadastrar pallet", Icons.Filled.AddBox) { vm.abrirAba(Tela.NovoPallet()) }
        } else if (vm.filtroCategoria == null) {
            // Resumo por área
            Titulo("Por área")
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Categoria.entries.forEachIndexed { i, c ->
                    val ps = ativos.filter { catDe[it.materialId] == c }
                    val est = ps.filter { it.status == Status.ESTOQUE }.sumOf { it.pesoAtual }
                    val mis = ps.filter { it.status == Status.RETIRADO }.sumOf { it.pesoAtual }
                    if (i > 0) HorizontalDivider(color = Cores.CinzaClaro)
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.filtroCategoria = c }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(c.rotulo, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(kg(est), fontWeight = FontWeight.Bold, color = Cores.Verde, fontSize = 17.sp)
                            if (mis > 0) Text("+ ${kg(mis)} na mistura", color = Cores.Laranja, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelaListaStatus(vm: EstoqueViewModel, status: Status) {
    val d = vm.dados
    val ativos = ativosFiltrados(vm).filter { it.status == status }
    val matDe = d.materiais.associateBy { it.id }
    // Agrupa por produto (PP preto, PP margarina…) e dentro por fornecedor
    val grupos = ativos
        .groupBy { matDe[it.materialId]?.nome?.trim()?.lowercase() ?: "" }
        .values
        .sortedBy { matDe[it.first().materialId]?.nome?.lowercase() ?: "" }
    val cor = if (status == Status.ESTOQUE) Cores.Verde else Cores.Laranja

    Pagina {
        Cabecalho(if (status == Status.ESTOQUE) "No estoque" else "Removido p/ mistura", voltar = { vm.voltar() })
        FiltroAreas(vm)
        Spacer(Modifier.height(8.dp))
        Text(
            "Total: ${kg(ativos.sumOf { it.pesoAtual })} · ${plural(ativos.size)}",
            fontWeight = FontWeight.Bold, fontSize = 17.sp, color = cor,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (ativos.isEmpty()) {
            Text(
                if (status == Status.ESTOQUE) "Nada no estoque nessa área." else "Nada foi removido para a mistura.",
                color = Cores.Cinza, modifier = Modifier.padding(16.dp),
            )
        }
        if (grupos.isNotEmpty()) {
            val todasChaves = grupos.map { ps -> "p:" + (matDe[ps.first().materialId]?.nome?.trim()?.lowercase() ?: "") }.toSet()
            val tudoAberto = todasChaves.all { it in vm.expandidos }
            TextButton(
                onClick = { vm.expandidos = if (tudoAberto) emptySet() else vm.expandidos + todasChaves },
                modifier = Modifier.padding(horizontal = 8.dp),
            ) { Text(if (tudoAberto) "Fechar tudo" else "Abrir tudo") }
        }
        grupos.forEach { ps ->
            val nome = matDe[ps.first().materialId]?.nome ?: ""
            val chaveP = "p:" + nome.trim().lowercase()
            val unico = ps.size == 1
            val abertoP = !unico && chaveP in vm.expandidos
            val fornecedores = ps.mapNotNull { matDe[it.materialId]?.fornecedor?.trim() }.distinct()
            val codigos = ps.mapNotNull { matDe[it.materialId]?.codigoProduto?.trim()?.takeIf { c -> c.isNotEmpty() } }.distinct()
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                // Produto: com 1 pallet abre direto o pallet; com vários, mostra a lista
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { if (unico) vm.ir(Tela.DetalhePallet(ps.first().id)) else vm.alternar(chaveP) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(nome, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        if (codigos.isNotEmpty()) {
                            Text("Cód. " + codigos.joinToString(", "), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Cores.Verde)
                        }
                        val detalhe = buildList {
                            add(fornecedores.joinToString(", "))
                            if (unico) {
                                ps.first().lote.takeIf { it.isNotBlank() }?.let { add("Lote $it") }
                            } else {
                                add(plural(ps.size))
                            }
                        }.filter { it.isNotBlank() }.joinToString(" · ")
                        Text(detalhe, color = Cores.Cinza, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(kg(ps.sumOf { it.pesoAtual }), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = cor)
                    Icon(
                        when {
                            unico -> Icons.AutoMirrored.Filled.KeyboardArrowRight
                            abertoP -> Icons.Filled.ExpandLess
                            else -> Icons.Filled.ExpandMore
                        },
                        null, tint = Cores.Cinza, modifier = Modifier.padding(start = 4.dp),
                    )
                }
                if (abertoP) {
                    val variosForn = fornecedores.size > 1
                    ps.sortedWith(compareBy<Pallet>({ matDe[it.materialId]?.fornecedor?.lowercase() ?: "" }, { it.numero })).forEach { p ->
                        val m = matDe[p.materialId]
                        val saiu = if (status == Status.RETIRADO) {
                            vm.movimentosDe(p.id).firstOrNull { it.tipo == TipoMov.RETIRADA }?.data
                        } else null
                        HorizontalDivider(color = Cores.CinzaClaro)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { vm.ir(Tela.DetalhePallet(p.id)) }
                                .background(Color(0xFFFAFAFA))
                                .padding(start = 24.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                val titulo = listOfNotNull(
                                    p.rotulo,
                                    p.lote.takeIf { it.isNotBlank() }?.let { "Lote $it" },
                                ).joinToString(" · ")
                                Text(titulo, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                val sub = listOfNotNull(
                                    if (variosForn) m?.fornecedor else null,
                                    if (saiu != null) "Saiu ${dataHora(saiu)}" else "Entrada ${dataCurta(p.criadoEm)}",
                                ).joinToString(" · ")
                                Text(sub, color = Cores.Cinza, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(kg(p.pesoAtual), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Cores.Cinza)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Chip(texto: String, marcado: Boolean, aoClicar: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (marcado) Cores.Verde else Color.White,
        modifier = Modifier
            .border(1.dp, if (marcado) Cores.Verde else Cores.CinzaClaro, RoundedCornerShape(50))
            .clickable { aoClicar() },
    ) {
        Text(
            texto,
            color = if (marcado) Color.White else Color.Black,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun CardResumo(titulo: String, valor: String, detalhe: String, cor: Color, modifier: Modifier, aoClicar: () -> Unit) {
    Card(modifier.clickable { aoClicar() }, colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(14.dp)) {
            Text(titulo, color = Cores.Cinza, fontSize = 13.sp)
            Text(valor, color = cor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(detalhe, color = Cores.Cinza, fontSize = 13.sp)
        }
    }
}

@Composable
private fun CardMaterial(vm: EstoqueViewModel, lista: List<Pair<Material, List<Pallet>>>) {
    val nome = lista.first().first.nome
    val total = lista.sumOf { (_, ps) -> ps.filter { it.status == Status.ESTOQUE }.sumOf { it.pesoAtual } }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(nome, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                Text(kg(total), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Cores.Verde)
            }
            lista.sortedBy { it.first.fornecedor.lowercase() }.forEach { (m, ps) ->
                val estoque = ps.filter { it.status == Status.ESTOQUE }
                val prod = ps.filter { it.status == Status.RETIRADO }
                HorizontalDivider(Modifier.padding(top = 10.dp), color = Cores.CinzaClaro)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.ir(Tela.ListaPallets(m.id)) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(m.fornecedor, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(kg(estoque.sumOf { it.pesoAtual }), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        var detalhe = "${estoque.size} pallet" + if (estoque.size == 1) "" else "s"
                        if (prod.isNotEmpty()) detalhe += " · +${prod.size} na mistura (${kg(prod.sumOf { it.pesoAtual })})"
                        Text(detalhe, color = Cores.Cinza, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun TelaListaPallets(vm: EstoqueViewModel, materialId: Long) {
    val m = vm.material(materialId)
    val pallets = vm.dados.pallets
        .filter { it.materialId == materialId }
        .sortedWith(compareBy<Pallet> { it.status.ordinal }.thenByDescending { it.criadoEm })
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Cabecalho(m?.titulo ?: "Pallets", voltar = { vm.voltar() }) }
        if (m != null && m.codigoProduto.isNotBlank()) {
            item {
                Text(
                    "Cód. do produto ${m.codigoProduto}",
                    fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Cores.Verde,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        if (m != null) {
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Área:", color = Cores.Cinza)
                    Categoria.entries.forEach { c ->
                        Chip(c.rotulo, m.categoria == c) { vm.mudarCategoria(m.id, c) }
                    }
                }
            }
            item { LinhaMinimo(vm, m.nome) }
            item { EditarProduto(vm, m) }
        }
        item {
            Text(
                "Toque num pallet para ver o histórico, retirar ou reimprimir a etiqueta.",
                color = Cores.Cinza, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        items(pallets) { p ->
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable { vm.ir(Tela.DetalhePallet(p.id)) },
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.rotulo, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("Entrada ${dataCurta(p.criadoEm)} · ${kg(p.pesoEntrada)}", color = Cores.Cinza, fontSize = 13.sp)
                        Text("Código ${p.codigo}", color = Cores.Cinza, fontSize = 12.sp)
                        if (p.lote.isNotBlank()) Text("Lote ${p.lote}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        StatusChip(p.status)
                    }
                    Text(kg(p.pesoAtual), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            }
        }
    }
}

// =====================================================================
// Escanear
// =====================================================================

@Composable
private fun TelaEscanear(vm: EstoqueViewModel) {
    val ctx = LocalContext.current
    var permitido by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitido = it }
    LaunchedEffect(Unit) { if (!permitido) pedir.launch(Manifest.permission.CAMERA) }
    var lanterna by remember { mutableStateOf(false) }
    var digitar by remember { mutableStateOf(false) }
    val escolherFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            lerQrDeImagem(ctx, uri) { texto ->
                if (texto == null) {
                    vm.aviso = "Não achei QR code nessa imagem"
                } else {
                    vm.processarLeitura(texto)
                }
            }
        }
    }
    val abrirGaleria = {
        escolherFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    if (!permitido) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.QrCodeScanner, null, modifier = Modifier.size(64.dp), tint = Cores.Cinza)
            Spacer(Modifier.height(12.dp))
            Text("O app precisa da câmera para ler as etiquetas.", textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            BotaoGrande("Permitir câmera") { pedir.launch(Manifest.permission.CAMERA) }
            Spacer(Modifier.height(8.dp))
            BotaoSecundario("Digitar o código", Icons.Filled.Keyboard) { digitar = true }
            Spacer(Modifier.height(8.dp))
            BotaoSecundario("Ler QR de uma foto", Icons.Filled.Image) { abrirGaleria() }
        }
    } else {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            LeitorCamera(lanterna = lanterna, modifier = Modifier.fillMaxSize()) { texto -> vm.processarLeitura(texto) }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(260.dp)
                    .border(4.dp, Color.White, RoundedCornerShape(24.dp))
            )
            Text(
                "Aponte para o QR code da etiqueta",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
                    .background(Color(0x99000000), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                BotaoRedondo(if (lanterna) Icons.Filled.FlashOff else Icons.Filled.FlashOn, if (lanterna) "Apagar luz" else "Lanterna") {
                    lanterna = !lanterna
                }
                BotaoRedondo(Icons.Filled.Image, "Da galeria") { abrirGaleria() }
                BotaoRedondo(Icons.Filled.Keyboard, "Digitar código") { digitar = true }
            }
        }
    }

    if (digitar) {
        var codigo by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { digitar = false },
            title = { Text("Digitar código") },
            text = {
                Column {
                    Text("Use quando a etiqueta estiver suja ou rasgada. O código fica embaixo do número do pallet (ex.: VIT-PPP-002).")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = codigo,
                        onValueChange = { codigo = it.uppercase() },
                        label = { Text("Código") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (vm.processarLeitura(codigo.trim())) digitar = false
                }) { Text("Buscar") }
            },
            dismissButton = { TextButton(onClick = { digitar = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun BotaoRedondo(icone: ImageVector, rotulo: String, aoClicar: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(50),
            color = Color(0xCCFFFFFF),
            modifier = Modifier.size(60.dp).clickable { aoClicar() },
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(icone, rotulo, tint = Color.Black) }
        }
        Text(rotulo, color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

// =====================================================================
// Novo pallet
// =====================================================================

private enum class Alvo(val rotulo: String) { FORNECEDOR("Fornecedor"), MATERIAL("Produto"), LOTE("Lote"), CODIGO("Código") }

@Composable
private fun TelaNovoPallet(vm: EstoqueViewModel, materialInicial: Long?) {
    val ctx = LocalContext.current
    val materiais = vm.dados.materiais.sortedWith(compareBy({ it.nome.lowercase() }, { it.fornecedor.lowercase() }))
    var selecionado by remember(materialInicial) { mutableStateOf(materialInicial) }
    var novo by remember { mutableStateOf(materiais.isEmpty()) }
    /** Fornecedor escolhido no atalho (null = ainda não escolheu ou é fornecedor novo). */
    var fornecedorSel by remember(materialInicial) {
        mutableStateOf(materialInicial?.let { id -> vm.material(id)?.fornecedor })
    }
    var nome by remember { mutableStateOf("") }
    var fornecedor by remember { mutableStateOf("") }
    var codigoProduto by remember { mutableStateOf("") }
    var peso by remember { mutableStateOf("") }
    var sacos by remember { mutableStateOf("") }
    var kgSaco by remember { mutableStateOf("25") }
    var busca by remember { mutableStateOf("") }
    var linhas by remember { mutableStateOf<List<String>>(emptyList()) }
    var alvo by remember { mutableStateOf(Alvo.FORNECEDOR) }
    var lendo by remember { mutableStateOf(false) }
    var quantidade by remember { mutableStateOf("1") }
    var lote by remember { mutableStateOf("") }
    var categoria by remember { mutableStateOf(vm.filtroCategoria ?: Categoria.RECICLADO) }
    var filtroLista by remember { mutableStateOf(vm.filtroCategoria) }

    // ---- Foto da etiqueta do produto ----
    val fotoUri = remember {
        val pasta = File(ctx.cacheDir, "fotos").apply { mkdirs() }
        androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", File(pasta, "etiqueta-produto.jpg"))
    }
    val tirarFoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (!ok) return@rememberLauncherForActivityResult
        lendo = true
        lerTextoDeImagem(ctx, fotoUri) { lidas ->
            lendo = false
            if (lidas.isNullOrEmpty()) {
                vm.aviso = "Não consegui ler o texto. Tente com mais luz e mais perto."
                return@lerTextoDeImagem
            }
            val tudo = normalizar(lidas.joinToString(" "))
            // 1) Já conhece esse produto pelo código da etiqueta? Seleciona direto.
            acharLote(lidas)?.let { lote = it }
            val conhecido = vm.dados.materiais.firstOrNull {
                normalizar(it.codigoProduto).length >= 3 && tudo.contains(normalizar(it.codigoProduto))
            } ?: vm.dados.materiais.firstOrNull {
                // Ou pelo nome do produto + fornecedor escritos na etiqueta
                val n = normalizar(semRotulo(it.nome))
                val f = normalizar(semRotulo(it.fornecedor))
                n.length >= 4 && f.length >= 2 && tudo.contains(n) && tudo.contains(f)
            }
            if (conhecido != null) {
                novo = false
                fornecedorSel = conhecido.fornecedor
                selecionado = conhecido.id
                linhas = emptyList()
                vm.aviso = "Reconhecido: ${conhecido.titulo}"
            } else {
                // 2) Produto novo: mostra o texto lido para tocar e preencher
                novo = true
                selecionado = null
                linhas = lidas.take(40)
                vm.dados.materiais.map { it.fornecedor }.distinctBy { it.lowercase() }
                    .firstOrNull { normalizar(it).length >= 2 && tudo.contains(normalizar(it)) }
                    .let { achado ->
                        fornecedorSel = achado
                        if (achado != null) fornecedor = achado
                    }
                alvo = if (fornecedorSel != null) Alvo.MATERIAL else Alvo.FORNECEDOR
                if (tudo.contains("PIGMENT") || tudo.contains("MASTERBATCH")) categoria = Categoria.PIGMENTO
                else if (tudo.contains("VIRGEM")) categoria = Categoria.VIRGEM
            }
        }
    }
    val pedirCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) tirarFoto.launch(fotoUri) else vm.aviso = "Sem permissão da câmera"
    }
    val fotografar = {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            tirarFoto.launch(fotoUri)
        } else {
            pedirCamera.launch(Manifest.permission.CAMERA)
        }
    }

    Pagina {
        Cabecalho("Novo pallet")
        Text(
            "Escolha o produto (ou fotografe a etiqueta dele), informe o peso e gere a etiqueta.",
            color = Cores.Cinza, modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(12.dp))
        BotaoSecundario(if (lendo) "Lendo a etiqueta…" else "Fotografar etiqueta do produto", Icons.Filled.PhotoCamera) {
            if (!lendo) fotografar()
        }
        Spacer(Modifier.height(16.dp))
        val fornecedores = materiais.map { it.fornecedor }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
        if (!novo && fornecedorSel == null) {
            // ---- Passo 1: escolher o fornecedor ----
            Titulo("1. Fornecedor")
            fornecedores.forEach { f ->
                val qtd = materiais.count { it.fornecedor.equals(f, true) }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .border(1.dp, Cores.CinzaClaro, RoundedCornerShape(12.dp))
                        .clickable { fornecedorSel = f; selecionado = null },
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(f, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        Text("$qtd produto" + if (qtd == 1) "" else "s", color = Cores.Cinza, fontSize = 14.sp)
                    }
                }
            }
            TextButton(
                onClick = { novo = true; fornecedorSel = null; fornecedor = ""; selecionado = null },
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(4.dp))
                Text("Fornecedor novo")
            }
        } else if (!novo) {
            // ---- Passo 2: produto desse fornecedor ----
            val forn = fornecedorSel ?: ""
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Fornecedor", color = Cores.Cinza, fontSize = 13.sp)
                    Text(forn, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
                TextButton(onClick = { fornecedorSel = null; selecionado = null }) { Text("Trocar") }
            }
            Spacer(Modifier.height(8.dp))
            Titulo("1. Produto")
            materiais
                .filter { it.fornecedor.equals(forn, true) }
                .forEach { m -> OpcaoMaterial(m, selecionado == m.id) { selecionado = m.id } }
            TextButton(
                onClick = { novo = true; selecionado = null; fornecedor = forn },
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(4.dp))
                Text("Produto novo de $forn")
            }
        } else {
            Titulo(if (fornecedorSel != null) "1. Produto novo" else "1. Produto e fornecedor novos")
            if (linhas.isNotEmpty()) {
                Text(
                    "Escolha o campo e toque no texto da etiqueta:",
                    fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Alvo.entries.filter { it != Alvo.FORNECEDOR || fornecedorSel == null }.forEach { a ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (alvo == a) Cores.Verde else Cores.CinzaClaro,
                            modifier = Modifier.clickable { alvo = a },
                        ) {
                            Text(
                                a.rotulo,
                                color = if (alvo == a) Color.White else Color.Black,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                Text(
                    "Agora toque no ${alvo.rotulo.uppercase()}:",
                    fontWeight = FontWeight.Bold, color = Cores.Verde, fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .border(1.dp, Cores.CinzaClaro, RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    linhas.forEach { linha ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Cores.CinzaClaro, RoundedCornerShape(8.dp))
                                .clickable {
                                    val texto = semRotulo(linha)
                                    when (alvo) {
                                        Alvo.MATERIAL -> nome = texto
                                        Alvo.FORNECEDOR -> { fornecedor = texto; fornecedorSel = null }
                                        Alvo.CODIGO -> codigoProduto = texto
                                        Alvo.LOTE -> lote = texto
                                    }
                                    // Passa para o próximo campo vazio, na ordem fornecedor → produto → código
                                    alvo = when {
                                        fornecedorSel == null && fornecedor.isBlank() -> Alvo.FORNECEDOR
                                        nome.isBlank() -> Alvo.MATERIAL
                                        lote.isBlank() -> Alvo.LOTE
                                        codigoProduto.isBlank() -> Alvo.CODIGO
                                        else -> alvo
                                    }
                                },
                        ) {
                            val usadoEm = when (semRotulo(linha)) {
                                fornecedor -> "Fornecedor"
                                nome -> "Produto"
                                lote -> "Lote"
                                codigoProduto -> "Código"
                                else -> null
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(linha, modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp))
                                if (usadoEm != null) {
                                    Text("→ $usadoEm", color = Cores.Verde, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(end = 12.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Text("Área do estoque", fontSize = 14.sp, color = Cores.Cinza, modifier = Modifier.padding(horizontal = 16.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Categoria.entries.forEach { c -> Chip(c.rotulo, categoria == c) { categoria = c } }
            }
            Spacer(Modifier.height(4.dp))
            if (fornecedorSel != null) {
                Text(
                    "Fornecedor: $fornecedorSel",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            } else {
            Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = fornecedor, onValueChange = { fornecedor = it },
                    label = { Text("Fornecedor (ex.: Vitaciclo, RG)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        .onFocusChanged { if (it.isFocused) alvo = Alvo.FORNECEDOR },
                )
                val sugestoes = materiais.map { it.fornecedor }.distinctBy { it.lowercase() }
                if (sugestoes.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        sugestoes.forEach { f ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (f.equals(fornecedor, true)) Cores.VerdeClaro else Cores.CinzaClaro,
                                modifier = Modifier.clickable { fornecedor = f },
                            ) {
                                Text(f, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                }
            }
            OutlinedTextField(
                value = nome, onValueChange = { nome = it },
                label = { Text("Produto (ex.: PP preto, Pigmento laranja)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .onFocusChanged { if (it.isFocused) alvo = Alvo.MATERIAL },
            )
            Spacer(Modifier.height(8.dp))
            if (fornecedorSel == null && nome.isNotBlank() && fornecedor.isNotBlank()) {
                TextButton(
                    onClick = { val t = nome; nome = fornecedor; fornecedor = t },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("⇅ Trocar: produto ↔ fornecedor") }
            }
            OutlinedTextField(
                value = codigoProduto, onValueChange = { codigoProduto = it },
                label = { Text("Código do produto na etiqueta (opcional)") }, singleLine = true,
                supportingText = { Text("Código fixo do produto (não o lote). Com ele, a foto reconhece o produto") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .onFocusChanged { if (it.isFocused) alvo = Alvo.CODIGO },
            )
            if (materiais.isNotEmpty()) {
                TextButton(
                    onClick = { novo = false; linhas = emptyList() },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("Voltar para a lista") }
            }
        }

        Spacer(Modifier.height(16.dp))
        Titulo("2. Quanto chegou")
        OutlinedTextField(
            value = lote, onValueChange = { lote = it.uppercase() },
            label = { Text("Lote (opcional)") }, singleLine = true,
            supportingText = { Text("O lote desta entrega. Aparece no pallet, na mistura e na etiqueta") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .onFocusChanged { if (it.isFocused) alvo = Alvo.LOTE },
        )
        Spacer(Modifier.height(8.dp))
        CampoPeso(peso, "Peso total") { peso = it; sacos = "" }
        Spacer(Modifier.height(8.dp))
        Text(
            "Ou calcule por sacos:",
            color = Cores.Cinza, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            fun recalcular() {
                val q = lerNumero(sacos)
                val k = lerNumero(kgSaco)
                if (q != null && k != null) peso = numeroCampo(q * k)
            }
            OutlinedTextField(
                value = sacos,
                onValueChange = { v -> sacos = v.filter { it.isDigit() }; recalcular() },
                label = { Text("Sacos") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            Text("×", fontSize = 20.sp)
            OutlinedTextField(
                value = kgSaco,
                onValueChange = { v -> kgSaco = v.filter { it.isDigit() || it == ',' || it == '.' }; recalcular() },
                label = { Text("kg por saco") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(16.dp))
        Titulo("3. Quantos pallets iguais?")
        Text(
            "Se chegaram vários pallets do mesmo produto, fornecedor e peso, coloque a quantidade: " +
                "o app cria todos de uma vez, cada um com seu número e sua etiqueta.",
            color = Cores.Cinza, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = { quantidade = ((quantidade.toIntOrNull() ?: 1) - 1).coerceAtLeast(1).toString() },
                shape = RoundedCornerShape(14.dp), modifier = Modifier.size(58.dp),
                contentPadding = PaddingValues(0.dp),
            ) { Text("−", fontSize = 26.sp) }
            OutlinedTextField(
                value = quantidade,
                onValueChange = { v -> quantidade = v.filter { it.isDigit() }.take(3) },
                label = { Text("Pallets") }, singleLine = true,
                textStyle = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = { quantidade = ((quantidade.toIntOrNull() ?: 0) + 1).coerceAtMost(500).toString() },
                shape = RoundedCornerShape(14.dp), modifier = Modifier.size(58.dp),
                contentPadding = PaddingValues(0.dp),
            ) { Text("+", fontSize = 26.sp) }
        }
        val qtd = (quantidade.toIntOrNull() ?: 0).coerceAtMost(500)
        val pesoNum = lerNumero(peso)
        if (qtd > 1 && pesoNum != null && pesoNum > 0) {
            Text(
                "Total: $qtd pallets × ${kg(pesoNum)} = ${kg(qtd * pesoNum)}",
                fontWeight = FontWeight.Bold, color = Cores.Verde,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(16.dp))

        // Pigmento que já tem pallet: oferece somar nele em vez de criar outro
        val matSel = if (!novo) selecionado?.let { vm.material(it) } else null
        val ehPigmento = matSel?.categoria == Categoria.PIGMENTO
        val existente = if (matSel != null) {
            vm.dados.pallets.filter {
                it.materialId == matSel.id && (it.status == Status.ESTOQUE || (ehPigmento && it.status == Status.ACABOU))
            }.maxByOrNull { if (it.status == Status.ESTOQUE) it.criadoEm + 1_000_000_000_000L else it.criadoEm }
        } else null
        if (existente != null && !ehPigmento) {
            // Reciclado/virgem: normalmente cada pallet tem sua etiqueta, mas dá para somar se for pouco
            TextButton(
                onClick = {
                    if (pesoNum != null && pesoNum > 0 && vm.somar(existente.id, pesoNum, lote)) {
                        vm.ir(Tela.Feito(existente.id, "Entrada de ${kg(pesoNum)} — agora tem"))
                    }
                },
                enabled = pesoNum != null && pesoNum > 0,
                modifier = Modifier.padding(horizontal = 8.dp),
            ) { Text("Ou somar ao ${existente.rotulo} que já está no estoque (sem etiqueta nova)") }
        }
        if (existente != null && ehPigmento) {
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = Cores.VerdeClaro),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("Esse pigmento já tem o ${existente.rotulo}", fontWeight = FontWeight.Bold)
                    Text(
                        "Com ${kg(if (existente.status == Status.ACABOU) 0.0 else existente.pesoAtual)}. " +
                            "Melhor somar o que chegou nele do que criar outro pallet.",
                        fontSize = 14.sp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            BotaoGrande(
                if (pesoNum != null && pesoNum > 0) "Somar ${kg(pesoNum)} ao ${existente.rotulo}" else "Informe o peso para somar",
                Icons.Filled.Add, habilitado = pesoNum != null && pesoNum > 0,
            ) {
                if (pesoNum != null && vm.somar(existente.id, pesoNum, lote)) {
                    vm.ir(Tela.Feito(existente.id, "Entrada de ${kg(pesoNum)} — agora tem"))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Ou crie um pallet separado:", color = Cores.Cinza, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
        }
        val pronto = pesoNum != null && pesoNum > 0 && qtd >= 1 &&
            (if (novo) nome.isNotBlank() && (fornecedorSel ?: fornecedor).isNotBlank() else selecionado != null)
        BotaoGrande(if (qtd > 1) "Gerar $qtd etiquetas" else "Gerar etiqueta", Icons.Filled.QrCode, habilitado = pronto) {
            val mId = if (novo) vm.criarMaterial(nome, fornecedorSel ?: fornecedor, codigoProduto, categoria).id else selecionado
            if (mId != null && pesoNum != null) {
                if (qtd > 1) {
                    val ps = vm.criarPallets(mId, pesoNum, qtd, lote)
                    vm.ir(Tela.EtiquetasLote(ps.map { it.id }))
                } else {
                    val p = vm.criarPallet(mId, pesoNum, lote = lote)
                    vm.ir(Tela.Etiqueta(p.id, nova = true))
                }
            }
        }
    }
}

@Composable
internal fun Titulo(texto: String) {
    Text(
        texto,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun OpcaoMaterial(m: Material, marcado: Boolean, aoClicar: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (marcado) Cores.VerdeClaro else Color.White,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .border(if (marcado) 2.dp else 1.dp, if (marcado) Cores.Verde else Cores.CinzaClaro, RoundedCornerShape(12.dp))
            .clickable { aoClicar() },
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m.nome, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(
                    m.fornecedor + " · " + m.categoria.rotulo + if (m.codigoProduto.isNotBlank()) " · Cód. ${m.codigoProduto}" else "",
                    color = Cores.Cinza, fontSize = 14.sp,
                )
            }
            if (marcado) Icon(Icons.Filled.CheckCircle, null, tint = Cores.Verde)
        }
    }
}

// =====================================================================
// Etiqueta
// =====================================================================

@Composable
private fun TelaEtiqueta(vm: EstoqueViewModel, palletId: Long, nova: Boolean) {
    val ctx = LocalContext.current
    val p = vm.pallet(palletId)
    val m = p?.let { vm.material(it.materialId) }
    if (p == null || m == null) {
        Cabecalho("Etiqueta", voltar = { vm.voltar() })
        return
    }
    val bmp = remember(p, m) { Etiquetas.etiqueta(p, m) }
    Pagina {
        Cabecalho(if (nova) "Etiqueta pronta" else "Etiqueta ${p.rotulo}", voltar = { vm.voltar() })
        if (nova) {
            Text(
                "${m.titulo} ${p.rotulo} entrou no estoque com ${kg(p.pesoAtual)}. Imprima e cole no pallet.",
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Etiqueta",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .aspectRatio(bmp.width.toFloat() / bmp.height)
                .border(1.dp, Cores.CinzaClaro),
        )
        Spacer(Modifier.height(16.dp))
        BotaoGrande("Imprimir", Icons.Filled.Print) { Etiquetas.imprimir(ctx, bmp, p.codigo) }
        Spacer(Modifier.height(8.dp))
        BotaoSecundario("Enviar p/ app da impressora", Icons.Filled.Share) { Etiquetas.compartilhar(ctx, bmp, p.codigo) }
        if (nova) {
            Spacer(Modifier.height(8.dp))
            BotaoSecundario("Outro pallet de ${m.nome} – ${m.fornecedor}", Icons.Filled.Add) {
                vm.abrirAba(Tela.NovoPallet(m.id))
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { vm.abrirAba(Tela.Estoque) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Concluir")
            }
        }
    }
}

// =====================================================================
// Detalhe do pallet (abre ao escanear)
// =====================================================================

@Composable
private fun TelaDetalhe(vm: EstoqueViewModel, palletId: Long) {
    val p = vm.pallet(palletId)
    val m = p?.let { vm.material(it.materialId) }
    if (p == null || m == null) {
        Column {
            Cabecalho("Pallet", voltar = { vm.voltar() })
            Text("Esse pallet foi excluído.", modifier = Modifier.padding(16.dp))
        }
        return
    }
    var sobra by remember(p.id, p.status) { mutableStateOf("") }
    var confirmarAcabou by remember { mutableStateOf(false) }
    var recontar by remember { mutableStateOf(false) }
    var excluir by remember { mutableStateOf(false) }
    var desfazer by remember { mutableStateOf(false) }
    var editarLote by remember { mutableStateOf(false) }
    var saiuPig by remember(p.id, p.pesoAtual) { mutableStateOf("") }
    var modo by remember(p.id) {
        mutableStateOf(if (m.categoria == Categoria.PIGMENTO) ModoPallet.SAIDA else ModoPallet.INTEIRO)
    }
    var mistura by remember(p.id) { mutableStateOf(vm.ultimaMistura) }

    Pagina {
        Cabecalho("Pallet ${p.rotulo}", voltar = { vm.voltar() })
        Card(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.nome, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(m.fornecedor, fontSize = 16.sp, color = Cores.Cinza)
                        if (m.codigoProduto.isNotBlank()) {
                            Text("Cód. do produto ${m.codigoProduto}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Cores.Verde)
                        }
                        Text("Código ${p.codigo}", fontSize = 13.sp, color = Cores.Cinza)
                        Text(
                            if (p.lote.isNotBlank()) "Lote ${p.lote}" else "Sem lote informado",
                            fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            color = if (p.lote.isNotBlank()) Color.Black else Cores.Cinza,
                            modifier = Modifier.clickable { editarLote = true }.padding(top = 4.dp),
                        )
                    }
                    StatusChip(p.status)
                }
                Spacer(Modifier.height(12.dp))
                Row {
                    Info("Entrada", kg(p.pesoEntrada), Modifier.weight(1f))
                    val rotulo = when (p.status) {
                        Status.ESTOQUE -> "No estoque"
                        Status.RETIRADO -> "Foi p/ mistura"
                        Status.ACABOU -> "Sobrou"
                    }
                    Info(rotulo, kg(p.pesoAtual), Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        when (p.status) {
            Status.ESTOQUE -> {
                vm.maisAntigoQue(p)?.let { velho ->
                    Card(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable { vm.trocar(Tela.DetalhePallet(velho.id)) },
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF8E1)),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Tem um mais antigo deste produto", fontWeight = FontWeight.Bold)
                            Text(
                                "${velho.rotulo}, entrada ${dataCurta(velho.criadoEm)} (${kg(velho.pesoAtual)}). " +
                                    "O ideal é usar ele primeiro. Toque para abrir.",
                                fontSize = 14.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                // Mesmo padrão em todas as áreas: Saída em kg, Entrada (soma) e Pallet inteiro p/ mistura
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Chip("Saída (kg)", modo == ModoPallet.SAIDA) { modo = ModoPallet.SAIDA }
                    Chip("Entrada", modo == ModoPallet.ENTRADA) { modo = ModoPallet.ENTRADA }
                    Chip("Pallet inteiro", modo == ModoPallet.INTEIRO) { modo = ModoPallet.INTEIRO }
                }
                Spacer(Modifier.height(8.dp))
                when (modo) {
                    ModoPallet.ENTRADA -> EntradaPigmento(vm, p)
                    ModoPallet.SAIDA -> {
                        OutlinedTextField(
                            value = mistura, onValueChange = { mistura = it },
                            label = { Text("Mistura / OP (opcional)") }, singleLine = true,
                            supportingText = { Text("Para saber depois em qual mistura entrou") },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Card(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            colors = CardDefaults.cardColors(containerColor = Cores.LaranjaClaro),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text("Quanto saiu para a mistura?", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text("Tem ${kg(p.pesoAtual)}. A baixa desconta só o que saiu, e o resto fica no estoque.", fontSize = 15.sp)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        CampoPeso(saiuPig, "Quantos kg saíram") { saiuPig = it }
                        Spacer(Modifier.height(8.dp))
                        CalculoSacos("Sacos que saíram") { saiuPig = it }
                        val kgPig = lerNumero(saiuPig)
                        val demais = kgPig != null && kgPig > p.pesoAtual + 0.001
                        if (demais) {
                            Text(
                                "É mais do que tem (${kg(p.pesoAtual)}).",
                                color = Cores.Vermelho, fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        } else if (kgPig != null && kgPig > 0) {
                            Text(
                                "Fica no estoque: ${kg(p.pesoAtual - kgPig)}",
                                fontWeight = FontWeight.SemiBold, color = Cores.Verde,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        BotaoGrande("Dar baixa", Icons.Filled.Upload, cor = Cores.Laranja, habilitado = kgPig != null && kgPig > 0 && !demais) {
                            if (kgPig != null && vm.consumir(p.id, kgPig, mistura)) {
                                val resta = vm.pallet(p.id)?.pesoAtual ?: 0.0
                                vm.trocar(Tela.Feito(p.id, if (resta > 0) "Baixa de ${kg(kgPig)} — restam" else "Baixa de ${kg(kgPig)} — acabou"))
                            }
                        }
                    }
                    ModoPallet.INTEIRO -> {
                        OutlinedTextField(
                            value = mistura, onValueChange = { mistura = it },
                            label = { Text("Mistura / OP (opcional)") }, singleLine = true,
                            supportingText = { Text("Para saber depois em qual mistura este pallet entrou") },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "O pallet inteiro (${kg(p.pesoAtual)}) vai para a mistura. Quando voltar, escaneie de novo e informe quanto sobrou.",
                            color = Cores.Cinza, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        BotaoGrande("Remover para a mistura", Icons.Filled.Upload) {
                            vm.retirar(p.id, mistura)
                            vm.trocar(Tela.Feito(p.id, "Removido para a mistura"))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                BotaoSecundario("Recontagem (corrigir peso)", Icons.Filled.Edit) { recontar = true }
            }

            Status.RETIRADO -> {
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = Cores.LaranjaClaro),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Voltando da mistura?", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            "Saíram ${kg(p.pesoRetirado)} em ${dataHora(vm.movimentosDe(p.id).firstOrNull()?.data ?: p.criadoEm)}. Quanto sobrou?",
                            fontSize = 15.sp,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                CampoPeso(sobra, "Quanto sobrou") { sobra = it }
                Spacer(Modifier.height(8.dp))
                CalculoSacos("Sacos que sobraram") { sobra = it }
                val sobraNum = lerNumero(sobra)
                val maior = sobraNum != null && sobraNum > p.pesoRetirado
                if (maior) {
                    Text(
                        "Atenção: é mais do que saiu (${kg(p.pesoRetirado)}). Confira o peso.",
                        color = Cores.Vermelho, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                } else if (sobraNum != null && sobraNum > 0) {
                    Text(
                        "Foi usado ${kg(p.pesoRetirado - sobraNum)}",
                        color = Cores.Cinza, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                BotaoGrande("Voltar pro estoque", Icons.Filled.Inventory2, habilitado = sobraNum != null && sobraNum > 0 && !maior) {
                    if (sobraNum != null) {
                        vm.retornar(p.id, sobraNum)
                        vm.trocar(Tela.Feito(p.id, "Voltou pro estoque"))
                    }
                }
                Spacer(Modifier.height(8.dp))
                BotaoSecundario("Usou tudo, não sobrou nada") { confirmarAcabou = true }
            }

            Status.ACABOU -> {
                if (m.categoria == Categoria.PIGMENTO) {
                    Text(
                        "Esse pigmento acabou. Se chegou mais, dê a entrada aqui mesmo:",
                        color = Cores.Cinza, modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    EntradaPigmento(vm, p)
                } else {
                    Text(
                        "Esse pallet já foi todo usado. A etiqueta pode ser jogada fora.",
                        color = Cores.Cinza, modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(Modifier.padding(horizontal = 8.dp)) {
            if (p.status != Status.ACABOU) {
                TextButton(onClick = { vm.ir(Tela.Etiqueta(p.id, nova = false)) }) {
                    Icon(Icons.Filled.Print, null)
                    Spacer(Modifier.width(4.dp))
                    Text("Reimprimir etiqueta")
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { excluir = true }) {
                Icon(Icons.Filled.Delete, null, tint = Cores.Vermelho)
                Spacer(Modifier.width(4.dp))
                Text("Excluir", color = Cores.Vermelho)
            }
        }

        Spacer(Modifier.height(8.dp))
        vm.ultimaDesfazivel(p.id)?.let { ult ->
            TextButton(onClick = { desfazer = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(Icons.AutoMirrored.Filled.Undo, null)
                Spacer(Modifier.width(4.dp))
                Text("Desfazer: ${ult.tipo.rotulo} (${dataHora(ult.data)})")
            }
        }
        Titulo("Histórico deste pallet")
        vm.movimentosDe(p.id).forEach { mov -> ItemMovimento(mov, null) }
    }

    if (confirmarAcabou) {
        AlertDialog(
            onDismissRequest = { confirmarAcabou = false },
            title = { Text("Usou tudo?") },
            text = { Text("O pallet ${p.rotulo} sai do estoque de vez (${kg(p.pesoRetirado)} usados).") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarAcabou = false
                    vm.acabou(p.id)
                    vm.trocar(Tela.Feito(p.id, "Pallet finalizado (usou tudo)"))
                }) { Text("Sim, acabou") }
            },
            dismissButton = { TextButton(onClick = { confirmarAcabou = false }) { Text("Cancelar") } },
        )
    }

    if (recontar) {
        var novoPeso by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { recontar = false },
            title = { Text("Recontagem") },
            text = {
                Column {
                    Text("Peso registrado agora: ${kg(p.pesoAtual)}. Qual o peso certo?")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = novoPeso,
                        onValueChange = { v -> novoPeso = v.filter { it.isDigit() || it == ',' || it == '.' } },
                        label = { Text("Peso (kg)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = lerNumero(novoPeso)
                    if (v != null) {
                        vm.ajustar(p.id, v)
                        recontar = false
                    }
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { recontar = false }) { Text("Cancelar") } },
        )
    }

    if (editarLote) {
        var novoLote by remember { mutableStateOf(p.lote) }
        AlertDialog(
            onDismissRequest = { editarLote = false },
            title = { Text("Lote do pallet ${p.rotulo}") },
            text = {
                OutlinedTextField(
                    value = novoLote, onValueChange = { novoLote = it.uppercase() },
                    label = { Text("Lote") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
            },
            confirmButton = { TextButton(onClick = { vm.editarLote(p.id, novoLote); editarLote = false }) { Text("Salvar") } },
            dismissButton = { TextButton(onClick = { editarLote = false }) { Text("Cancelar") } },
        )
    }

    if (desfazer) {
        val ult = vm.ultimaDesfazivel(p.id)
        AlertDialog(
            onDismissRequest = { desfazer = false },
            title = { Text("Desfazer?") },
            text = { Text("Cancelar \"${ult?.tipo?.rotulo ?: ""}\" de ${m.titulo} ${p.rotulo}. Use quando foi engano.") },
            confirmButton = {
                TextButton(onClick = { desfazer = false; vm.desfazer(p.id) }) { Text("Desfazer") }
            },
            dismissButton = { TextButton(onClick = { desfazer = false }) { Text("Cancelar") } },
        )
    }

    if (excluir) {
        AlertDialog(
            onDismissRequest = { excluir = false },
            title = { Text("Excluir pallet ${p.rotulo}?") },
            text = { Text("Use só se foi cadastrado errado. Ele some do estoque e do histórico.") },
            confirmButton = {
                TextButton(onClick = {
                    excluir = false
                    vm.excluir(p.id)
                    vm.voltar()
                }) { Text("Excluir", color = Cores.Vermelho) }
            },
            dismissButton = { TextButton(onClick = { excluir = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
internal fun Info(rotulo: String, valor: String, modifier: Modifier) {
    Column(modifier) {
        Text(rotulo, color = Cores.Cinza, fontSize = 13.sp)
        Text(valor, fontWeight = FontWeight.Bold, fontSize = 20.sp)
    }
}

@Composable
internal fun ItemMovimento(mov: Movimento, titulo: String?, aoClicar: (() -> Unit)? = null) {
    val cor = when (mov.tipo) {
        TipoMov.ENTRADA, TipoMov.IMPORTADO, TipoMov.RETORNO -> Cores.Verde
        TipoMov.RETIRADA, TipoMov.CONSUMO -> Cores.Laranja
        TipoMov.ACABOU -> Cores.Cinza
        TipoMov.AJUSTE -> Color(0xFF1565C0)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .let { if (aoClicar != null) it.clickable { aoClicar() } else it }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(cor, RoundedCornerShape(50)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${mov.tipo.rotulo} · ${kg(mov.peso)}", fontWeight = FontWeight.SemiBold)
            if (titulo != null) Text(titulo, fontSize = 14.sp)
            if (mov.obs.isNotBlank()) Text(mov.obs, color = Cores.Cinza, fontSize = 13.sp)
            Text(dataHora(mov.data), color = Cores.Cinza, fontSize = 12.sp)
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Cores.CinzaClaro)
}

// =====================================================================
// Pallet que não está neste celular
// =====================================================================

@Composable
private fun TelaDesconhecido(vm: EstoqueViewModel, lido: CodigoQR.Lido) {
    Pagina {
        Cabecalho("Pallet ${lido.codigo}", voltar = { vm.voltar() })
        Text(
            "Essa etiqueta é do app, mas o pallet não está cadastrado neste celular.",
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(12.dp))
        Card(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(lido.nome, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(lido.fornecedor, color = Cores.Cinza)
                Spacer(Modifier.height(8.dp))
                Text(kg(lido.peso), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(16.dp))
        BotaoGrande("Cadastrar no estoque", Icons.Filled.AddBox) { vm.cadastrarPelaEtiqueta(lido) }
    }
}

// =====================================================================
// Histórico
// =====================================================================

@Composable
private fun TelaHistorico(vm: EstoqueViewModel) {
    val d = vm.dados
    val palletPorId = d.pallets.associateBy { it.id }
    val materialPorId = d.materiais.associateBy { it.id }
    var busca by remember { mutableStateOf("") }
    val termo = busca.trim()
    val movs = d.movimentos.sortedByDescending { it.data }
        .filter { mv ->
            if (termo.isEmpty()) return@filter true
            val p = palletPorId[mv.palletId]
            val m = p?.let { materialPorId[it.materialId] }
            listOfNotNull(mv.obs, m?.titulo, m?.codigoProduto, p?.codigo, p?.rotulo, p?.lote, mv.tipo.rotulo).any { it.contains(termo, ignoreCase = true) }
        }
    val porDia = movs.groupBy { inicioDoDia(it.data) }.toList()   // já vem do mais novo para o mais velho
    val hoje = inicioDoDia()
    val diaFmt = SimpleDateFormat("EEEE, dd/MM/yyyy", Locale("pt", "BR"))
    val horaFmt = SimpleDateFormat("HH:mm", Locale("pt", "BR"))

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Cabecalho("Histórico") }
        item {
            OutlinedTextField(
                value = busca, onValueChange = { busca = it },
                placeholder = { Text("Buscar (produto, mistura, código, lote…)") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true, shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (porDia.isEmpty()) {
            item { Text("Nada encontrado.", color = Cores.Cinza, modifier = Modifier.padding(16.dp)) }
        }
        porDia.forEach { (dia, lista) ->
            // Hoje vem aberto; os outros dias, fechados. Na busca, tudo aberto.
            val chave = "dia:$dia"
            val aberto = termo.isNotEmpty() || (if (dia == hoje) chave !in vm.expandidos else chave in vm.expandidos)
            val entrou = lista.filter { it.tipo == TipoMov.ENTRADA || it.tipo == TipoMov.IMPORTADO }.sumOf { it.peso }
            val saiu = lista.filter { it.tipo == TipoMov.CONSUMO || it.tipo == TipoMov.RETIRADA }.sumOf { it.peso }
            item(key = chave) {
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                ) {
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.alternar(chave) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            val titulo = if (dia == hoje) "Hoje" else diaFmt.format(Date(dia)).replaceFirstChar { it.uppercase() }
                            Text(titulo, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(
                                "${lista.size} registro" + (if (lista.size == 1) "" else "s") +
                                    (if (entrou > 0) " · entrou ${kg(entrou)}" else "") +
                                    (if (saiu > 0) " · saiu ${kg(saiu)}" else ""),
                                color = Cores.Cinza, fontSize = 13.sp,
                            )
                        }
                        Icon(if (aberto) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Cores.Cinza)
                    }
                    if (aberto) {
                        lista.forEach { mv ->
                            val p = palletPorId[mv.palletId]
                            val m = p?.let { materialPorId[it.materialId] }
                            val cor = when (mv.tipo) {
                                TipoMov.ENTRADA, TipoMov.IMPORTADO, TipoMov.RETORNO -> Cores.Verde
                                TipoMov.RETIRADA, TipoMov.CONSUMO -> Cores.Laranja
                                TipoMov.ACABOU -> Cores.Cinza
                                TipoMov.AJUSTE -> Color(0xFF1565C0)
                            }
                            HorizontalDivider(color = Cores.CinzaClaro)
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { if (p != null) vm.ir(Tela.DetalhePallet(p.id)) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(horaFmt.format(Date(mv.data)), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.width(50.dp))
                                Box(Modifier.padding(top = 5.dp).size(9.dp).background(cor, RoundedCornerShape(50)))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("${mv.tipo.rotulo} · ${kg(mv.peso)}", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    Text(
                                        listOfNotNull(m?.nome, p?.rotulo).joinToString(" "),
                                        fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    val extra = listOfNotNull(
                                        p?.lote?.takeIf { it.isNotBlank() }?.let { "Lote $it" },
                                        mv.obs.takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
                                    if (extra.isNotEmpty()) {
                                        Text(extra, color = Cores.Cinza, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// Backup
// =====================================================================

@Composable
private fun TelaBackup(vm: EstoqueViewModel) {
    val ctx = LocalContext.current
    var textoRestaurar by remember { mutableStateOf<String?>(null) }
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            textoRestaurar = try {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } catch (e: Exception) {
                null
            }
            if (textoRestaurar == null) vm.aviso = "Não consegui abrir o arquivo"
        }
    }

    Pagina {
        Cabecalho("Backup", voltar = { vm.voltar() })
        Text(
            "O app faz sozinho, uma vez por dia, um backup na pasta Documentos/Estoque do celular, e o Android " +
                "também guarda os dados do app na sua conta Google. Mesmo assim, de vez em quando mande um backup " +
                "pro WhatsApp, e-mail ou Google Drive: se perder o celular, é só restaurar em outro.",
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "${vm.dados.materiais.size} materiais · ${vm.dados.pallets.size} pallets · ${vm.dados.movimentos.size} registros",
            color = Cores.Cinza, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(20.dp))
        BotaoGrande("Salvar backup", Icons.Filled.Share) {
            val pasta = File(ctx.cacheDir, "backup").apply { mkdirs() }
            val nome = "estoque-backup-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".json"
            val arq = File(pasta, nome)
            arq.writeText(vm.backupJson())
            Etiquetas.enviarArquivo(ctx, arq, "application/json", "Salvar backup em…")
        }
        Spacer(Modifier.height(8.dp))
        BotaoSecundario("Fazer backup automático agora", Icons.Filled.Save) { vm.fazerBackupAutomatico(forcar = true) }
        Spacer(Modifier.height(8.dp))
        BotaoSecundario("Restaurar backup", Icons.Filled.Upload) {
            abrir.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*"))
        }
    }

    val texto = textoRestaurar
    if (texto != null) {
        AlertDialog(
            onDismissRequest = { textoRestaurar = null },
            title = { Text("Restaurar backup?") },
            text = { Text("O estoque atual deste celular vai ser trocado pelo do backup.") },
            confirmButton = {
                TextButton(onClick = {
                    textoRestaurar = null
                    vm.restaurar(texto)
                }) { Text("Restaurar") }
            },
            dismissButton = { TextButton(onClick = { textoRestaurar = null }) { Text("Cancelar") } },
        )
    }
}


// =====================================================================
// Confirmação depois de remover / voltar (não volta sozinho para a câmera)
// =====================================================================

@Composable
private fun TelaFeito(vm: EstoqueViewModel, palletId: Long, mensagem: String) {
    val p = vm.pallet(palletId)
    val m = p?.let { vm.material(it.materialId) }
    var desfeito by remember { mutableStateOf(false) }
    Pagina {
        Spacer(Modifier.height(40.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Filled.CheckCircle, null,
                tint = if (desfeito) Cores.Cinza else Cores.Verde,
                modifier = Modifier.size(88.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                if (desfeito) "Desfeito" else mensagem,
                fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
            if (p != null && m != null) {
                Spacer(Modifier.height(8.dp))
                Text(m.nome, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("${m.fornecedor} · ${p.rotulo}", fontSize = 16.sp, color = Cores.Cinza)
                if (p.lote.isNotBlank()) Text("Lote ${p.lote}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(kg(if (p.status == Status.RETIRADO) p.pesoRetirado else p.pesoAtual), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(32.dp))
        BotaoGrande("Escanear próximo", Icons.Filled.QrCodeScanner) { vm.abrirAba(Tela.Escanear) }
        Spacer(Modifier.height(8.dp))
        BotaoSecundario("Ver estoque", Icons.Filled.Inventory2) { vm.abrirAba(Tela.Estoque) }
        if (!desfeito && p != null && vm.ultimaDesfazivel(p.id) != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = { vm.desfazer(palletId); desfeito = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, null, tint = Cores.Vermelho)
                Spacer(Modifier.width(4.dp))
                Text("Desfazer (foi engano)", color = Cores.Vermelho)
            }
        }
    }
}


/** Calculadora "sacos × kg por saco". Chama [aoCalcular] com o peso pronto para o campo. */
@Composable
internal fun CalculoSacos(rotuloSacos: String, aoCalcular: (String) -> Unit) {
    var sacos by remember { mutableStateOf("") }
    var kgSaco by remember { mutableStateOf("25") }
    fun recalcular() {
        val q = lerNumero(sacos)
        val k = lerNumero(kgSaco)
        if (q != null && k != null) aoCalcular(numeroCampo(q * k))
    }
    Text(
        "Ou calcule por sacos:",
        color = Cores.Cinza, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp),
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = sacos,
            onValueChange = { v -> sacos = v.filter { it.isDigit() }; recalcular() },
            label = { Text(rotuloSacos) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Text("×", fontSize = 20.sp)
        OutlinedTextField(
            value = kgSaco,
            onValueChange = { v -> kgSaco = v.filter { it.isDigit() || it == ',' || it == '.' }; recalcular() },
            label = { Text("kg por saco") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
        )
    }
}


/** "FORNECEDOR: MHC" -> "MHC" · "MATERIAL: PP RANDOM" -> "PP RANDOM" (tira o rótulo da etiqueta). */
internal fun semRotulo(linha: String): String {
    val i = linha.indexOf(':')
    if (i <= 0 || i > 20) return linha.trim()
    val antes = linha.substring(0, i)
    val depois = linha.substring(i + 1).trim()
    return if (depois.isNotEmpty() && antes.all { it.isLetter() || it == ' ' || it == '.' || it == '/' }) depois else linha.trim()
}

// =====================================================================
// Vários pallets de uma vez
// =====================================================================

@Composable
private fun TelaEtiquetasLote(vm: EstoqueViewModel, ids: List<Long>) {
    val ctx = LocalContext.current
    val itens = ids.mapNotNull { id -> vm.pallet(id)?.let { p -> vm.material(p.materialId)?.let { m -> p to m } } }
    if (itens.isEmpty()) {
        Column {
            Cabecalho("Etiquetas", voltar = { vm.voltar() })
            Text("Esses pallets foram excluídos.", modifier = Modifier.padding(16.dp))
        }
        return
    }
    val m = itens.first().second
    val nums = itens.map { it.first.numero }
    Pagina {
        Cabecalho("${itens.size} etiquetas prontas", voltar = { vm.voltar() })
        Card(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            colors = CardDefaults.cardColors(containerColor = Cores.VerdeClaro),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(m.nome, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(m.fornecedor, color = Cores.Cinza)
                Spacer(Modifier.height(6.dp))
                Text("${itens.size} pallets × ${kg(itens.first().first.pesoEntrada)} = ${kg(itens.sumOf { it.first.pesoEntrada })}", fontWeight = FontWeight.SemiBold)
                Text("Nº ${nums.min()} até Nº ${nums.max()}", color = Cores.Cinza)
                itens.first().first.lote.takeIf { it.isNotBlank() }?.let { Text("Lote $it", fontWeight = FontWeight.SemiBold) }
            }
        }
        Spacer(Modifier.height(16.dp))
        BotaoGrande("Imprimir todas", Icons.Filled.Print) { Etiquetas.imprimirVarias(ctx, itens) }
        Spacer(Modifier.height(8.dp))
        BotaoSecundario("Enviar todas p/ app da impressora", Icons.Filled.Share) { Etiquetas.compartilharVarias(ctx, itens, comoPdf = false) }
        Spacer(Modifier.height(8.dp))
        BotaoSecundario("Enviar todas em PDF", Icons.Filled.Share) { Etiquetas.compartilharVarias(ctx, itens, comoPdf = true) }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { vm.abrirAba(Tela.Estoque) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Concluir") }
        Titulo("Cada etiqueta")
        itens.forEach { (p, mm) ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.ir(Tela.Etiqueta(p.id, nova = false)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${mm.nome} ${p.rotulo}", fontWeight = FontWeight.SemiBold)
                    Text(p.codigo, color = Cores.Cinza, fontSize = 13.sp)
                }
                Text(kg(p.pesoAtual))
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Cores.CinzaClaro)
        }
    }
}


@Composable
private fun EditarProduto(vm: EstoqueViewModel, m: Material) {
    var abrir by remember { mutableStateOf(false) }
    TextButton(onClick = { abrir = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
        Icon(Icons.Filled.Edit, null)
        Spacer(Modifier.width(4.dp))
        Text("Corrigir nome, fornecedor ou código")
    }
    if (abrir) {
        var nome by remember { mutableStateOf(m.nome) }
        var forn by remember { mutableStateOf(m.fornecedor) }
        var cod by remember { mutableStateOf(m.codigoProduto) }
        AlertDialog(
            onDismissRequest = { abrir = false },
            title = { Text("Corrigir produto") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(forn, { forn = it }, label = { Text("Fornecedor") }, singleLine = true)
                    OutlinedTextField(nome, { nome = it }, label = { Text("Produto") }, singleLine = true)
                    OutlinedTextField(cod, { cod = it }, label = { Text("Código do produto") }, singleLine = true)
                    Text("As etiquetas já coladas continuam funcionando.", fontSize = 13.sp, color = Cores.Cinza)
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.editarMaterial(m.id, nome, forn, cod); abrir = false }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { abrir = false }) { Text("Cancelar") } },
        )
    }
}


// =====================================================================
// Busca na tela inicial
// =====================================================================

@Composable
private fun ResultadosBusca(vm: EstoqueViewModel, busca: String) {
    val termo = busca.trim()
    val t = normalizar(termo)
    val d = vm.dados
    fun bate(texto: String) = texto.contains(termo, ignoreCase = true) || (t.isNotEmpty() && normalizar(texto).contains(t))

    // Produtos (por nome, fornecedor, código do produto ou sigla)
    val produtos = d.materiais
        .filter { bate(it.nome) || bate(it.fornecedor) || bate(it.codigoProduto) || bate(it.sigla) || bate(it.titulo) }
        .sortedWith(compareBy({ it.nome.lowercase() }, { it.fornecedor.lowercase() }))
    // Pallets pelo código da etiqueta (ex.: VIT-PPP-002)
    val pallets = d.pallets
        .filter { bate(it.codigo) || (it.lote.isNotBlank() && bate(it.lote)) }
        .sortedByDescending { it.criadoEm }
        .take(30)

    if (produtos.isEmpty() && pallets.isEmpty()) {
        Text(
            "Nada encontrado para \"$termo\".",
            color = Cores.Cinza, modifier = Modifier.padding(16.dp),
        )
        return
    }
    if (produtos.isNotEmpty()) {
        Titulo("Produtos")
        produtos.forEach { m ->
            val ps = d.pallets.filter { it.materialId == m.id }
            val est = ps.filter { it.status == Status.ESTOQUE }
            val mis = ps.filter { it.status == Status.RETIRADO }
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable { vm.ir(Tela.ListaPallets(m.id)) },
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.nome, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            m.fornecedor + " · " + m.categoria.rotulo +
                                if (m.codigoProduto.isNotBlank()) " · Cód. ${m.codigoProduto}" else "",
                            color = Cores.Cinza, fontSize = 14.sp,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(kg(est.sumOf { it.pesoAtual }), fontWeight = FontWeight.Bold, color = Cores.Verde, fontSize = 17.sp)
                        Text(plural(est.size), color = Cores.Cinza, fontSize = 13.sp)
                        if (mis.isNotEmpty()) Text("+${mis.size} na mistura", color = Cores.Laranja, fontSize = 13.sp)
                    }
                }
            }
        }
    }
    if (pallets.isNotEmpty()) {
        Titulo("Pallets (código da etiqueta ou lote)")
        pallets.forEach { p ->
            val m = vm.material(p.materialId)
            Row(
                Modifier.fillMaxWidth().clickable { vm.ir(Tela.DetalhePallet(p.id)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${m?.titulo ?: ""} ${p.rotulo}", fontWeight = FontWeight.SemiBold)
                    Text(p.codigo + if (p.lote.isNotBlank()) " · Lote ${p.lote}" else "", color = Cores.Cinza, fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(kg(p.pesoAtual), fontWeight = FontWeight.SemiBold)
                    StatusChip(p.status)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Cores.CinzaClaro)
        }
    }
}


/** Procura o lote no texto lido da etiqueta ("LOTE: ABC123", ou "LOTE" com o número na linha de baixo). */
internal fun acharLote(linhas: List<String>): String? {
    linhas.forEachIndexed { i, l ->
        val n = normalizar(l)
        if (n.startsWith("LOTE") || n.startsWith("LOT") && l.contains(':')) {
            val v = semRotulo(l)
            if (v != l.trim() && v.isNotBlank() && v.any { it.isDigit() }) return v
            val resto = l.trim().drop(4).trim().trimStart(':', '.', '-', ' ')
            if (resto.length >= 3 && resto.any { it.isDigit() }) return resto
            linhas.getOrNull(i + 1)?.trim()?.takeIf { it.length >= 3 && it.any { c -> c.isDigit() } }?.let { return it }
        }
    }
    return null
}


internal fun inicioDoDia(ms: Long = System.currentTimeMillis()): Long {
    val c = java.util.Calendar.getInstance()
    c.timeInMillis = ms
    c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0)
    c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

// =====================================================================
// Saídas de pigmento (todas as baixas, em ordem de horário)
// =====================================================================

private enum class PeriodoPig(val rotulo: String, val dias: Int?) { HOJE("Hoje", 0), SEMANA("7 dias", 6), MES("30 dias", 29), TUDO("Tudo", null) }

@Composable
private fun TelaSaidasPigmento(vm: EstoqueViewModel) {
    var periodo by remember { mutableStateOf(PeriodoPig.HOJE) }
    var busca by remember { mutableStateOf("") }
    val d = vm.dados
    val matDe = d.materiais.associateBy { it.id }
    val palDe = d.pallets.associateBy { it.id }
    val desde = periodo.dias?.let { inicioDoDia() - it * 24L * 60 * 60 * 1000 } ?: 0L
    val termo = busca.trim()
    val saidas = d.movimentos
        .filter { mv ->
            if (mv.tipo != TipoMov.CONSUMO || mv.data < desde) return@filter false
            val p = palDe[mv.palletId] ?: return@filter false
            val m = matDe[p.materialId] ?: return@filter false
            (vm.filtroCategoria == null || m.categoria == vm.filtroCategoria) && (termo.isEmpty() ||
                listOf(m.nome, m.fornecedor, m.codigoProduto, p.codigo, p.lote, mv.obs).any { it.contains(termo, ignoreCase = true) })
        }
        .sortedByDescending { it.data }
    val diaFmt = SimpleDateFormat("EEEE, dd/MM/yyyy", Locale("pt", "BR"))
    val horaFmt = SimpleDateFormat("HH:mm", Locale("pt", "BR"))

    Pagina {
        Cabecalho(if (vm.filtroCategoria == Categoria.PIGMENTO) "Saídas de pigmento" else "Saídas em kg", voltar = { vm.voltar() })
        FiltroAreas(vm)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PeriodoPig.entries.forEach { p -> Chip(p.rotulo, periodo == p) { periodo = p } }
        }
        OutlinedTextField(
            value = busca, onValueChange = { busca = it },
            placeholder = { Text("Filtrar por pigmento, código, lote ou mistura") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Text(
            "Total: ${kg(saidas.sumOf { it.peso })} · ${saidas.size} saída" + if (saidas.size == 1) "" else "s",
            fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Cores.Laranja,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (saidas.isEmpty()) {
            Text("Nenhuma saída em kg nesse período.", color = Cores.Cinza, modifier = Modifier.padding(16.dp))
        }
        saidas.groupBy { inicioDoDia(it.data) }.forEach { (dia, lista) ->
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(diaFmt.format(Date(dia)).replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Bold, color = Cores.Cinza, modifier = Modifier.weight(1f))
                Text(kg(lista.sumOf { it.peso }), fontWeight = FontWeight.Bold, color = Cores.Cinza)
            }
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                lista.forEachIndexed { i, mv ->
                    val p = palDe[mv.palletId]
                    val m = p?.let { matDe[it.materialId] }
                    if (i > 0) HorizontalDivider(color = Cores.CinzaClaro)
                    Row(
                        Modifier.fillMaxWidth().clickable { if (p != null) vm.ir(Tela.DetalhePallet(p.id)) }.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(horaFmt.format(Date(mv.data)), fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.width(56.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m?.nome ?: "", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            val linha2 = listOfNotNull(
                                m?.codigoProduto?.takeIf { it.isNotBlank() }?.let { "Cód. $it" },
                                m?.fornecedor,
                                p?.rotulo,
                                p?.lote?.takeIf { it.isNotBlank() }?.let { "Lote $it" },
                            ).joinToString(" · ")
                            Text(linha2, color = Cores.Cinza, fontSize = 13.sp)
                            if (mv.obs.isNotBlank()) Text(mv.obs, fontSize = 14.sp, color = Cores.Verde)
                            Text("Ficou no pallet: ${kg(mv.saldo)}", color = Cores.Cinza, fontSize = 13.sp)
                        }
                        Text("−" + kg(mv.peso), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Cores.Laranja)
                    }
                }
            }
        }
    }
}


/** Pigmento: soma o que chegou no pallet que já existe (sem criar pallet novo). */
@Composable
private fun EntradaPigmento(vm: EstoqueViewModel, p: Pallet) {
    var chegou by remember(p.id, p.pesoAtual) { mutableStateOf("") }
    var lote by remember(p.id) { mutableStateOf("") }
    val atual = if (p.status == Status.ACABOU) 0.0 else p.pesoAtual
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Cores.VerdeClaro),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Quanto chegou?", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("Soma no que já tem (${kg(atual)}). Não cria pallet novo.", fontSize = 15.sp)
        }
    }
    Spacer(Modifier.height(12.dp))
    CampoPeso(chegou, "Quantos kg chegaram") { chegou = it }
    Spacer(Modifier.height(8.dp))
    CalculoSacos("Sacos que chegaram") { chegou = it }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = lote, onValueChange = { lote = it.uppercase() },
        label = { Text("Lote da nova entrega (opcional)") }, singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
    val k = lerNumero(chegou)
    if (k != null && k > 0) {
        Text(
            "Vai ficar com: ${kg(atual + k)}",
            fontWeight = FontWeight.SemiBold, color = Cores.Verde,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
    Spacer(Modifier.height(8.dp))
    BotaoGrande("Somar ao estoque", Icons.Filled.Add, habilitado = k != null && k > 0) {
        if (k != null && vm.somar(p.id, k, lote)) {
            vm.trocar(Tela.Feito(p.id, "Entrada de ${kg(k)} — agora tem"))
        }
    }
}


private enum class ModoPallet { SAIDA, ENTRADA, INTEIRO }
