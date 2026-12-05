package ch.fidcard.app

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = CardStore(this)
        setContent {
            FidCardTheme {
                FidCardApp(store)
            }
        }
    }
}

@Composable
fun FidCardTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Carte en cours de création ou de modification. */
data class Draft(
    val id: String?,
    val name: String,
    val code: String,
    val format: String?,
    val color: Long,
)

@Composable
fun FidCardApp(store: CardStore) {
    var cards by remember { mutableStateOf(store.load()) }
    var openedId by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<Draft?>(null) }

    fun persist(list: List<LoyaltyCard>) {
        cards = list
        store.save(list)
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents != null) {
            draft = Draft(
                id = null,
                name = "",
                code = contents,
                format = result.formatName,
                color = CardColors[cards.size % CardColors.size],
            )
        }
    }

    fun startScan() {
        val options = ScanOptions()
            .setPrompt("Place le code-barres de la carte dans le cadre")
            .setBeepEnabled(false)
            .setOrientationLocked(false)
        scanner.launch(options)
    }

    val opened = cards.firstOrNull { it.id == openedId }
    if (opened != null) {
        BackHandler { openedId = null }
        CardDetailScreen(
            card = opened,
            onBack = { openedId = null },
            onEdit = { draft = Draft(opened.id, opened.name, opened.code, opened.format, opened.color) },
            onDelete = {
                persist(cards.filterNot { it.id == opened.id })
                openedId = null
            },
        )
    } else {
        CardListScreen(
            cards = cards,
            onOpen = { openedId = it.id },
            onScan = { startScan() },
            onManual = {
                draft = Draft(null, "", "", null, CardColors[cards.size % CardColors.size])
            },
        )
    }

    draft?.let { d ->
        CardEditorDialog(
            draft = d,
            onRescan = {
                draft = null
                startScan()
            },
            onDismiss = { draft = null },
            onSave = { name, code, color ->
                val format = if (d.format != null && code == d.code) d.format else guessFormat(code)
                val card = LoyaltyCard(d.id ?: UUID.randomUUID().toString(), name, code, format, color)
                persist(
                    if (d.id == null) cards + card
                    else cards.map { if (it.id == d.id) card else it }
                )
                draft = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardListScreen(
    cards: List<LoyaltyCard>,
    onOpen: (LoyaltyCard) -> Unit,
    onScan: () -> Unit,
    onManual: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = cards
        .filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
        .sortedBy { it.name.lowercase() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("FidCard", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onManual) {
                        Icon(Icons.Filled.Edit, contentDescription = "Saisir un numéro")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onScan,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Scanner une carte") },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (cards.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "Aucune carte pour l'instant.\n\nAppuie sur « Scanner une carte » et vise le code-barres de ta carte de fidélité.",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@Column
            }
            if (cards.size > 4) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Rechercher un magasin") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(shown, key = { it.id }) { card ->
                    CardTile(card, onClick = { onOpen(card) })
                }
            }
        }
    }
}

@Composable
fun CardTile(card: LoyaltyCard, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(card.color))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Text(
            card.name,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardDetailScreen(
    card: LoyaltyCard,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val bitmap = remember(card.code, card.format) { renderBarcode(card.code, card.format) }

    // Luminosité au maximum pour que la caisse lise bien le code.
    val activity = LocalContext.current as? Activity
    DisposableEffect(Unit) {
        val window = activity?.window
        val previous = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window?.let {
            val lp = it.attributes
            lp.screenBrightness = 1f
            it.attributes = lp
        }
        onDispose {
            window?.let {
                val lp = it.attributes
                lp.screenBrightness = previous
                it.attributes = lp
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = "Modifier")
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Supprimer")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Code-barres",
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.None,
                        modifier = if (isSquare(card.format)) Modifier.fillMaxWidth(0.8f).aspectRatio(1f)
                        else Modifier.fillMaxWidth(),
                    )
                } else {
                    Text("Impossible d'afficher ce code-barres.", color = Color.Black)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    card.code,
                    color = Color.Black,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 20.sp,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Présente cet écran à la caisse",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer la carte ?") },
            text = { Text("La carte « ${card.name} » sera supprimée du téléphone.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Supprimer") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Annuler") }
            },
        )
    }
}

@Composable
fun CardEditorDialog(
    draft: Draft,
    onRescan: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (name: String, code: String, color: Long) -> Unit,
) {
    var name by remember { mutableStateOf(draft.name) }
    var code by remember { mutableStateOf(draft.code) }
    var color by remember { mutableStateOf(draft.color) }
    val valid = name.isNotBlank() && code.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.id == null) "Nouvelle carte" else "Modifier la carte") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Magasin") },
                    placeholder = { Text("ex. Coop, Migros, Manor…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.trim() },
                    label = { Text("Numéro de carte") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (draft.id == null && draft.code.isEmpty()) {
                    TextButton(onClick = onRescan) { Text("Scanner plutôt le code-barres") }
                }
                Text("Couleur", style = MaterialTheme.typography.labelLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    CardColors.forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .then(
                                    if (c == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    else Modifier
                                )
                                .clickable { color = c },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onSave(name.trim(), code.trim(), color) }) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        },
    )
}
