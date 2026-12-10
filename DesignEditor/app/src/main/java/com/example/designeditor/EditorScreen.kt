package com.example.designeditor

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MIN_SIZE = 40f

private enum class HandleType { TL, TR, BR, BL, ROTATE }

private sealed interface Drag {
    data object Pan : Drag
    data class Move(val start: Element) : Drag
    data class Handle(val type: HandleType, val start: Element) : Drag
}

// ---------- geometria (tudo em coordenadas do documento) ----------
private fun rot(v: Offset, deg: Float): Offset {
    val r = Math.toRadians(deg.toDouble())
    val c = cos(r).toFloat(); val s = sin(r).toFloat()
    return Offset(v.x * c - v.y * s, v.x * s + v.y * c)
}

private fun Element.center() = Offset(x + w / 2, y + h / 2)
private fun Element.toLocal(p: Offset) = rot(p - center(), -rotation)
private fun Element.hit(p: Offset): Boolean {
    val l = toLocal(p)
    return abs(l.x) <= w / 2 && abs(l.y) <= h / 2
}

private fun handlePositions(e: Element, rotateDist: Float): Map<HandleType, Offset> {
    fun at(lx: Float, ly: Float) = e.center() + rot(Offset(lx, ly), e.rotation)
    return mapOf(
        HandleType.TL to at(-e.w / 2, -e.h / 2),
        HandleType.TR to at(e.w / 2, -e.h / 2),
        HandleType.BR to at(e.w / 2, e.h / 2),
        HandleType.BL to at(-e.w / 2, e.h / 2),
        HandleType.ROTATE to at(0f, -e.h / 2 - rotateDist),
    )
}

/** O canto oposto fica fixo; funciona também com o elemento rodado. */
private fun resize(start: Element, type: HandleType, p: Offset): Element {
    val sx = if (type == HandleType.TR || type == HandleType.BR) 1f else -1f
    val sy = if (type == HandleType.BR || type == HandleType.BL) 1f else -1f
    val l = start.toLocal(p)
    val fx = -sx * start.w / 2
    val fy = -sy * start.h / 2
    val nw = max(MIN_SIZE, (l.x - fx) * sx)
    val nh = max(MIN_SIZE, (l.y - fy) * sy)
    val c = start.center() + rot(Offset(fx + sx * nw / 2, fy + sy * nh / 2), start.rotation)
    return start.withTransform(x = c.x - nw / 2, y = c.y - nh / 2, w = nw, h = nh)
}

/** Roda para o ponto do dedo, com "ímã" a cada 45 graus. */
private fun rotateTo(start: Element, p: Offset): Element {
    val c = start.center()
    val deg = Math.toDegrees(atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())).toFloat() + 90f
    val r = ((deg % 360f) + 360f) % 360f
    val near = (r / 45f).roundToInt() * 45f
    return start.withTransform(rotation = if (abs(r - near) < 4f) near else r)
}

/** Ímã às margens e ao centro da página. Devolve a nova posição e a linha-guia (se houver). */
private fun snapAxis(pos: Float, size: Float, page: Float, thr: Float): Pair<Float, Float?> {
    val cands = listOf(0f to 0f, (page / 2 - size / 2) to (page / 2), (page - size) to page)
    val best = cands.minByOrNull { abs(it.first - pos) } ?: return pos to null
    return if (abs(best.first - pos) <= thr) best.first to best.second else pos to null
}

// ---------- zoom (partilhado entre o canvas e os botões) ----------
private class ZoomState {
    var zoom by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)

    fun fit(design: Design) {
        if (size.width > 0 && size.height > 0) {
            val z = min(size.width / design.width.toFloat(), size.height / design.height.toFloat()) * 0.92f
            zoom = z
            offset = Offset((size.width - design.width * z) / 2, (size.height - design.height * z) / 2)
        }
    }

    fun zoomBy(factor: Float) {
        if (size.width <= 0 || size.height <= 0) return
        val nz = (zoom * factor).coerceIn(0.05f, 10f)
        val center = Offset(size.width / 2f, size.height / 2f)
        val docUnder = (center - offset) / zoom
        offset = center - docUnder * nz
        zoom = nz
    }
}

