package app.rollbook.rollpack

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rollbook.AppContainer
import app.rollbook.core.export.ExifToolArgs
import app.rollbook.core.export.RollPack
import app.rollbook.core.export.RollPackCsv
import app.rollbook.core.export.RollPackJson
import app.rollbook.core.model.RollStatus
import app.rollbook.core.model.isBlank
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RollPackUi(val pack: RollPack?, val folder: String?, val message: String?)

class RollPackViewModel(private val container: AppContainer, private val rollId: Long) : ViewModel() {
    private val pack = MutableStateFlow<RollPack?>(null)
    private val message = MutableStateFlow<String?>(null)

    val ui: StateFlow<RollPackUi> = combine(pack, container.settings.exportFolder, message) { p, f, m -> RollPackUi(p, f, m) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RollPackUi(null, null, null))

    init {
        viewModelScope.launch { pack.value = container.rolls.rollPack(rollId) }
    }

    fun setFolder(uri: Uri) = viewModelScope.launch { container.settings.setExportFolder(uri.toString()) }

    /** Writes the three files into the chosen folder, replacing earlier versions of the same roll's files. */
    fun save(context: Context) = viewModelScope.launch {
        val folder = container.settings.exportFolder.first() ?: return@launch
        // Read fresh, so frames logged since the screen opened are included.
        val p = container.rolls.rollPack(rollId) ?: return@launch
        pack.value = p
        val files = listOf(
            Triple("${p.paddedNumber}.csv", "text/csv", RollPackCsv.write(p)),
            Triple("${p.paddedNumber}.json", "application/json", RollPackJson.write(p)),
            Triple("${p.paddedNumber}.exiftool.args", "text/plain", ExifToolArgs.write(p)),
        )
        message.value = try {
            withContext(Dispatchers.IO) {
                files.forEach { (name, mime, text) -> writeText(context.contentResolver, Uri.parse(folder), name, mime, text) }
            }
            "Saved ${files.joinToString(", ") { it.first }}."
        } catch (e: Exception) {
            "Couldn't save: ${e.message ?: e.javaClass.simpleName}. Pick the folder again."
        }
    }

    companion object {
        fun factory(c: AppContainer, rollId: Long) = viewModelFactory { initializer { RollPackViewModel(c, rollId) } }
    }
}

/** Creates or overwrites [name] in the tree [treeUri]. Overwriting keeps the name stable ("047.csv", not "047 (1).csv"). */
private fun writeText(resolver: ContentResolver, treeUri: Uri, name: String, mime: String, text: String) {
    val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
    var existing: Uri? = null
    resolver.query(
        children,
        arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null, null, null,
    )?.use { c ->
        while (c.moveToNext()) {
            if (c.getString(1) == name) {
                existing = DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(0))
                break
            }
        }
    }
    val target = existing ?: DocumentsContract.createDocument(resolver, parent, mime, name)
        ?: error("the folder refused a new file")
    resolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        ?: error("couldn't open $name")
}

@Composable
fun RollPackScreen(container: AppContainer, rollId: Long, onBack: () -> Unit) {
    val vm: RollPackViewModel = viewModel(key = "rollpack-$rollId", factory = RollPackViewModel.factory(container, rollId))
    val ui by vm.ui.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    val context = LocalContext.current

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            vm.setFolder(uri)
            vm.save(context)
        }
    }

    val pack = ui.pack ?: return Box(Modifier.fillMaxSize())
    val logged = pack.frames.count { !it.isBlank() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("\u2039 ROLL ${pack.roll.number}", style = Engraving.label, color = p.scale, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 8.dp))
        Text("Roll pack", style = Engraving.big, color = p.engraving, modifier = Modifier.padding(top = 8.dp))
        Text(
            "${pack.stock.name} \u00B7 ${pack.roll.framesTotal} frames \u00B7 $logged logged",
            style = Engraving.scale, color = p.scale,
        )

        Step(1, "SCAN INTO THIS FOLDER")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(pack.folderName, style = Engraving.value.copy(fontSize = 18.sp), color = p.edgePrint, modifier = Modifier.weight(1f))
            Text(
                "COPY", style = Engraving.label, color = p.engraving,
                modifier = Modifier.clickable {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("Scan folder", pack.folderName))
                }.padding(8.dp),
            )
        }
        Text("Strips in order, slate first. File names can stay as the scanner saves them.", style = Engraving.note.copy(fontSize = 15.sp), color = p.scale)

        Step(2, "SAVE THE ROLL PACK")
        listOf("${pack.paddedNumber}.exiftool.args", "${pack.paddedNumber}.csv", "${pack.paddedNumber}.json").forEach {
            Text(it, style = Engraving.scale, color = p.engraving, modifier = Modifier.padding(vertical = 2.dp))
        }
        Box(
            Modifier
                .padding(top = 12.dp)
                .fillMaxWidth()
                .border(BorderStroke(1.dp, p.engraving), RoundedCornerShape(4.dp))
                .clickable { if (ui.folder == null) pick.launch(null) else vm.save(context) }
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (ui.folder == null) "SAVE TO FOLDER\u2026" else "SAVE AGAIN", style = Engraving.label, color = p.engraving)
        }
        if (ui.folder != null) {
            Text(
                "Change folder", style = Engraving.label, color = p.scale,
                modifier = Modifier.clickable { pick.launch(null) }.padding(vertical = 10.dp),
            )
        }
        ui.message?.let { Text(it, style = Engraving.scale, color = p.edgePrint, modifier = Modifier.padding(top = 4.dp)) }

        Step(3, "ON THE COMPUTER")
        Text(
            "Run ExifTool with the args file against the scans, frame by frame, then import the folder into darktable. " +
                "The matching script that pairs scans with frames comes in v1.",
            style = Engraving.scale, color = p.engraving,
        )
        Text("It arrives tagged:", style = Engraving.scale, color = p.scale, modifier = Modifier.padding(top = 10.dp))
        pack.keywords().forEach { Text(it, style = Engraving.value, color = p.engraving, modifier = Modifier.padding(top = 2.dp)) }

        StatusLine(pack.roll.status)
    }
}

@Composable
private fun Step(n: Int, title: String) {
    val p = LocalPalette.current
    Row(Modifier.padding(top = 28.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(n.toString(), style = Engraving.edgePrint.copy(fontSize = 16.sp), color = p.edgePrint, modifier = Modifier.width(24.dp))
        Text(title, style = Engraving.label, color = p.scale)
    }
}

@Composable
private fun StatusLine(status: RollStatus) {
    val p = LocalPalette.current
    val steps = listOf("IN CAMERA" to RollStatus.LOADED, "AT LAB" to RollStatus.AT_LAB, "SCANNED" to RollStatus.SCANNED)
    val reached = when (status) {
        RollStatus.LOADED -> 0
        RollStatus.FINISHED, RollStatus.AT_LAB -> 1
        RollStatus.SCANNED -> 2
    }
    Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        steps.forEachIndexed { i, (label, _) ->
            Text(label, style = Engraving.label, color = if (i <= reached) p.engraving else p.rule)
        }
    }
    Spacer(Modifier.padding(bottom = 24.dp))
}
