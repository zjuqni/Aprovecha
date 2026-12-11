package com.aprovecha.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.aprovecha.app.camera.readPackagingText
import com.aprovecha.app.domain.PackageSize
import com.aprovecha.app.domain.PackagingFields
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PackagingScreen(vm: KitchenViewModel, draft: FoodDraft, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var tempName by rememberSaveable { mutableStateOf<String?>(null) }
    var uriText by rememberSaveable { mutableStateOf<String?>(null) }
    var fields by remember { mutableStateOf<PackagingFields?>(null) }
    var name by rememberSaveable { mutableStateOf(draft.name) }
    var chosenSize by rememberSaveable { mutableIntStateOf(-1) }
    var savePhoto by rememberSaveable { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val takePicture = rememberLauncherForActivityResult(remember {
        object : ActivityResultContracts.TakePicture() {
            override fun createIntent(context: Context, input: Uri): Intent =
                super.createIntent(context, input).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }) { success ->
        pendingPhoto?.let { name ->
            if (success) {
                tempName?.let { File(context.cacheDir, "packaging/$it").delete() }
                tempName = name
                uriText = cameraTempUri(context, name).toString()
            } else File(context.cacheDir, "packaging/$name").delete()
        }
        pendingPhoto = null
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        it?.let { uri ->
            tempName?.let { name -> File(context.cacheDir, "packaging/$name").delete() }
            tempName = null
            uriText = uri.toString()
        }
    }
    val photo = uriText?.let(Uri::parse)
    LaunchedEffect(uriText) {
        if (photo == null) return@LaunchedEffect
        loading = true
        error = null
        chosenSize = -1
        val lines = readPackagingText(context, photo)
        fields = lines?.let(vm::readPackaging)
        error = if (lines == null) "No se pudo leer la imagen. Puedes escribir el nombre o elegir otra foto." else null
        loading = false
    }

    fun exit() {
        listOfNotNull(tempName, pendingPhoto).forEach { File(context.cacheDir, "packaging/$it").delete() }
        close()
    }

    BackHandler(!saving) { exit() }
    Page {
        Title("Leer envase")
        if (draft.barcode.isNotBlank()) {
            Text("Código: ${draft.barcode}", style = MaterialTheme.typography.labelLarge)
        }
        Text("Fotografía el frente del envase para proponer un nombre y su contenido.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton({
                try {
                    val folder = File(context.cacheDir, "packaging").apply { mkdirs() }
                    val next = File.createTempFile("label-", ".jpg", folder)
                    pendingPhoto?.let { File(folder, it).delete() }
                    pendingPhoto = next.name
                    takePicture.launch(cameraTempUri(context, next.name))
                } catch (_: android.content.ActivityNotFoundException) {
                    error = "Abre una foto desde la galería."
                } catch (_: java.io.IOException) {
                    error = "No se pudo preparar la cámara."
                } catch (_: SecurityException) {
                    error = "La cámara no está disponible. Elige una foto de la galería."
                }
            }, enabled = !loading && !saving, modifier = Modifier.heightIn(min = 48.dp)) { Text("Fotografiar envase") }
            OutlinedButton({
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, enabled = !loading && !saving, modifier = Modifier.heightIn(min = 48.dp)) { Text("Elegir foto") }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (photo != null) {
            ProductPhoto(photo.toString(), null, Modifier.size(96.dp))
            fields?.names.orEmpty().takeIf { it.isNotEmpty() }?.let { options ->
                Section("Nombres leídos")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.forEach { label ->
                        FilterChip(name == label, { name = label }, label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp))
                    }
                }
            }
        }
        FoodField("Nombre del producto", name) { name = it.take(120) }
        val amounts = fields?.sizes.orEmpty()
        if (amounts.isNotEmpty()) {
            Section("Contenido leído")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                amounts.forEachIndexed { index, option ->
                    FilterChip(chosenSize == index, { chosenSize = if (chosenSize == index) -1 else index },
                        label = { Text(option.label()) }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
        if (photo != null) {
            val toggle = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(savePhoto, enabled = !saving, role = Role.Switch) { savePhoto = it }
            Row(toggle, horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Switch(savePhoto, onCheckedChange = null, enabled = !saving)
                Text("Guardar esta foto con el producto")
            }
        }
        Primary(if (saving) "Preparando…" else "Usar datos", name.isNotBlank() && !loading && !saving) {
            val amount: PackageSize? = amounts.getOrNull(chosenSize)
            scope.launch {
                saving = true
                val saved = if (savePhoto && photo != null) storeProductPhoto(context, photo) else null
                saving = false
                if (savePhoto && photo != null && saved == null) {
                    error = "No se pudo copiar la foto. Puedes elegir otra o desactivar la opción de guardarla."
                } else {
                    vm.applyPackaging(draft.token, name, amount, saved)
                    exit()
                }
            }
        }
    }
}

private fun cameraTempUri(context: Context, filename: String): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.packaging", File(context.cacheDir, "packaging/$filename"))