// ---------- ecrã ----------
private val SIZES = listOf(
    Triple("Quadrado 1080 × 1080", 1080, 1080),
    Triple("Post 1080 × 1350", 1080, 1350),
    Triple("Story 1080 × 1920", 1080, 1920),
    Triple("Paisagem 1920 × 1080", 1920, 1080),
)

@Composable
fun EditorScreen(vm: EditorViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<TextElement?>(null) }
    var showTemplates by remember { mutableStateOf(false) }
    var showSizes by remember { mutableStateOf(false) }
    var showAssistant by remember { mutableStateOf(false) }
    val zoomState = remember { ZoomState() }
    val assistantMessages = remember {
        mutableStateListOf(
            true to "Oi! Eu sou o assistente do Personal Editor. Funciono aqui no aparelho, sem internet e sem API. Escreva o que você quer, por exemplo: \"adiciona texto\", \"cor azul\", \"zoom mais\" ou \"ajuda\"."
        )
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.addImage(uri)
    }

    val sendAssistant: (String) -> Unit = { raw ->
        val text = raw.trim()
        if (text.isNotEmpty()) {
            assistantMessages.add(false to text)
            val reply = when (val a = Assistant.parse(text)) {
                Assistant.Action.AddText -> {
                    vm.addText()
                    "Pronto! Adicionei um texto no centro. Toque duas vezes nele para editar."
                }
                is Assistant.Action.AddTextWith -> {
                    vm.addTextWith(a.text)
                    "Pronto! Adicionei o texto \"${a.text}\"."
                }
                is Assistant.Action.AddShape -> {
                    vm.addShape(a.kind)
                    "Pronto! Adicionei uma forma."
                }
                Assistant.Action.PickImage ->
                    "Para colocar uma foto, toque no botão Imagem ali embaixo e escolha uma da galeria."
                is Assistant.Action.SetColor -> {
                    val sel = state.design.elements.firstOrNull { it.id == state.selectedId }
                    when (sel) {
                        is ShapeElement, is TextElement -> {
                            vm.edit { e ->
                                when (e) {
                                    is ShapeElement -> e.copy(color = a.color)
                                    is TextElement -> e.copy(color = a.color)
                                    else -> e
                                }
                            }
                            "Pronto! Mudei a cor do elemento para ${a.name}."
                        }
                        else -> {
                            vm.setBackground(a.color)
                            "Pronto! Mudei a cor do fundo para ${a.name}."
                        }
                    }
                }
                Assistant.Action.ZoomIn -> {
                    zoomState.zoomBy(1.25f)
                    "Zoom aumentado: ${(zoomState.zoom * 100).roundToInt()}%."
                }
                Assistant.Action.ZoomOut -> {
                    zoomState.zoomBy(0.8f)
                    "Zoom diminuído: ${(zoomState.zoom * 100).roundToInt()}%."
                }
                Assistant.Action.ZoomFit -> {
                    zoomState.fit(state.design)
                    "Ajustei o design à tela."
                }
                Assistant.Action.Undo -> { vm.undo(); "Desfeito." }
                Assistant.Action.Redo -> { vm.redo(); "Refeito." }
                Assistant.Action.Delete -> { vm.deleteSelected(); "Apaguei o elemento selecionado." }
                Assistant.Action.Center -> { vm.centerSelected(); "Centralizei o elemento selecionado." }
                Assistant.Action.Duplicate -> { vm.duplicate(); "Dupliquei o elemento selecionado." }
                Assistant.Action.BringForward -> { vm.bringForward(); "Trouxe o elemento para frente." }
                Assistant.Action.SendBackward -> { vm.sendBackward(); "Enviei o elemento para trás." }
                Assistant.Action.Export -> {
                    vm.exportPng { ok ->
                        Toast.makeText(
                            context,
                            if (ok) "PNG salvo em Imagens/DesignEditor" else "Falha ao exportar",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    "Exportando o PNG para a galeria..."
                }
                is Assistant.Action.SetPageSize -> {
                    vm.setPageSize(a.w, a.h)
                    "Tamanho alterado para ${a.name} (${a.w} × ${a.h})."
                }
                Assistant.Action.Help -> Assistant.HELP
                Assistant.Action.Unknown -> "Hmm, não entendi. Escreva \"ajuda\" para ver o que eu sei fazer."
            }
            assistantMessages.add(true to reply)
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF121212)).systemBarsPadding()) {
        // Marca do app: nome + LC gigante.
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp)) {
            Text("Personal Editor", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("LC", color = Color(0xFFFFC107), fontSize = 34.sp, fontWeight = FontWeight.Black)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { vm.undo() }, enabled = state.canUndo) { Text("↶") }
            TextButton(onClick = { vm.redo() }, enabled = state.canRedo) { Text("↷") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { showAssistant = !showAssistant }) { Text("Assistente") }
            TextButton(onClick = { showTemplates = true }) { Text("Modelos") }
            TextButton(onClick = { showSizes = true }) { Text("Tamanho") }
            Button(onClick = {
                vm.exportPng { ok ->
                    Toast.makeText(
                        context,
                        if (ok) "PNG salvo em Imagens/DesignEditor" else "Falha ao exportar",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }) { Text("Exportar") }
        }
        // Controles de zoom visíveis.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Zoom", color = Color(0xFFBBBBBB), fontSize = 12.sp)
            TextButton(onClick = { zoomState.zoomBy(0.8f) }) { Text("−", color = Color.White) }
            Text("${(zoomState.zoom * 100).roundToInt()}%", color = Color.White, fontSize = 13.sp)
            TextButton(onClick = { zoomState.zoomBy(1.25f) }) { Text("+", color = Color.White) }
            TextButton(onClick = { zoomState.fit(state.design) }) { Text("Ajustar à tela") }
        }

        DesignCanvas(
            state, vm, zoomState, onEditText = { editing = it },
            modifier = Modifier.weight(1f).fillMaxWidth().background(Color(0xFF2B2B2B)),
        )

        if (showAssistant) AssistantPanel(assistantMessages, sendAssistant)

        BottomPanel(state, vm, onPickImage = { picker.launch("image/*") }, onEditText = { editing = it })
    }

    editing?.let { t ->
        var text by remember(t.id) { mutableStateOf(t.text) }
        AlertDialog(
            onDismissRequest = { editing = null },
            confirmButton = { TextButton(onClick = { vm.updateText(t.id, text); editing = null }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } },
            text = { TextField(value = text, onValueChange = { text = it }) },
        )
    }

    if (showTemplates) {
        AlertDialog(
            onDismissRequest = { showTemplates = false },
            confirmButton = { TextButton(onClick = { showTemplates = false }) { Text("Fechar") } },
            title = { Text("Modelos") },
            text = {
                Column {
                    Templates.all.forEach { (name, build) ->
                        TextButton(onClick = { vm.applyTemplate(build()); showTemplates = false }) { Text(name) }
                    }
                }
            },
        )
    }

    if (showSizes) {
        AlertDialog(
            onDismissRequest = { showSizes = false },
            confirmButton = { TextButton(onClick = { showSizes = false }) { Text("Fechar") } },
            title = { Text("Tamanho da página") },
            text = {
                Column {
                    SIZES.forEach { (name, w, h) ->
                        TextButton(onClick = { vm.setPageSize(w, h); showSizes = false }) { Text(name) }
                    }
                }
            },
        )
    }
}

