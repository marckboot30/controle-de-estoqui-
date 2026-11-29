package com.marck.estoque

import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Câmera que lê QR code. Chama [aoLer] uma vez por leitura.
 * Se [aoLer] devolver false (código que não é do app), volta a ler depois de 1,5 s.
 */
@OptIn(ExperimentalGetImage::class)
@Composable
fun LeitorCamera(lanterna: Boolean, modifier: Modifier = Modifier, aoLer: (String) -> Boolean) {
    val ctx = LocalContext.current
    val dono = LocalLifecycleOwner.current
    val aoLerAtual by rememberUpdatedState(aoLer)
    val previewView = remember { PreviewView(ctx) }
    var camera by remember { mutableStateOf<Camera?>(null) }

    DisposableEffect(dono) {
        val executor = Executors.newSingleThreadExecutor()
        val jaLeu = AtomicBoolean(false)
        val principal = Handler(Looper.getMainLooper())
        val leitor = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        )
        val futuro = ProcessCameraProvider.getInstance(ctx)
        futuro.addListener({
            val provedor = futuro.get()
            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(previewView.surfaceProvider)
            val analise = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analise.setAnalyzer(executor) { quadro ->
                val img = quadro.image
                if (img == null || jaLeu.get()) {
                    quadro.close()
                    return@setAnalyzer
                }
                val entrada = InputImage.fromMediaImage(img, quadro.imageInfo.rotationDegrees)
                leitor.process(entrada)
                    .addOnSuccessListener { codigos ->
                        val valor = codigos.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                        if (valor != null && jaLeu.compareAndSet(false, true)) {
                            principal.post {
                                val ok = aoLerAtual(valor)
                                if (!ok) principal.postDelayed({ jaLeu.set(false) }, 1500)
                            }
                        }
                    }
                    .addOnCompleteListener { quadro.close() }
            }
            try {
                provedor.unbindAll()
                camera = provedor.bindToLifecycle(dono, CameraSelector.DEFAULT_BACK_CAMERA, preview, analise)
            } catch (_: Exception) {
            }
        }, ContextCompat.getMainExecutor(ctx))

        onDispose {
            try {
                futuro.get().unbindAll()
            } catch (_: Exception) {
            }
            principal.removeCallbacksAndMessages(null)
            leitor.close()
            executor.shutdown()
        }
    }

    LaunchedEffect(lanterna, camera) {
        camera?.let { if (it.cameraInfo.hasFlashUnit()) it.cameraControl.enableTorch(lanterna) }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

/** Lê o QR code de uma imagem da galeria (ex.: foto da etiqueta que chegou pelo WhatsApp). */
fun lerQrDeImagem(ctx: android.content.Context, uri: android.net.Uri, resultado: (String?) -> Unit) {
    val entrada = try {
        InputImage.fromFilePath(ctx, uri)
    } catch (e: Exception) {
        resultado(null); return
    }
    val leitor = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
    )
    leitor.process(entrada)
        .addOnSuccessListener { codigos -> resultado(codigos.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue) }
        .addOnFailureListener { resultado(null) }
        .addOnCompleteListener { leitor.close() }
}

/** Lê o texto de uma foto (etiqueta do produto). Devolve as linhas, ou null se falhar. */
fun lerTextoDeImagem(ctx: android.content.Context, uri: android.net.Uri, resultado: (List<String>?) -> Unit) {
    val entrada = try {
        InputImage.fromFilePath(ctx, uri)
    } catch (e: Exception) {
        resultado(null); return
    }
    val leitor = com.google.mlkit.vision.text.TextRecognition.getClient(
        com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
    )
    leitor.process(entrada)
        .addOnSuccessListener { texto ->
            val linhas = texto.textBlocks.flatMap { b -> b.lines.map { it.text.trim() } }
                .filter { it.length >= 2 }
                .distinct()
            resultado(linhas)
        }
        .addOnFailureListener { resultado(null) }
        .addOnCompleteListener { leitor.close() }
}
