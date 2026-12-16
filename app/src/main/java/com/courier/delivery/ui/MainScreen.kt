package com.courier.delivery.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.courier.delivery.model.Lang
import com.courier.delivery.model.Order
import com.courier.delivery.model.OrderType
import com.courier.delivery.ocr.LabelReader
import com.courier.delivery.ocr.OcrScanner
import com.courier.delivery.util.PackagePhotos
import com.courier.delivery.util.CrashLog
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.courier.delivery.util.*
import com.courier.delivery.viewmodel.OrdersViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DeliveryColor = Color(0xFF1976D2)
private val PickupColor = Color(0xFFEF8F00)
private val DoneColor = Color(0xFF2E7D32)
private val CallColor = Color(0xFF1565C0)

private fun typeColor(type: OrderType): Color = if (type == OrderType.DELIVERY) DeliveryColor else PickupColor

private fun typeLabel(type: OrderType, s: Strings): String = if (type == OrderType.DELIVERY) s.delivery else s.pickup

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: OrdersViewModel = viewModel()) {
    val context = LocalContext.current
    val s = stringsFor(viewModel.lang)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tab by rememberSaveable { mutableStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showOptimize by remember { mutableStateOf(false) }
    var showNavChooser by remember { mutableStateOf<Order?>(null) }
    var fixOrder by remember { mutableStateOf<Order?>(null) }
    var showPaste by remember { mutableStateOf(false) }
    var pasteInitial by remember { mutableStateOf("") }
    var showCamera by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    LaunchedEffect(Unit) {
        viewModel.load(context)
    }

    // ---- CSV import / export (system file picker, no storage permission needed) ----
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                        CsvHelper.parse(CsvHelper.decode(bytes))
                    }
                }
                parsed.onSuccess { list ->
                    if (list.isEmpty()) {
                        toast(s.importEmpty)
                    } else {
                        toast(s.importDone.format(viewModel.importOrders(context, list)))
                    }
                }.onFailure { toast(s.importFailed) }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) {
            val snapshot = viewModel.orders.toList()
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val out = context.contentResolver.openOutputStream(uri) ?: error("no stream")
                        out.use { it.write(CsvHelper.export(snapshot).toByteArray(Charsets.UTF_8)) }
                    }.isSuccess
                }
                toast(if (ok) s.exportDone else s.exportFailed)
            }
        }
    }

    // ---- Parcel label photos -> OCR on the phone -> the "Paste list" preview ----
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val lines = mutableListOf<String>()
                for (uri in uris) {
                    val line = runCatching { LabelReader.toPasteLine(OcrScanner.readLines(context, uri)) }.getOrNull()
                    if (line != null) lines.add(line)
                }
                if (lines.isEmpty()) {
                    toast(s.scanNothing)
                } else {
                    pasteInitial = lines.joinToString("\n")
                    showPaste = true
                }
            }
        }
    }

    // ---- Stop completion with undo ----
    val onCompleteMany: (List<Order>) -> Unit = { list ->
        viewModel.completeOrders(list, context)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = if (list.size == 1) s.completedMsg.format(list[0].customerName) else s.completedManyMsg.format(list.size),
                actionLabel = s.undo,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.undoComplete(context)
        }
    }
    val onCall: (Order) -> Unit = { order -> NavigationHelper.callPhone(context, order.phone) }
    val onNavigate: (Order) -> Unit = { order -> showNavChooser = order }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.appName, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                actions = {
                    TextButton(
                        onClick = {
                            val newLang = if (viewModel.lang == Lang.EL) Lang.EN else Lang.EL
                            viewModel.setLanguage(newLang, context)
                        },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) { Text(s.langSwitch, fontWeight = FontWeight.Bold) }

                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = s.menu)
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text(s.menuOptimize) },
                                onClick = {
                                    menuExpanded = false
                                    showOptimize = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.menuImport) },
                                onClick = {
                                    menuExpanded = false
                                    importLauncher.launch(arrayOf("*/*"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.menuExport) },
                                onClick = {
                                    menuExpanded = false
                                    exportLauncher.launch("euroute_orders.csv")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.menuPaste) },
                                onClick = {
                                    menuExpanded = false
                                    pasteInitial = ""
                                    showPaste = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.menuScan) },
                                onClick = {
                                    menuExpanded = false
                                    scanLauncher.launch("image/*")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.menuResetPins) },
                                onClick = {
                                    menuExpanded = false
                                    viewModel.resetLocations(context)
                                    toast(s.pinsReset)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(s.menuGeocode) },
                                onClick = {
                                    menuExpanded = false
                                    val missing = viewModel.orders.count { it.latitude == null || it.longitude == null }
                                    if (missing == 0) {
                                        toast(s.nothingToGeocode)
                                    } else {
                                        viewModel.geocodeMissing(context) { found ->
                                            toast(s.geocodeDone.format(found, missing))
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text("${s.tabStops} (${viewModel.orders.size})") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Default.Navigation, contentDescription = null) },
                    label = { Text(s.tabRoute) }
                )
            }
        },
        floatingActionButton = {
            if (tab == 0) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmallFloatingActionButton(onClick = { showCamera = true }) {
                        Icon(Icons.Default.CameraAlt, contentDescription = s.menuScan)
                    }
                    FloatingActionButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = s.add)
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            viewModel.geocodeProgress?.let { (done, total) ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(s.geocodeProgress.format(done, total), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { done.toFloat() / total },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (tab == 0) {
                StopsTab(
                    modifier = Modifier.weight(1f),
                    orders = viewModel.orders,
                    s = s,
                    onCompleteMany = onCompleteMany,
                    onCall = onCall,
                    onNavigate = onNavigate,
                    onFixLocation = { order -> fixOrder = order }
                )
            } else {
                RouteTab(
                    modifier = Modifier.weight(1f),
                    orders = viewModel.orders,
                    completed = viewModel.completedCount,
                    s = s,
                    onNavigate = onNavigate,
                    onCall = onCall,
                    onCompleteMany = onCompleteMany,
                    onSkip = { order -> viewModel.skipOrder(order, context) },
                    onFixLocation = { order -> fixOrder = order }
                )
            }
        }
    }

    if (showAddDialog) {
        AddOrderDialog(
            s = s,
            existing = viewModel.orders,
            onDismiss = { showAddDialog = false },
            onAdd = { order, keepOpen ->
                viewModel.addOrder(order, context)
                if (!keepOpen) showAddDialog = false
            }
        )
    }

    if (showOptimize) {
        AlertDialog(
            onDismissRequest = { showOptimize = false },
            title = { Text(s.optimizeTitle) },
            text = { Text(s.optimizeText) },
            confirmButton = {
                TextButton(onClick = {
                    showOptimize = false
                    viewModel.optimize(context) { ok -> if (!ok) toast(s.noGps) }
                }) { Text(s.run) }
            },
            dismissButton = {
                TextButton(onClick = { showOptimize = false }) { Text(s.cancel) }
            }
        )
    }

    showNavChooser?.let { order ->
        AlertDialog(
            onDismissRequest = { showNavChooser = null },
            title = { Text(s.navTitle) },
            text = { Text(s.navChoose.format(order.address)) },
            confirmButton = {
                TextButton(onClick = {
                    NavigationHelper.openGoogleMaps(
                        context, "${order.address}, ${order.area} ${order.postalCode}",
                        if (order.geoNote == "street") null else order.latitude,
                        if (order.geoNote == "street") null else order.longitude, s.mapsMissing
                    )
                    showNavChooser = null
                }) { Text("Google Maps") }
            },
            dismissButton = {
                TextButton(onClick = {
                    NavigationHelper.openWaze(
                        context, "${order.address}, ${order.area} ${order.postalCode}",
                        if (order.geoNote == "street") null else order.latitude,
                        if (order.geoNote == "street") null else order.longitude, s.wazeMissing
                    )
                    showNavChooser = null
                }) { Text("Waze") }
            }
        )
    }

    fixOrder?.let { order ->
        val near = remember(order.id) {
            LocationHelper.getLastKnownLocation(context)?.let { it.latitude to it.longitude }
        }
        LocationPickerDialog(
            s = s,
            query = geoQuery(order.address, order.area, order.postalCode),
            near = near,
            autoPickSingle = false,
            onPick = { la, lo ->
                viewModel.setOrderLocation(order.id, la, lo, context)
                fixOrder = null
            },
            onDismiss = { fixOrder = null }
        )
    }

    if (showPaste) {
        PasteOrdersDialog(
            s = s,
            initialText = pasteInitial,
            onDismiss = { showPaste = false },
            onAdd = { list ->
                val added = viewModel.importOrders(context, list)
                toast(s.importDone.format(added))
                showPaste = false
                viewModel.geocodeMissing(context)
            }
        )
    }

    // ---- Error text saved by the last crash (so it can be copied and sent) ----
    var crashText by remember { mutableStateOf(CrashLog.read(context)) }
    crashText?.let { text ->
        val clipboardManager = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { },
            title = { Text(s.crashTitle) },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(text, style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(text))
                    toast(s.crashCopied)
                }) { Text(s.crashCopy) }
            },
            dismissButton = {
                TextButton(onClick = {
                    CrashLog.clear(context)
                    crashText = null
                }) { Text(s.closeBtn) }
            }
        )
    }

    // ---- In-app camera: label after label, nothing is saved in the phone gallery ----
    if (showCamera) {
        BackHandler { showCamera = false }
        Surface(modifier = Modifier.fillMaxSize()) {
            ScanCameraScreen(
                el = viewModel.lang == Lang.EL,
                onClose = { showCamera = false },
                onDone = { lines ->
                    showCamera = false
                    val orders = PasteParser.parse(context, lines.joinToString("\n"))
                    if (orders.isEmpty()) {
                        toast(s.scanNothing)
                    } else {
                        toast(s.importDone.format(viewModel.importOrders(context, orders)))
                        viewModel.geocodeMissing(context)
                    }
                }
            )
        }
    }
}