// ---------- painel de baixo ----------
@Composable
private fun BottomPanel(state: EditorState, vm: EditorViewModel, onPickImage: () -> Unit, onEditText: (TextElement) -> Unit) {
    val sel = state.design.elements.firstOrNull { it.id == state.selectedId }
    Surface(color = Color(0xFF1E1E1E), contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (sel == null) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    FilledTonalButton(onClick = { vm.addShape(ShapeKind.RECT) }) { Text("Retângulo") }
                    Spacer(Modifier.size(6.dp))
                    FilledTonalButton(onClick = { vm.addShape(ShapeKind.ELLIPSE) }) { Text("Círculo") }
                    Spacer(Modifier.size(6.dp))
                    FilledTonalButton(onClick = { vm.addShape(ShapeKind.TRIANGLE) }) { Text("Triângulo") }
                    Spacer(Modifier.size(6.dp))
                    FilledTonalButton(onClick = { vm.addText() }) { Text("Texto") }
                    Spacer(Modifier.size(6.dp))
                    FilledTonalButton(onClick = onPickImage) { Text("Imagem") }
                }
                Label("Cor do fundo")
                ColorRow(state.design.background) { c -> vm.setBackground(c) }
            } else {
                PropertiesPanel(sel, vm, onEditText)
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = Color(0xFFBBBBBB), fontSize = 12.sp)
}

