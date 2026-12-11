package com.courier.delivery.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.courier.delivery.model.Order
import com.courier.delivery.model.OrderType
import com.courier.delivery.util.GeocoderHelper
import com.courier.delivery.util.NavigationHelper
import com.courier.delivery.viewmodel.OrdersViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: OrdersViewModel = viewModel()) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showOptimize by remember { mutableStateOf(false) }
    var showNavChooser by remember { mutableStateOf<Order?>(null) }

    LaunchedEffect(Unit) {
        viewModel.load(context)
    }

    var showPreview by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("EuRoute – Ενεργές Παραγγελίες") },
                actions = {
                    TextButton(onClick = { showPreview = true }) {
                        Text("Προεπισκόπηση")
                    }
                    TextButton(onClick = { showOptimize = true }) {
                        Text("Βελτιστοποίηση")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Προσθήκη")
            }
        }
    ) { padding ->
        if (viewModel.orders.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Δεν υπάρχουν παραγγελίες")
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(viewModel.orders, key = { it.id }) { order ->
                    OrderItem(
                        order = order,
                        onDelivered = { viewModel.removeOrder(order, context) },
                        onCall = { NavigationHelper.callPhone(context, order.phone) },
                        onNavigate = { showNavChooser = order }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddOrderDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { order ->
                viewModel.addOrder(order, context)
                showAddDialog = false
            }
        )
    }

    if (showPreview) {
        AlertDialog(
            onDismissRequest = { showPreview = false },
            title = { Text("Προεπισκόπηση Δρομολογίου") },
            text = {
                Column {
                    viewModel.orders.forEachIndexed { index, order ->
                        Text("${index + 1}. ${order.customerName} – ${order.address} (${order.distanceToNext.toInt()} μ)")
                    }
                    if (viewModel.orders.isEmpty()) Text("Δεν υπάρχουν παραγγελίες")
                }
            },
            confirmButton = {
                TextButton(onClick = { showPreview = false }) { Text("Κλείσιμο") }
            }
        )
    }

    if (showOptimize) {
        AlertDialog(
            onDismissRequest = { showOptimize = false },
            title = { Text("Βελτιστοποίηση Δρομολογίου") },
            text = { Text("Θα υπολογιστεί η καλύτερη σειρά με βάση απόσταση σε ευθεία (Haversine) από την τρέχουσα θέση σου. Οι παραγγελίες χωρίς στίγμα θα μείνουν στο τέλος.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.optimize(context)
                    showOptimize = false
                }) { Text("Εκτέλεση") }
            },
            dismissButton = {
                TextButton(onClick = { showOptimize = false }) { Text("Ακύρωση") }
            }
        )
    }

    showNavChooser?.let { order ->
        AlertDialog(
            onDismissRequest = { showNavChooser = null },
            title = { Text("Πλοήγηση") },
            text = { Text("Επιλογή εφαρμογής για: ${order.address}") },
            confirmButton = {
                TextButton(onClick = {
                    NavigationHelper.openGoogleMaps(context, "${order.address}, ${order.area}", order.latitude, order.longitude)
                    showNavChooser = null
                }) { Text("Google Maps") }
            },
            dismissButton = {
                TextButton(onClick = {
                    NavigationHelper.openWaze(context, "${order.address}, ${order.area}", order.latitude, order.longitude)
                    showNavChooser = null
                }) { Text("Waze") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderItem(
    order: Order,
    onDelivered: () -> Unit,
    onCall: () -> Unit,
    onNavigate: () -> Unit
) {
    val color = if (order.type == OrderType.DELIVERY) Color(0xFF1976D2) else Color(0xFFFF9800)
    var showConfirm by remember { mutableStateOf(false) }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    showConfirm = true
                    false // don't dismiss yet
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
            title = { Text("Ολοκλήρωση") },
            text = { Text("Να ολοκληρωθεί η παραγγελία του/της ${order.customerName};") },
            confirmButton = {
                TextButton(onClick = {
                    onDelivered()
                    showConfirm = false
                }) { Text("Ναι") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("Όχι") }
            }
        )
    }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val bgColor = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> Color.Green
                SwipeToDismissBoxValue.EndToStart -> Color.Blue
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
                    imageVector = if (direction == SwipeToDismissBoxValue.StartToEnd) Icons.Default.Navigation else Icons.Default.Phone,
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
                colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f))
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(order.customerName, style = MaterialTheme.typography.titleMedium)
                        Text("${order.address}, ${order.area} ${order.postalCode}")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (order.type == OrderType.DELIVERY) Icons.Default.Send else Icons.Default.AddCircle,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (order.type == OrderType.DELIVERY) "Παράδοση" else "Παραλαβή")
                        }
                        val distText = if (order.distanceToNext > 0) "${order.distanceToNext.toInt()} μ" else "—"
                        Text("Απόσταση: $distText", style = MaterialTheme.typography.bodyMedium)
                    }
                    IconButton(onClick = onNavigate) {
                        Icon(Icons.Default.Navigation, contentDescription = "Πλοήγηση")
                    }
                }
            }
        }
    )
}

