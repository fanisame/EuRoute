package com.courier.delivery.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.courier.delivery.model.Lang
import com.courier.delivery.model.Order
import com.courier.delivery.model.OrderType
import com.courier.delivery.util.CsvHelper
import com.courier.delivery.util.GeocoderHelper
import com.courier.delivery.util.NavigationHelper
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

    // ---- Stop completion with undo ----
    val onComplete: (Order) -> Unit = { order ->
        viewModel.completeOrder(order, context)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = s.completedMsg.format(order.customerName),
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
                FloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = s.add)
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
                    onComplete = onComplete,
                    onCall = onCall,
                    onNavigate = onNavigate
                )
            } else {
                RouteTab(
                    modifier = Modifier.weight(1f),
                    orders = viewModel.orders,
                    completed = viewModel.completedCount,
                    s = s,
                    onNavigate = onNavigate,
                    onCall = onCall,
                    onComplete = onComplete,
                    onSkip = { order -> viewModel.skipOrder(order, context) }
                )
            }
        }
    }

    if (showAddDialog) {
        AddOrderDialog(
            s = s,
            onDismiss = { showAddDialog = false },
            onAdd = { order ->
                viewModel.addOrder(order, context)
                showAddDialog = false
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
                    if (!viewModel.optimize(context)) toast(s.noGps)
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
                        context, "${order.address}, ${order.area}", order.latitude, order.longitude, s.mapsMissing
                    )
                    showNavChooser = null
                }) { Text("Google Maps") }
            },
            dismissButton = {
                TextButton(onClick = {
                    NavigationHelper.openWaze(
                        context, "${order.address}, ${order.area}", order.latitude, order.longitude, s.wazeMissing
                    )
                    showNavChooser = null
                }) { Text("Waze") }
            }
        )
    }
}

// ============================ STOPS (LIST) TAB ============================

@Composable
private fun StopsTab(
    modifier: Modifier,
    orders: List<Order>,
    s: Strings,
    onComplete: (Order) -> Unit,
    onCall: (Order) -> Unit,
    onNavigate: (Order) -> Unit
) {
    if (orders.isEmpty()) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(s.emptyOrders, style = MaterialTheme.typography.bodyLarge)
        }
    } else {
        LazyColumn(modifier, contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp)) {
            itemsIndexed(orders, key = { _, order -> order.id }) { index, order ->
                OrderItem(
                    order = order,
                    index = index,
                    s = s,
                    onComplete = { onComplete(order) },
                    onCall = { onCall(order) },
                    onNavigate = { onNavigate(order) }
                )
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
    onNavigate: () -> Unit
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
    onComplete: (Order) -> Unit,
    onSkip: (Order) -> Unit
) {
    val total = completed + orders.size
    val current = orders.firstOrNull()
    val next = orders.getOrNull(1)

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

        if (current == null) {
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
                    Text("${current.area} ${current.postalCode}".trim(), style = MaterialTheme.typography.bodyLarge)
                    if (current.phone.isNotBlank()) {
                        Text(current.phone, style = MaterialTheme.typography.bodyLarge)
                    }
                    if (current.latitude == null || current.longitude == null) {
                        Text(s.noLocationWarn, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("${s.distance}: ${s.formatDistance(current.distanceToNext)}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onNavigate(current) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Navigation, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(s.navigate)
                }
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

            Button(
                onClick = { onComplete(current) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DoneColor, contentColor = Color.White)
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(s.complete, style = MaterialTheme.typography.titleMedium)
            }

            if (orders.size > 1) {
                OutlinedButton(onClick = { onSkip(current) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.SkipNext, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(s.skip)
                }
            }

            if (next != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(s.nextStop.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(next.customerName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${next.address}, ${next.area}".trim(), style = MaterialTheme.typography.bodyMedium)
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

@Composable
fun AddOrderDialog(s: Strings, onDismiss: () -> Unit, onAdd: (Order) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var postal by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var area by remember { mutableStateOf("") }
    var isDelivery by remember { mutableStateOf(true) }
    var lat by remember { mutableStateOf("") }
    var lon by remember { mutableStateOf("") }
    var isGeocoding by remember { mutableStateOf(false) }
    var streetSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var skipNextSuggest by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Auto-fill area when the postal code has 5 digits
    LaunchedEffect(postal) {
        if (postal.length == 5 && postal.all { it.isDigit() } && area.isBlank()) {
            val result = withContext(Dispatchers.IO) { GeocoderHelper.getAreaFromPostal(postal) }
            if (result != null && area.isBlank()) area = result
        }
    }

    // Street suggestions, debounced so we do not call the network on every keystroke
    LaunchedEffect(address, postal) {
        if (skipNextSuggest) {
            skipNextSuggest = false
            streetSuggestions = emptyList()
        } else if (address.length >= 2 && postal.isNotBlank()) {
            delay(450)
            streetSuggestions = withContext(Dispatchers.IO) { GeocoderHelper.suggestStreets(address, postal) }
        } else {
            streetSuggestions = emptyList()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.newOrder) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(s.fName) }, singleLine = true)
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(s.fPhone) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                OutlinedTextField(
                    value = postal,
                    onValueChange = { postal = it },
                    label = { Text(s.fPostal) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(s.fAddress) },
                    singleLine = true
                )
                streetSuggestions.forEach { suggestion ->
                    TextButton(onClick = {
                        skipNextSuggest = true
                        address = suggestion
                        streetSuggestions = emptyList()
                    }) {
                        Text(suggestion)
                    }
                }
                OutlinedTextField(value = area, onValueChange = { area = it }, label = { Text(s.fArea) }, singleLine = true)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = isDelivery, onClick = { isDelivery = true })
                    Text(s.delivery)
                    Spacer(Modifier.width(16.dp))
                    RadioButton(selected = !isDelivery, onClick = { isDelivery = false })
                    Text(s.pickup)
                }

                OutlinedTextField(
                    value = lat,
                    onValueChange = { lat = it },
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
                    onClick = {
                        if (address.isNotBlank()) {
                            isGeocoding = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    GeocoderHelper.geocode("$address, $area $postal")
                                }
                                isGeocoding = false
                                if (result != null) {
                                    lat = result.first.toString()
                                    lon = result.second.toString()
                                }
                            }
                        }
                    },
                    enabled = !isGeocoding && address.isNotBlank()
                ) {
                    Text(if (isGeocoding) s.searching else s.findLocation)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank() && address.isNotBlank()) {
                    onAdd(
                        Order(
                            customerName = name.trim(),
                            phone = phone.trim(),
                            postalCode = postal.trim(),
                            address = address.trim(),
                            area = area.trim(),
                            type = if (isDelivery) OrderType.DELIVERY else OrderType.PICKUP,
                            latitude = lat.replace(',', '.').toDoubleOrNull(),
                            longitude = lon.replace(',', '.').toDoubleOrNull()
                        )
                    )
                }
            }) { Text(s.add) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}