@Composable
private fun ColorRow(selected: Long?, onPick: (Long) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PALETTE.forEach { c ->
            val on = c == selected
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                    .border(if (on) 3.dp else 1.dp, if (on) Color(0xFF2979FF) else Color.Gray, CircleShape)
                    .clickable { onPick(c) }
            )
        }
    }
}

@Composable
private fun LiveSlider(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>,
    vm: EditorViewModel, apply: (Element, Float) -> Element,
) {
    Label(label)
    Slider(
        value = value.coerceIn(range.start, range.endInclusive),
        valueRange = range,
        onValueChange = { v -> vm.beginGesture(); vm.liveEdit { e -> apply(e, v) } },
        onValueChangeFinished = { vm.endGesture() },
    )
}

@Composable
private fun ToggleBtn(label: String, on: Boolean, onClick: () -> Unit) {
    if (on) FilledTonalButton(onClick = onClick) { Text(label) }
    else TextButton(onClick = onClick) { Text(label) }
}

@Composable
private fun PropertiesPanel(sel: Element, vm: EditorViewModel, onEditText: (TextElement) -> Unit) {
    val color: Long? = when (sel) {
        is ShapeElement -> sel.color
        is TextElement -> sel.color
        else -> null
    }
    if (color != null) {
        Label("Cor")
        ColorRow(color) { c ->
            vm.edit { e ->
                when (e) {
                    is ShapeElement -> e.copy(color = c)
                    is TextElement -> e.copy(color = c)
                    else -> e
                }
            }
        }
    }

    LiveSlider("Opacidade", sel.opacity, 0.05f..1f, vm) { e, v -> e.withOpacity(v) }

    if (sel is ShapeElement && sel.kind == ShapeKind.RECT) {
        LiveSlider("Cantos arredondados", sel.corner, 0f..300f, vm) { e, v ->
            if (e is ShapeElement) e.copy(corner = v) else e
        }
    }

    if (sel is TextElement) {
        LiveSlider("Tamanho do texto", sel.fontSize, 12f..400f, vm) { e, v ->
            if (e is TextElement) e.copy(fontSize = v) else e
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            ToggleBtn("N", sel.bold) { vm.edit { e -> if (e is TextElement) e.copy(bold = !e.bold) else e } }
            ToggleBtn("I", sel.italic) { vm.edit { e -> if (e is TextElement) e.copy(italic = !e.italic) else e } }
            ToggleBtn("Esq", sel.align == 0) { vm.edit { e -> if (e is TextElement) e.copy(align = 0) else e } }
            ToggleBtn("Centro", sel.align == 1) { vm.edit { e -> if (e is TextElement) e.copy(align = 1) else e } }
            ToggleBtn("Dir", sel.align == 2) { vm.edit { e -> if (e is TextElement) e.copy(align = 2) else e } }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            ToggleBtn("Sans", sel.family == "sans") { vm.edit { e -> if (e is TextElement) e.copy(family = "sans") else e } }
            ToggleBtn("Serif", sel.family == "serif") { vm.edit { e -> if (e is TextElement) e.copy(family = "serif") else e } }
            ToggleBtn("Mono", sel.family == "mono") { vm.edit { e -> if (e is TextElement) e.copy(family = "mono") else e } }
            TextButton(onClick = { onEditText(sel) }) { Text("Editar texto") }
        }
    }

    Row(Modifier.horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { vm.bringForward() }) { Text("Para frente") }
        TextButton(onClick = { vm.sendBackward() }) { Text("Para trás") }
        TextButton(onClick = { vm.duplicate() }) { Text("Duplicar") }
        TextButton(onClick = { vm.centerSelected() }) { Text("Centralizar") }
        TextButton(onClick = { vm.deleteSelected() }) { Text("Apagar", color = Color(0xFFFF6B6B)) }
        TextButton(onClick = { vm.select(null) }) { Text("Concluir") }
    }
}

