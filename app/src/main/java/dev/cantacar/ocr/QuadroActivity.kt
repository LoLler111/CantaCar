package dev.cantacar.ocr

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.util.Rational
import android.util.Size
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.cantacar.R
import dev.cantacar.ui.Brand
import dev.cantacar.ui.CantaCarTheme
import dev.cantacar.ui.Formati
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Legge i km dal quadro strumenti mentre lo si inquadra. I numeri letti diventano pulsanti e sceglie l'utente:
 * un quadro ne mostra molti. Nessuna foto: le immagini si leggono in memoria e si buttano.
 */
class QuadroActivity : ComponentActivity() {

    /** Una lettura alla volta: le immagini che arrivano intanto si saltano. */
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var quadro: Quadro
    private var motore: Motore? = null
    private var vista = Vista.MEDIA
    private var senzaMotore = false
    private var proposte by mutableStateOf<List<Int>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        quadro = Quadro(km(ULTIMA), km(STIMA))
        setContent {
            CantaCarTheme {
                PermessoFotocamera(
                    concesso = { ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED },
                    siPuoChiedere = { shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) },
                    onImpostazioni = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    },
                    onChiudi = ::finish,
                    perche = R.string.quadro_permesso_testo,
                ) {
                    Inquadra(proposte, quadro::credibile, { it.setAnalyzer(executor, ::leggi) }, ::scelto, ::finish)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.execute {
            motore?.close()
            motore = null
        }
        executor.shutdown()
    }

    private fun km(nome: String): Int? = intent.getIntExtra(nome, -1).takeIf { it >= 0 }

    private fun scelto(km: Int) {
        setResult(Activity.RESULT_OK, Intent().putExtra(KM, km))
        finish()
    }

    private fun leggi(image: ImageProxy) {
        if (isFinishing) return image.close()
        val zona = image.use { it.cornice() }.contrastata()
        // I display a segmenti li legge solo il lettore apposta, tutto il resto Tesseract.
        val nuove = quadro.aggiungi(motore()?.righe(zona, vista).orEmpty(), leggiSegmenti(zona))
        vista = vista.prossima
        runOnUiThread { proposte = nuove }
    }

    private fun motore(): Motore? {
        if (motore == null && !senzaMotore) {
            motore = try {
                Motore(this) {}
            } catch (e: IOException) {
                Log.w("Quadro", "Motore non disponibile", e)
                senzaMotore = true
                null
            }
        }
        return motore
    }

    /** I km letti e scelti, oppure `null`. */
    class Contratto : ActivityResultContract<Contratto.Auto, Int?>() {
        class Auto(val ultima: Int?, val stima: Int?)

        override fun createIntent(context: Context, input: Auto): Intent = Intent(context, QuadroActivity::class.java)
            .putExtra(ULTIMA, input.ultima ?: -1)
            .putExtra(STIMA, input.stima ?: -1)

        override fun parseResult(resultCode: Int, intent: Intent?): Int? =
            intent?.getIntExtra(KM, -1)?.takeIf { resultCode == Activity.RESULT_OK && it >= 0 }
    }

    private companion object {
        const val ULTIMA = "ultima"
        const val STIMA = "stima"
        const val KM = "km"
    }
}

/** La cornice, in parti dell'anteprima: stretta e larga come una riga di numeri, così il resto del quadro resta fuori. */
private const val MARGINE_X = 0.06f
private const val MARGINE_Y = 0.3f

/** Il pezzo dentro la cornice, dritto. La parte visibile dell'immagine la dà CameraX: è uguale all'anteprima. */
private fun ImageProxy.cornice(): Grigia {
    val piano = planes[0]
    val r = Rect(cropRect)
    val w = r.width()
    val punti = ByteArray(w * r.height())
    val buffer = piano.buffer
    for (y in 0 until r.height()) {
        buffer.position((r.top + y) * piano.rowStride + r.left * piano.pixelStride)
        buffer.get(punti, y * w, w)
    }
    val dritta = Grigia(w, r.height(), punti).ruotata(imageInfo.rotationDegrees)
    val mx = (dritta.larghezza * MARGINE_X).toInt()
    val my = (dritta.altezza * MARGINE_Y).toInt()
    return dritta.ritaglio(Zona(mx, my, dritta.larghezza - mx, dritta.altezza - my))
}