// ============================ STOPS (LIST) TAB ============================

@Composable
private fun StopsTab(
    modifier: Modifier,
    orders: List<Order>,
    s: Strings,
    onCompleteMany: (List<Order>) -> Unit,
    onCall: (Order) -> Unit,
    onNavigate: (Order) -> Unit,
    onFixLocation: (Order) -> Unit
) {
    if (orders.isEmpty()) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(s.emptyOrders, style = MaterialTheme.typography.bodyLarge)
        }
    } else {
        val groups = Grouping.groups(orders)
        LazyColumn(modifier, contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp)) {
            itemsIndexed(groups, key = { _, group -> group.first().id }) { index, group ->
                if (group.size == 1) {
                    val order = group[0]
                    OrderItem(
                        order = order,
                        index = index,
                        s = s,
                        onComplete = { onCompleteMany(listOf(order)) },
                        onCall = { onCall(order) },
                        onNavigate = { onNavigate(order) },
                        onFixLocation = { onFixLocation(order) }
                    )
                } else {
                    GroupCard(
                        group = group,
                        index = index,
                        s = s,
                        onCompleteMany = onCompleteMany,
                        onCall = onCall,
                        onNavigate = onNavigate,
                        onFixLocation = onFixLocation
                    )
                }
            }
        }
    }
}