// ---------- assistente local ----------
@Composable
private fun AssistantPanel(messages: List<Pair<Boolean, String>>, onSend: (String) -> Unit) {
    var input by remember { mutableStateOf("") }
    Surface(color = Color(0xFF1E1E1E), contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().height(240.dp).padding(8.dp)) {
            Text("Assistente local — funciona sem internet, sem API", color = Color(0xFFBBBBBB), fontSize = 12.sp)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                messages.forEach { (fromBot, text) ->
                    Text(
                        if (fromBot) "LC: $text" else "Você: $text",
                        color = if (fromBot) Color(0xFFFFC107) else Color.White,
                        fontSize = 13.sp,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("Ex.: adiciona texto, cor azul, zoom mais") },
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    if (input.isNotBlank()) { onSend(input); input = "" }
                }) { Text("Enviar") }
            }
        }
    }
}

// ---------- canvas ----------
@Composable
private fun DesignCanvas(
    state: EditorState,
    vm: EditorViewModel,
    zoomState: ZoomState,
    onEditText: (TextElement) -> Unit,
    modifier: Modifier,
) {
    val design = state.design
    val images = remember { mutableStateMapOf<String, Bitmap>() }
    var guides by remember { mutableStateOf(listOf<Pair<Boolean, Float>>()) }  // (vertical?, coordenada)
    val latest by rememberUpdatedState(state)

    fun toDoc(p: Offset) = (p - zoomState.offset) / zoomState.zoom

    // Ajusta a página ao ecrã quando o tamanho é conhecido ou muda.
    LaunchedEffect(zoomState.size, design.width, design.height) {
        zoomState.fit(design)
    }

    // Carrega imagens em segundo plano.
    LaunchedEffect(design.elements) {
        design.elements.filterIsInstance<ImageElement>().map { it.path }
            .filter { it !in images }
            .forEach { p ->
                withContext(Dispatchers.IO) { decodeScaled(p) }?.let { images[p] = it }
            }
    }

    Canvas(
        modifier
            .onSizeChanged { zoomState.size = it }
            // Toque simples = selecionar; duplo toque num texto = editar.
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { pos ->
                        val p = toDoc(pos)
                        vm.select(latest.design.elements.lastOrNull { it.hit(p) }?.id)
                    },
                    onDoubleTap = { pos ->
                        val p = toDoc(pos)
                        (latest.design.elements.lastOrNull { it.hit(p) } as? TextElement)?.let(onEditText)
                    },
                )
            }
            // Arrastar / alças / pinça.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startDoc = toDoc(down.position)
                    val cur = latest
                    val selected = cur.design.elements.firstOrNull { it.id == cur.selectedId }
                    val hitR = 22.dp.toPx() / zoomState.zoom
                    val rotDist = 28.dp.toPx() / zoomState.zoom
                    val snapThr = 8.dp.toPx() / zoomState.zoom
                    val handle = selected?.let { s ->
                        handlePositions(s, rotDist).entries
                            .firstOrNull { (it.value - startDoc).getDistance() <= hitR }?.key
                    }
                    val drag: Drag = when {
                        selected != null && handle != null -> Drag.Handle(handle, selected)
                        selected != null && selected.hit(startDoc) -> Drag.Move(selected)
                        else -> Drag.Pan
                    }

                    var total = Offset.Zero
                    var active = false
                    var begun = false
                    var multi = false
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            multi = true
                            val factor = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            val newZoom = (zoomState.zoom * factor).coerceIn(0.05f, 10f)
                            val docUnder = (centroid - zoomState.offset) / zoomState.zoom
                            zoomState.offset = centroid + pan - docUnder * newZoom
                            zoomState.zoom = newZoom
                            event.changes.forEach { it.consume() }
                        } else if (pressed.size == 1 && !multi) {
                            val c = pressed.first()
                            val delta = c.positionChange()
                            total += delta
                            if (!active && total.getDistance() > viewConfiguration.touchSlop) {
                                active = true
                                if (drag !is Drag.Pan) { vm.beginGesture(); begun = true }
                            }
                            if (active) {
                                val p = toDoc(c.position)
                                when (drag) {
                                    Drag.Pan -> zoomState.offset += delta
                                    is Drag.Move -> {
                                        val (sx, gx) = snapAxis(
                                            drag.start.x + total.x / zoomState.zoom, drag.start.w,
                                            cur.design.width.toFloat(), snapThr,
                                        )
                                        val (sy, gy) = snapAxis(
                                            drag.start.y + total.y / zoomState.zoom, drag.start.h,
                                            cur.design.height.toFloat(), snapThr,
                                        )
                                        guides = listOfNotNull(
                                            gx?.let { true to it },
                                            gy?.let { false to it },
                                        )
                                        vm.liveUpdate(drag.start.withTransform(x = sx, y = sy))
                                    }
                                    is Drag.Handle -> vm.liveUpdate(
                                        if (drag.type == HandleType.ROTATE) rotateTo(drag.start, p)
                                        else resize(drag.start, drag.type, p)
                                    )
                                }
                                c.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    guides = emptyList()
                    if (begun) vm.endGesture()
                }
            }
    ) {
        val selected = design.elements.firstOrNull { it.id == state.selectedId }

        // Página e elementos: o mesmo desenhador que exporta o PNG.
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.save()
            nc.translate(zoomState.offset.x, zoomState.offset.y)
            nc.scale(zoomState.zoom, zoomState.zoom)
            Renderer.draw(nc, design) { images[it] }
            nc.restore()
        }

        // Seleção, alças e guias (tamanho constante no ecrã).
        withTransform({
            translate(zoomState.offset.x, zoomState.offset.y)
            scale(zoomState.zoom, zoomState.zoom, Offset.Zero)
        }) {
            val stroke = 2.dp.toPx() / zoomState.zoom
            guides.forEach { (vertical, pos) ->
                if (vertical) drawLine(Color(0xFFFF4081), Offset(pos, 0f), Offset(pos, design.height.toFloat()), stroke)
                else drawLine(Color(0xFFFF4081), Offset(0f, pos), Offset(design.width.toFloat(), pos), stroke)
            }
            selected?.let { s ->
                val rotDist = 28.dp.toPx() / zoomState.zoom
                val blue = Color(0xFF2979FF)
                rotate(s.rotation, pivot = s.center()) {
                    drawRect(blue, Offset(s.x, s.y), Size(s.w, s.h), style = Stroke(stroke))
                    drawLine(blue, Offset(s.x + s.w / 2, s.y), Offset(s.x + s.w / 2, s.y - rotDist), stroke)
                }
                val r = 8.dp.toPx() / zoomState.zoom
                handlePositions(s, rotDist).values.forEach { p ->
                    drawCircle(Color.White, r, p)
                    drawCircle(blue, r, p, style = Stroke(stroke))
                }
            }
        }
    }
}
