package dev.cantacar.ocr

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.cantacar.R
import dev.cantacar.app
import dev.cantacar.ui.Brand
import dev.cantacar.ui.CantaCarTheme
import dev.cantacar.ui.PulsanteGrande
import dev.cantacar.ui.Schermata
import dev.cantacar.ui.Testata
import kotlinx.coroutines.awaitCancellation
import java.util.concurrent.Executors

/**
 * Fotografa un documento con la fotocamera dell'app: quella del telefono salverebbe la foto nella galleria.
 * Lo scatto resta in memoria, in `CantaCarApp.scatto`.
 */
class ScattoActivity : ComponentActivity() {

    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.argb(0x80, 0, 0, 0)),
        )
        super.onCreate(savedInstanceState)
        val cosa = Soggetto.entries.firstOrNull { it.name == intent.getStringExtra(SOGGETTO) } ?: Soggetto.LIBRETTO
        setContent {
            CantaCarTheme {
                PermessoFotocamera(
                    concesso = { ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED },
                    siPuoChiedere = { shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) },
                    onImpostazioni = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    },
                    onChiudi = ::finish,
                    perche = cosa.permesso,
                ) {
                    Fotocamera(cosa.aiuto, onScatta = ::scatta, onChiudi = ::finish)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }

    private fun scatta(capture: ImageCapture, onFallito: () -> Unit) {
        capture.takePicture(
            executor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val scatto = image.use {
                        val buffer = it.planes[0].buffer
                        Foto.Scatto(ByteArray(buffer.remaining()).also(buffer::get), it.imageInfo.rotationDegrees)
                    }
                    runOnUiThread {
                        if (isFinishing) return@runOnUiThread
                        app.scatto = scatto
                        setResult(Activity.RESULT_OK)
                        finish()
                    }
                }

                override fun onError(exception: ImageCaptureException) = runOnUiThread(onFallito)
            },
        )
    }

    /** Cosa si fotografa: cambiano solo i consigli. */
    enum class Soggetto(@param:StringRes val aiuto: Int, @param:StringRes val permesso: Int) {
        LIBRETTO(R.string.scatto_aiuto, R.string.scatto_permesso_testo),
        FATTURA(R.string.scatto_aiuto_fattura, R.string.scatto_permesso_fattura),
    }

    /** `true` se c'è una foto da leggere in `CantaCarApp.scatto`. */
    class Contratto : ActivityResultContract<Soggetto, Boolean>() {
        override fun createIntent(context: Context, input: Soggetto) = Intent(context, ScattoActivity::class.java).putExtra(SOGGETTO, input.name)
        override fun parseResult(resultCode: Int, intent: Intent?) = resultCode == Activity.RESULT_OK
    }

    private companion object {
        const val SOGGETTO = "soggetto"
    }
}

/** Mostra [contenuto] solo con il permesso; se manca lo chiede e spiega [perche] serve. */
@Composable
internal fun PermessoFotocamera(
    concesso: () -> Boolean,
    siPuoChiedere: () -> Boolean,
    onImpostazioni: () -> Unit,
    onChiudi: () -> Unit,
    @StringRes perche: Int,
    contenuto: @Composable () -> Unit,
) {
    var ok by remember { mutableStateOf(concesso()) }
    var chiesto by rememberSaveable { mutableStateOf(false) }
    // Dopo un rifiuto definitivo Android non mostra più la richiesta: si va alle impostazioni.
    var bloccato by rememberSaveable { mutableStateOf(false) }
    val richiesta = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        ok = it
        bloccato = !it && !siPuoChiedere()
    }
    LaunchedEffect(Unit) {
        if (!ok && !chiesto) {
            chiesto = true
            richiesta.launch(Manifest.permission.CAMERA)
        }
    }
    // Il permesso si può dare dalle impostazioni mentre l'app è in pausa.
    LifecycleResumeEffect(Unit) {
        ok = concesso()
        onPauseOrDispose { }
    }
    if (ok) {
        contenuto()
    } else if (chiesto) {
        Schermata(testata = { Testata(stringResource(R.string.scatto_permesso_titolo), onIndietro = onChiudi, chiudi = true) }) {
            item { Text(stringResource(perche), style = MaterialTheme.typography.bodyLarge) }
            item {
                PulsanteGrande(
                    stringResource(if (bloccato) R.string.scatto_permesso_impostazioni else R.string.scatto_permesso_consenti),
                    onClick = { if (bloccato) onImpostazioni() else richiesta.launch(Manifest.permission.CAMERA) },
                )
            }
        }
    }
}

@Composable
private fun Fotocamera(@StringRes aiuto: Int, onScatta: (ImageCapture, onFallito: () -> Unit) -> Unit, onChiudi: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var superficie by remember { mutableStateOf<SurfaceRequest?>(null) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var errore by remember { mutableStateOf(false) }
    var scattando by remember { mutableStateOf(false) }
    var nonRiuscita by remember { mutableStateOf(false) }
    var torcia by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(lifecycleOwner) {
        val provider = try {
            ProcessCameraProvider.awaitInstance(context)
        } catch (_: androidx.camera.core.InitializationException) {
            errore = true
            return@LaunchedEffect
        }
        try {
            val anteprima = Preview.Builder().build().apply { setSurfaceProvider { superficie = it } }
            // I caratteri dei documenti sono piccoli: serve una foto grande e nitida, non veloce.
            val scatto = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(android.util.Size(4080, 3072), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                        )
                        .build(),
                )
                .build()
            provider.unbindAll()
            camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, anteprima, scatto)
            capture = scatto
            awaitCancellation()
        } catch (_: IllegalArgumentException) {
            errore = true
        } finally {
            provider.unbindAll()
        }
    }
    LaunchedEffect(camera, torcia) { camera?.cameraControl?.enableTorch(torcia) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        superficie?.let { CameraXViewfinder(surfaceRequest = it, modifier = Modifier.fillMaxSize()) }
        Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).systemBarsPadding().padding(8.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onChiudi) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.azione_chiudi), tint = Color.White)
                }
                Text(
                    stringResource(if (errore) R.string.scatto_errore else if (nonRiuscita) R.string.scatto_non_riuscito else aiuto),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                    PulsanteTorcia(torcia) { torcia = it }
                }
            }
        }
        val etichetta = stringResource(R.string.scatto_scatta)
        Surface(
            onClick = {
                val c = capture ?: return@Surface
                scattando = true
                nonRiuscita = false
                onScatta(c) {
                    scattando = false
                    nonRiuscita = true
                }
            },
            enabled = capture != null && !scattando,
            shape = CircleShape,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(bottom = 24.dp)
                .size(76.dp)
                .border(5.dp, Brand.Corallo, CircleShape)
                .semantics { contentDescription = etichetta },
        ) {
            if (scattando) {
                Box(contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Brand.Blu, modifier = Modifier.size(32.dp)) }
            }
        }
    }
}

@Composable
internal fun PulsanteTorcia(accesa: Boolean, onCambia: (Boolean) -> Unit) {
    IconButton(onClick = { onCambia(!accesa) }, modifier = if (accesa) Modifier.clip(CircleShape).background(Brand.Giallo) else Modifier) {
        Icon(
            painterResource(if (accesa) R.drawable.ic_flash_off else R.drawable.ic_flash_on),
            stringResource(if (accesa) R.string.scatto_torcia_spegni else R.string.scatto_torcia_accendi),
            tint = if (accesa) Color.Black else Color.White,
        )
    }
}