@Composable
fun AddOrderDialog(onDismiss: () -> Unit, onAdd: (Order) -> Unit) {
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
    val scope = rememberCoroutineScope()

    // Auto-fill area when postal code is 5 digits
    LaunchedEffect(postal) {
        if (postal.length == 5 && postal.all { it.isDigit() }) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    GeocoderHelper.getAreaFromPostal(postal)
                }
                if (result != null && area.isBlank()) {
                    area = result
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Νέα Παραγγελία") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Όνομα") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Τηλέφωνο") }, singleLine = true)
                OutlinedTextField(
                    value = postal,
                    onValueChange = { postal = it },
                    label = { Text("ΤΚ") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { newValue ->
                        address = newValue
                        if (newValue.length >= 2 && postal.isNotBlank()) {
                            scope.launch {
                                val suggestions = withContext(Dispatchers.IO) {
                                    GeocoderHelper.suggestStreets(newValue, postal)
                                }
                                streetSuggestions = suggestions
                            }
                        } else {
                            streetSuggestions = emptyList()
                        }
                    },
                    label = { Text("Διεύθυνση / Οδός") },
                    singleLine = true
                )
                // Street suggestions
                streetSuggestions.forEach { suggestion ->
                    TextButton(onClick = {
                        address = suggestion
                        streetSuggestions = emptyList()
                    }) {
                        Text(suggestion)
                    }
                }
                OutlinedTextField(value = area, onValueChange = { area = it }, label = { Text("Περιοχή") }, singleLine = true)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = isDelivery, onClick = { isDelivery = true })
                    Text("Παράδοση")
                    Spacer(Modifier.width(16.dp))
                    RadioButton(selected = !isDelivery, onClick = { isDelivery = false })
                    Text("Παραλαβή")
                }

                OutlinedTextField(value = lat, onValueChange = { lat = it }, label = { Text("Latitude (προαιρετικό)") }, singleLine = true)
                OutlinedTextField(value = lon, onValueChange = { lon = it }, label = { Text("Longitude (προαιρετικό)") }, singleLine = true)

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
                    Text(if (isGeocoding) "Αναζήτηση..." else "Βρες στίγμα (Nominatim)")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank() && address.isNotBlank()) {
                    onAdd(
                        Order(
                            customerName = name,
                            phone = phone,
                            postalCode = postal,
                            address = address,
                            area = area,
                            type = if (isDelivery) OrderType.DELIVERY else OrderType.PICKUP,
                            latitude = lat.toDoubleOrNull(),
                            longitude = lon.toDoubleOrNull()
                        )
                    )
                }
            }) { Text("Προσθήκη") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Ακύρωση") }
        }
    )
}