/** Delivery time window as a small line; turns amber 30 min before the deadline and red after it. */
@Composable
fun TimeChip(order: Order, s: Strings) {
    val from = TimeUtil.minutes(order.timeFrom)
    val to = TimeUtil.minutes(order.timeTo)
    if (from != null || to != null) {
        var now by remember { mutableStateOf(TimeUtil.nowMinutes()) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(60_000)
                now = TimeUtil.nowMinutes()
            }
        }
        val color = when {
            to != null && now > to -> MaterialTheme.colorScheme.error
            to != null && to - now <= 30 -> PickupColor
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        val text = when {
            from != null && to != null -> "${TimeUtil.format(from)}–${TimeUtil.format(to)}"
            to != null -> s.until.format(TimeUtil.format(to))
            from != null -> s.after.format(TimeUtil.format(from))
            else -> ""
        }
        Text(
            "🕑 $text",
            color = color,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** One stop with several packages: one navigation, one tap to complete everything. */
@Composable
fun GroupCard(
    group: List<Order>,
    index: Int,
    s: Strings,
    onCompleteMany: (List<Order>) -> Unit,
    onCall: (Order) -> Unit,
    onNavigate: (Order) -> Unit,
    onFixLocation: (Order) -> Unit
) {
    val first = group.first()
    var confirmAll by remember { mutableStateOf(false) }

    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text(s.completeTitle) },
            text = { Text(s.completeAllText.format(group.size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmAll = false
                    onCompleteMany(group)
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { confirmAll = false }) { Text(s.no) }
            }
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("${index + 1}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(first.address, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${first.area} ${first.postalCode}".trim(), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        s.packagesCount.format(group.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { onNavigate(first) }) {
                    Icon(Icons.Default.Navigation, contentDescription = s.navigate, tint = MaterialTheme.colorScheme.primary)
                }
            }
            if (first.geoNote != null) {
                TextButton(onClick = { onFixLocation(first) }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (first.geoNote == "street") s.streetOnlyWarn else s.checkLocation, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.height(6.dp))
            group.forEach { o ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (o.type == OrderType.DELIVERY) Icons.Default.LocalShipping else Icons.Default.AddCircle,
                        contentDescription = null,
                        tint = typeColor(o.type),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(o.customerName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        if (!o.info.isNullOrBlank()) {
                            Text(
                                "ℹ ${o.info}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        TimeChip(o, s)
                    }
                    PackagePhoto(o.photoPath, closeText = s.closeBtn)
                    IconButton(onClick = { onCall(o) }, enabled = o.phone.isNotBlank()) {
                        Icon(Icons.Default.Phone, contentDescription = s.call)
                    }
                    IconButton(onClick = { onCompleteMany(listOf(o)) }) {
                        Icon(Icons.Default.Check, contentDescription = s.complete, tint = DoneColor)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = { confirmAll = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = DoneColor, contentColor = Color.White)
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(s.completeAll.format(group.size))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderItem(
    order: Order,
    index: Int,
    s: Strings,
    onComplete: () -> Unit,
    onCall: () -> Unit,
    onNavigate: () -> Unit,
    onFixLocation: () -> Unit
) {
    val color = typeColor(order.type)
    var showConfirm by remember { mutableStateOf(false) }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    showConfirm = true
                    false // snap back, the dialog decides
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    onCall()
                    false
                }
                else -> false
            }
        }
    )

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(s.completeTitle) },
            text = { Text(s.completeText.format(order.customerName)) },
            confirmButton = {
                TextButton(onClick = {
                    showConfirm = false
                    onComplete()
                }) { Text(s.yes) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text(s.no) }
            }
        )
    }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val bgColor = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> DoneColor
                SwipeToDismissBoxValue.EndToStart -> CallColor
                else -> Color.Transparent
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(bgColor)
                    .padding(horizontal = 20.dp),
                contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = if (direction == SwipeToDismissBoxValue.StartToEnd) Icons.Default.Check else Icons.Default.Phone,
                    contentDescription = null,
                    tint = Color.White
                )
            }
        },
        content = {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                colors = CardDefaults.cardColors(
                    containerColor = color.copy(alpha = 0.14f).compositeOver(MaterialTheme.colorScheme.surface)
                )
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = CircleShape, color = color, modifier = Modifier.size(32.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("${index + 1}", color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(order.customerName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${order.address}, ${order.area} ${order.postalCode}".trim(), style = MaterialTheme.typography.bodyMedium)
                        if (!order.info.isNullOrBlank()) {
                            Text(
                                "ℹ ${order.info}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        TimeChip(order, s)
                        if (order.geoNote != null) {
                            TextButton(
                                onClick = onFixLocation,
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
                            ) {
                                Text(if (order.geoNote == "street") s.streetOnlyWarn else s.checkLocation, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (order.type == OrderType.DELIVERY) Icons.Default.LocalShipping else Icons.Default.AddCircle,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(typeLabel(order.type, s), style = MaterialTheme.typography.labelLarge, color = color)
                            Spacer(Modifier.width(12.dp))
                            if (order.latitude == null || order.longitude == null) {
                                Text(s.noLocationWarn, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                            } else {
                                Text(
                                    "${s.distance}: ${s.formatDistance(order.distanceToNext)}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                    PackagePhoto(order.photoPath, closeText = s.closeBtn)
                    IconButton(onClick = onNavigate) {
                        Icon(Icons.Default.Navigation, contentDescription = s.navigate, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    )
}

// ============================ ROUTE (STOP BY STOP) TAB ============================

@Composable
private fun RouteTab(
    modifier: Modifier,
    orders: List<Order>,
    completed: Int,
    s: Strings,
    onNavigate: (Order) -> Unit,
    onCall: (Order) -> Unit,
    onCompleteMany: (List<Order>) -> Unit,
    onSkip: (Order) -> Unit,
    onFixLocation: (Order) -> Unit
) {
    val total = completed + orders.size
    val groups = Grouping.groups(orders)
    val currentGroup = groups.firstOrNull()
    val nextGroup = groups.getOrNull(1)

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(s.progressText.format(completed, orders.size), style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(
            progress = { if (total == 0) 0f else completed.toFloat() / total },
            modifier = Modifier.fillMaxWidth().height(8.dp)
        )

        if (currentGroup == null) {
            Spacer(Modifier.height(48.dp))
            Text(
                if (completed > 0) s.routeDone else s.emptyOrders,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            if (completed > 0) {
                Text(
                    s.routeDoneCount.format(completed),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        } else {
            val current = currentGroup.first()
            val isGroup = currentGroup.size > 1
            val color = typeColor(current.type)

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        s.currentStop.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!isGroup) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (current.type == OrderType.DELIVERY) Icons.Default.LocalShipping else Icons.Default.AddCircle,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(typeLabel(current.type, s), style = MaterialTheme.typography.labelLarge, color = color)
                        }
                        Text(current.customerName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(current.address, style = MaterialTheme.typography.titleMedium)
                    } else {
                        Text(
                            s.packagesCount.format(currentGroup.size),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(current.address, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                    Text("${current.area} ${current.postalCode}".trim(), style = MaterialTheme.typography.bodyLarge)
                    if (!isGroup) {
                        if (current.phone.isNotBlank()) {
                            Text(current.phone, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (!current.info.isNullOrBlank()) {
                            Text(
                                "ℹ ${current.info}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        TimeChip(current, s)
                        PackagePhoto(current.photoPath, size = 120.dp, closeText = s.closeBtn)
                    }
                    if (current.geoNote != null) {
                        TextButton(onClick = { onFixLocation(current) }, contentPadding = PaddingValues(0.dp)) {
                            Text(if (current.geoNote == "street") s.streetOnlyWarn else s.checkLocation, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (current.latitude == null || current.longitude == null) {
                        Text(s.noLocationWarn, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("${s.distance}: ${s.formatDistance(current.distanceToNext)}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (isGroup) {
                        HorizontalDivider()
                        currentGroup.forEach { o ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (o.type == OrderType.DELIVERY) Icons.Default.LocalShipping else Icons.Default.AddCircle,
                                    contentDescription = null,
                                    tint = typeColor(o.type),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(o.customerName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    if (o.phone.isNotBlank()) {
                                        Text(o.phone, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    if (!o.info.isNullOrBlank()) {
                                        Text(
                                            "ℹ ${o.info}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    TimeChip(o, s)
                                }
                                PackagePhoto(o.photoPath, closeText = s.closeBtn)
                                IconButton(onClick = { onCall(o) }, enabled = o.phone.isNotBlank()) {
                                    Icon(Icons.Default.Phone, contentDescription = s.call)
                                }
                                IconButton(onClick = { onCompleteMany(listOf(o)) }) {
                                    Icon(Icons.Default.Check, contentDescription = s.complete, tint = DoneColor)
                                }
                            }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onNavigate(current) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Navigation, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(s.navigate)
                }
                if (!isGroup) {
                    FilledTonalButton(
                        onClick = { onCall(current) },
                        enabled = current.phone.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Phone, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(s.call)
                    }
                }
            }

            Button(
                onClick = { onCompleteMany(currentGroup) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DoneColor, contentColor = Color.White)
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isGroup) s.completeAll.format(currentGroup.size) else s.complete,
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (groups.size > 1) {
                OutlinedButton(onClick = { onSkip(current) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.SkipNext, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(s.skip)
                }
            }

            if (nextGroup != null) {
                val next = nextGroup.first()
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(s.nextStop.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        if (nextGroup.size > 1) {
                            Text(s.packagesCount.format(nextGroup.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        } else {
                            Text(next.customerName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text("${next.address}, ${next.area}".trim(), style = MaterialTheme.typography.bodyMedium)
                        if (nextGroup.size == 1) {
                            if (!next.info.isNullOrBlank()) {
                                Text("ℹ ${next.info}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            TimeChip(next, s)
                        }
                        Text(
                            "${typeLabel(next.type, s)}  •  ${s.distance}: ${s.formatDistance(next.distanceToNext)}",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

// ============================ ADD ORDER DIALOG ============================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddOrderDialog(
    s: Strings,
    existing: List<Order>,
    onDismiss: () -> Unit,
    onAdd: (Order, Boolean) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var postal by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var area by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var timeFrom by remember { mutableStateOf("") }
    var timeTo by remember { mutableStateOf("") }
    var isDelivery by remember { mutableStateOf(true) }
    var lat by remember { mutableStateOf("") }
    var lon by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<StreetSuggestion>>(emptyList()) }
    var skipNextSuggest by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var autoFilledPhone by remember { mutableStateOf("") }
    var pinFromContact by remember { mutableStateOf(false) }
    var photoPath by remember { mutableStateOf<String?>(null) }
    var showPhotoCamera by remember { mutableStateOf(false) }
    val addressFocus = remember { FocusRequester() }
    val near = remember {
        LocationHelper.getLastKnownLocation(context)?.let { it.latitude to it.longitude }
    }

    // Auto-fill area when the postal code has 5 digits
    LaunchedEffect(postal) {
        if (postal.length == 5 && postal.all { it.isDigit() } && area.isBlank()) {
            val result = withContext(Dispatchers.IO) { GeocoderHelper.getAreaFromPostal(postal) }
            if (result != null && area.isBlank()) area = result
        }
    }

    // Street suggestions: from the address book at once (from the first letter),
    // then online (Photon) after a short pause
    LaunchedEffect(address, postal) {
        if (skipNextSuggest) {
            skipNextSuggest = false
            suggestions = emptyList()
            return@LaunchedEffect
        }
        val q = address.trim()
        if (q.isEmpty() || Regex("\\s\\d+\\S*$").containsMatchIn(q)) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        val local = AddressBook.streetSuggestions(context, q, postal)
        suggestions = local
        if (q.length >= 2) {
            delay(400)
            val online = withContext(Dispatchers.IO) { PhotonHelper.streets(q, postal, near?.first, near?.second) }
            suggestions = (local + online)
                .distinctBy { AddressBook.norm(it.street) + "|" + it.postalCode }
                .take(8)
        }
    }

    val duplicate = address.isNotBlank() && existing.any {
        AddressBook.norm(it.address) == AddressBook.norm(address) && it.postalCode.trim() == postal.trim()
    }

    fun buildOrder(): Order? {
        if (address.isBlank()) return null
        return Order(
            customerName = name.trim().ifBlank { address.trim() },
            phone = phone.trim(),
            postalCode = postal.trim(),
            address = address.trim(),
            area = area.trim(),
            type = if (isDelivery) OrderType.DELIVERY else OrderType.PICKUP,
            latitude = lat.replace(',', '.').toDoubleOrNull(),
            longitude = lon.replace(',', '.').toDoubleOrNull(),
            info = info.trim().ifBlank { null },
            timeFrom = TimeUtil.clean(timeFrom),
            timeTo = TimeUtil.clean(timeTo),
            photoPath = photoPath
        )
    }

    fun pickTime(current: String, onPicked: (String) -> Unit) {
        val m = TimeUtil.minutes(current) ?: TimeUtil.nowMinutes()
        android.app.TimePickerDialog(
            context,
            { _, h, mi -> onPicked(TimeUtil.format(h * 60 + mi)) },
            m / 60,
            m % 60,
            true
        ).show()
    }

    fun addInfoChip(label: String) {
        info = if (info.isBlank()) "$label: " else "$info, $label: "
    }

    if (showPhotoCamera) {
        // The form's state lives in this function, so hiding the dialog window keeps everything typed so far.
        BackHandler { showPhotoCamera = false }
        Surface(modifier = Modifier.fillMaxSize()) {
            PackagePhotoScreen(
                s = s,
                onPhoto = { path ->
                    PackagePhotos.delete(photoPath)
                    photoPath = path
                    showPhotoCamera = false
                },
                onClose = { showPhotoCamera = false }
            )
        }
    } else AlertDialog(
        onDismissRequest = {
            PackagePhotos.delete(photoPath)
            onDismiss()
        },
        title = { Text(s.newOrder) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { v ->
                        phone = v
                        val digits = v.filter { it.isDigit() }
                        if (digits.length >= 6 && digits != autoFilledPhone) {
                            val c = AddressBook.findByPhone(context, digits)
                            if (c != null) {
                                autoFilledPhone = digits
                                if (name.isBlank()) name = c.name
                                if (postal.isBlank()) postal = c.postalCode
                                if (address.isBlank()) {
                                    skipNextSuggest = true
                                    address = c.address
                                }
                                if (area.isBlank()) area = c.area
                                if (info.isBlank()) info = c.info.orEmpty()
                                val cLat = c.lat
                                val cLon = c.lon
                                if (lat.isBlank() && cLat != null && cLon != null) {
                                    lat = cLat.toString()
                                    lon = cLon.toString()
                                    pinFromContact = true
                                }
                            }
                        }
                    },
                    label = { Text(s.fPhone) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(s.fName) }, singleLine = true)
                OutlinedTextField(
                    value = postal,
                    onValueChange = { postal = it },
                    label = { Text(s.fPostal) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = {
                        address = it
                        if (pinFromContact) {
                            // the pin came from the customer's old address: drop it, the new address gets its own
                            lat = ""
                            lon = ""
                            pinFromContact = false
                        }
                    },
                    label = { Text(s.fAddress) },
                    singleLine = true,
                    modifier = Modifier.focusRequester(addressFocus)
                )
                suggestions.forEach { sug ->
                    TextButton(onClick = {
                        skipNextSuggest = true
                        address = sug.street + " "
                        if (sug.postalCode.isNotBlank() && postal.isBlank()) postal = sug.postalCode
                        if (sug.area.isNotBlank() && area.isBlank()) area = sug.area
                        suggestions = emptyList()
                        addressFocus.requestFocus()
                    }) {
                        Text(
                            buildString {
                                if (sug.local) append("★ ")
                                append(sug.street)
                                if (sug.area.isNotBlank()) append(" · ").append(sug.area)
                                if (sug.postalCode.isNotBlank()) append(" · ").append(sug.postalCode)
                            }
                        )
                    }
                }
                if (duplicate) {
                    Text(s.duplicateWarn, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedTextField(value = area, onValueChange = { area = it }, label = { Text(s.fArea) }, singleLine = true)

                OutlinedTextField(
                    value = info,
                    onValueChange = { info = it },
                    label = { Text(s.fInfo) },
                    minLines = 1,
                    maxLines = 3
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { addInfoChip(s.chipFloor) }, label = { Text(s.chipFloor) })
                    AssistChip(onClick = { addInfoChip(s.chipSpot) }, label = { Text(s.chipSpot) })
                    AssistChip(onClick = { addInfoChip(s.chipBell) }, label = { Text(s.chipBell) })
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { pickTime(timeFrom) { timeFrom = it } }, modifier = Modifier.weight(1f)) {
                        Text(if (timeFrom.isBlank()) s.timeFromBtn else s.after.format(timeFrom))
                    }
                    OutlinedButton(onClick = { pickTime(timeTo) { timeTo = it } }, modifier = Modifier.weight(1f)) {
                        Text(if (timeTo.isBlank()) s.timeToBtn else s.until.format(timeTo))
                    }
                    if (timeFrom.isNotBlank() || timeTo.isNotBlank()) {
                        TextButton(onClick = {
                            timeFrom = ""
                            timeTo = ""
                        }) { Text("✕") }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = isDelivery, onClick = { isDelivery = true })
                    Text(s.delivery)
                    Spacer(Modifier.width(16.dp))
                    RadioButton(selected = !isDelivery, onClick = { isDelivery = false })
                    Text(s.pickup)
                }

                // Photo of the parcel (kept privately in the app, shown on the stop; not the label scanner)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { showPhotoCamera = true }) {
                        Text(if (photoPath == null) s.packagePhoto else s.packagePhotoRetake)
                    }
                    PackagePhoto(photoPath, closeText = s.closeBtn)
                    if (photoPath != null) {
                        TextButton(onClick = {
                            PackagePhotos.delete(photoPath)
                            photoPath = null
                        }) { Text("✕") }
                    }
                }

                // Pasting "37.9838, 23.7275" from Google Maps into the first field fills both
                OutlinedTextField(
                    value = lat,
                    onValueChange = { v ->
                        val m = Regex("(-?\\d+[.,]\\d+)\\s*[,;\\s]\\s*(-?\\d+[.,]\\d+)").find(v)
                        if (m != null) {
                            lat = m.groupValues[1]
                            lon = m.groupValues[2]
                        } else {
                            lat = v
                        }
                    },
                    label = { Text(s.fLat) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    value = lon,
                    onValueChange = { lon = it },
                    label = { Text(s.fLon) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )

                Button(
                    onClick = { showPicker = true },
                    enabled = address.isNotBlank()
                ) {
                    Text(s.findLocation)
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    val order = buildOrder()
                    if (order != null) {
                        onAdd(order, true)
                        // next order: keep ΤΚ, area and type (same neighbourhood), clear the rest
                        name = ""
                        phone = ""
                        address = ""
                        info = ""
                        timeFrom = ""
                        timeTo = ""
                        lat = ""
                        lon = ""
                        photoPath = null // the photo now belongs to the order that was just added
                        autoFilledPhone = ""
                        suggestions = emptyList()
                    }
                }) { Text(s.addNext) }
                TextButton(onClick = {
                    val order = buildOrder()
                    if (order != null) onAdd(order, false)
                }) { Text(s.add) }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                PackagePhotos.delete(photoPath)
                onDismiss()
            }) { Text(s.cancel) }
        }
    )

    if (showPicker) {
        LocationPickerDialog(
            s = s,
            query = geoQuery(address, area, postal),
            near = near,
            autoPickSingle = true,
            onPick = { la, lo ->
                lat = la.toString()
                lon = lo.toString()
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

// ============================ LOCATION PICKER ============================

/**
 * Looks up the address and lists every place that matches it, nearest to the courier first.
 * Solves "same street name, same ΤΚ": the courier picks the right one.
 */
@Composable
fun LocationPickerDialog(
    s: Strings,
    query: String,
    near: Pair<Double, Double>?,
    autoPickSingle: Boolean,
    onPick: (Double, Double) -> Unit,
    onDismiss: () -> Unit
) {
    var loading by remember { mutableStateOf(true) }
    var items by remember { mutableStateOf<List<GeoCandidate>>(emptyList()) }

    LaunchedEffect(query) {
        loading = true
        val found = withContext(Dispatchers.IO) { GeoSearch.candidatesWithFallback(query, near?.first, near?.second).candidates }
        items = found
        loading = false
        if (autoPickSingle && found.size == 1) onPick(found[0].lat, found[0].lon)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.pickLocationTitle) },
        text = {
            when {
                loading -> Text(s.searching)
                items.isEmpty() -> Text(s.noResults)
                else -> Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (items.size > 1) {
                        Text(s.pickLocationHint, style = MaterialTheme.typography.bodySmall)
                    }
                    items.forEach { c ->
                        OutlinedButton(
                            onClick = { onPick(c.lat, c.lon) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(c.label, style = MaterialTheme.typography.bodyMedium)
                                val d = c.distanceMeters
                                if (d != null) {
                                    Text(
                                        s.fromYou.format(s.formatDistance(d)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
    )
}

// ============================ PASTE MANY ORDERS ============================

@Composable
fun PasteOrdersDialog(s: Strings, initialText: String = "", onDismiss: () -> Unit, onAdd: (List<Order>) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var text by remember { mutableStateOf(initialText) }
    val parsed = remember(text) { PasteParser.parse(context, text) }
    var excluded by remember(text) { mutableStateOf(setOf<String>()) }
    val selected = parsed.filter { it.id !in excluded }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.pasteTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(s.pasteHint, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = {
                    val pasted = clipboard.getText()?.text
                    if (pasted != null) text = pasted
                }) { Text(s.pasteFromClipboard) }
                if (text.isNotBlank()) {
                    Text(s.pasteFound.format(parsed.size), style = MaterialTheme.typography.labelLarge)
                }
                parsed.forEach { o ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = o.id !in excluded,
                            onCheckedChange = { checked ->
                                excluded = if (checked) excluded - o.id else excluded + o.id
                            }
                        )
                        Column {
                            Text(o.customerName, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${o.address}, ${o.area} ${o.postalCode}".trim(),
                                style = MaterialTheme.typography.bodySmall
                            )
                            val extras = listOfNotNull(
                                o.phone.ifBlank { null },
                                o.info,
                                o.timeFrom?.let { s.after.format(it) },
                                o.timeTo?.let { s.until.format(it) },
                                if (o.type == OrderType.PICKUP) s.pickup else null
                            )
                            if (extras.isNotEmpty()) {
                                Text(
                                    extras.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = { onAdd(selected) }
            ) { Text(s.pasteAdd.format(selected.size)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
    )
}