@Composable
private fun Inquadra(
    proposte: List<Int>,
    credibile: (Int) -> Boolean,
    onPronta: (ImageAnalysis) -> Unit,
    onScelto: (Int) -> Unit,
    onChiudi: () -> Unit,
) {
    var camera by remember { mutableStateOf<Camera?>(null) }
    var errore by remember { mutableStateOf(false) }
    var torcia by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(camera, torcia) { camera?.cameraControl?.enableTorch(torcia) }
    var aspetta by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(ATTESA)
        aspetta = true
    }
    val aiuto = stringResource(
        when {
            errore -> R.string.quadro_errore
            proposte.isNotEmpty() -> R.string.quadro_scegli
            aspetta -> R.string.quadro_niente
            else -> R.string.quadro_aiuto
        },
    )

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
        val coricato = maxWidth > maxHeight
        val anteprima = @Composable { modifier: Modifier ->
            Box(modifier) {
                Anteprima(onPronta, { camera = it }, { errore = true })
                IconButton(onClick = onChiudi, modifier = Modifier.padding(4.dp)) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.azione_chiudi), tint = Color.White)
                }
                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                    Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) { PulsanteTorcia(torcia) { torcia = it } }
                }
            }
        }
        val scelta = @Composable { modifier: Modifier ->
            Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(8.dp)) {
                Text(
                    aiuto,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                )
                Posti(proposte, credibile, onScelto)
            }
        }
        if (coricato) {
            Row(Modifier.fillMaxSize()) {
                anteprima(Modifier.weight(3f).fillMaxHeight())
                scelta(Modifier.weight(2f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                anteprima(Modifier.weight(1f).fillMaxWidth())
                scelta(Modifier.fillMaxWidth())
            }
        }
    }
}

/** I posti ci sono già tutti, vuoti: quando arriva un numero niente si sposta sotto il dito. */
@Composable
private fun Posti(proposte: List<Int>, credibile: (Int) -> Boolean, onScelto: (Int) -> Unit) {
    val alto = (56 * LocalDensity.current.fontScale.coerceIn(1f, 1.3f)).dp
    for (riga in (0 until Quadro.POSTI).chunked(2)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (posto in riga) {
                val km = proposte.getOrNull(posto)
                val modifier = Modifier.weight(1f).height(alto)
                when {
                    km == null -> Spacer(modifier)
                    credibile(km) -> Button({ onScelto(km) }, modifier, contentPadding = PaddingValues(8.dp)) { Numero(km) }
                    else -> FilledTonalButton({ onScelto(km) }, modifier, contentPadding = PaddingValues(8.dp)) { Numero(km) }
                }
            }
        }
    }
}

@Composable
private fun Numero(km: Int) {
    val stile = MaterialTheme.typography.titleLarge
    // Con i caratteri grandi il numero si stringe invece di andare a capo: l'anteprima deve restare grande.
    Text(Formati.km(km), style = stile, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = stile.fontSize))
}

@Composable
private fun Anteprima(onPronta: (ImageAnalysis) -> Unit, onCamera: (Camera) -> Unit, onErrore: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val giro = when (LocalView.current.display?.rotation) {
        Surface.ROTATION_90 -> Surface.ROTATION_90
        Surface.ROTATION_180 -> Surface.ROTATION_180
        Surface.ROTATION_270 -> Surface.ROTATION_270
        else -> Surface.ROTATION_0
    }
    var misura by remember { mutableStateOf(IntSize.Zero) }
    var superficie by remember { mutableStateOf<SurfaceRequest?>(null) }

    LaunchedEffect(lifecycleOwner, misura, giro) {
        if (misura.width == 0 || misura.height == 0) return@LaunchedEffect
        val provider = try {
            ProcessCameraProvider.awaitInstance(context)
        } catch (_: androidx.camera.core.InitializationException) {
            return@LaunchedEffect onErrore()
        }
        try {
            val anteprima = Preview.Builder().setTargetRotation(giro).build().apply { setSurfaceProvider { superficie = it } }
            val analisi = ImageAnalysis.Builder()
                .setTargetRotation(giro)
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build(),
                )
                .build()
            onPronta(analisi)
            // Anteprima e lettura vedono la stessa parte: ciò che è nella cornice è ciò che si legge.
            val insieme = UseCaseGroup.Builder()
                .setViewPort(ViewPort.Builder(Rational(misura.width, misura.height), giro).build())
                .addUseCase(anteprima)
                .addUseCase(analisi)
                .build()
            provider.unbindAll()
            onCamera(provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, insieme))
            awaitCancellation()
        } catch (_: IllegalArgumentException) {
            onErrore()
        } finally {
            provider.unbindAll()
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { misura = it }) {
        superficie?.let { CameraXViewfinder(surfaceRequest = it, modifier = Modifier.fillMaxSize()) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val da = Offset(size.width * MARGINE_X, size.height * MARGINE_Y)
            val quanto = androidx.compose.ui.geometry.Size(size.width - da.x * 2, size.height - da.y * 2)
            val angoli = CornerRadius(16.dp.toPx())
            drawRect(Color.Black.copy(alpha = 0.5f))
            drawRoundRect(Color.Transparent, da, quanto, angoli, blendMode = BlendMode.Clear)
            drawRoundRect(Brand.Giallo, da, quanto, angoli, style = Stroke(3.dp.toPx()))
        }
    }
}

/** Dopo un po' senza numeri si dice cosa provare. */
private const val ATTESA = 8_000L
