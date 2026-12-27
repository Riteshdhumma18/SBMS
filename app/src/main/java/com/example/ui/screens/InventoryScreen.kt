package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ui.UiState
import com.example.core.util.LogoImageHelper
import com.example.data.model.Product
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.inventory.ProductCsvCodec
import com.example.domain.inventory.SmartInventoryBucket
import com.example.domain.inventory.SmartInventoryEngine
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class InventoryFilter(val label: String) {
    ALL("Active SKUs"),
    LOW_STOCK("Low Stock"),
    OUT_OF_STOCK("Out of Stock"),
    EXPIRING("Expiring Soon"),
    ARCHIVED("Archived"),
    EVERY("All")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InventoryScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    initialFilterKey: String,
    onAddProductClick: () -> Unit,
    onEditProduct: (Product) -> Unit,
    onAdjustStock: (Product) -> Unit,
    onTransferStock: (Product) -> Unit,
    onPrintLabel: (Product) -> Unit,
    onArchiveOrRestore: (Product, Boolean) -> Unit,
    onDeleteProduct: (Product) -> Unit,
    onImportProducts: (List<Product>, Int) -> Unit,
    onNotify: (String, Boolean) -> Unit,
    onOpenSmartInventory: (SmartInventoryBucket) -> Unit,
    onOpenStockHistory: () -> Unit,
    onManageBranches: () -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFilter by rememberSaveable(initialFilterKey) {
        mutableStateOf(
            InventoryFilter.entries.firstOrNull { it.name == initialFilterKey } ?: InventoryFilter.ALL
        )
    }
    LaunchedEffect(initialFilterKey) {
        val matched = InventoryFilter.entries.firstOrNull { it.name == initialFilterKey }
        if (matched != null) selectedFilter = matched
    }
    var selectedCategory by rememberSaveable { mutableStateOf("") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showBarcodeSearchDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<Product?>(null) }

    val activeProductsSnapshot = (dashboardState as? UiState.Success)?.data?.snapshot?.products.orEmpty()

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val csv = ProductCsvCodec.exportCsv(activeProductsSnapshot)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        } != null
                    }.getOrDefault(false)
                }
                if (ok) {
                    onNotify("Exported ${activeProductsSnapshot.size} products to CSV.", false)
                } else {
                    onNotify("Failed to write CSV export file.", true)
                }
            }
        }
    }

    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val content = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (content.isNullOrBlank()) {
                    onNotify("Selected CSV file is unreadable or empty.", true)
                } else {
                    val parsed = ProductCsvCodec.parseImportCsv(content, activeProductsSnapshot)
                    if (parsed.productsToCreate.isEmpty()) {
                        val firstErr = parsed.skippedRows.firstOrNull() ?: "No valid rows found."
                        onNotify("Import skipped: $firstErr", true)
                    } else {
                        onImportProducts(parsed.productsToCreate, parsed.skippedRows.size)
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading inventory catalog...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) {
                VyaparErrorState(message = dashboardState.message)
            }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(
                    icon = Icons.Outlined.Inventory2,
                    title = dashboardState.title,
                    message = dashboardState.message
                )
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val semantic = LocalVyaparColors.current
                val canManageProducts = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_PRODUCTS)
                val canManageStock = RolePermissionMatrix.hasPermission(data.activeRole, ErpPermission.MANAGE_INVENTORY)
                val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

                val categories = remember(data.snapshot.products) {
                    data.snapshot.products
                        .mapNotNull { it.category.trim().takeIf { c -> c.isNotEmpty() } }
                        .distinct()
                        .sorted()
                }

                val filteredProducts = remember(data.snapshot.products, selectedFilter, selectedCategory, searchQuery) {
                    val q = searchQuery.trim().lowercase()
                    data.snapshot.products.filter { prod ->
                        val matchesTab = when (selectedFilter) {
                            InventoryFilter.ALL -> prod.isVisibleActive
                            InventoryFilter.LOW_STOCK -> prod.lowStock
                            InventoryFilter.OUT_OF_STOCK -> prod.isOutOfStock
                            InventoryFilter.EXPIRING -> prod.isExpiringSoon()
                            InventoryFilter.ARCHIVED -> prod.archived || !prod.active
                            InventoryFilter.EVERY -> true
                        }
                        val matchesCategory = selectedCategory.isBlank() ||
                            prod.category.equals(selectedCategory, ignoreCase = true)
                        val matchesQuery = q.isEmpty() ||
                            prod.name.lowercase().contains(q) ||
                            prod.sku.lowercase().contains(q) ||
                            prod.barcode.lowercase().contains(q) ||
                            prod.hsnSacCode.lowercase().contains(q) ||
                            prod.brand.lowercase().contains(q) ||
                            prod.category.lowercase().contains(q)
                        matchesTab && matchesCategory && matchesQuery
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (data.isDemoMode) {
                        item { DemoModeBanner(onExitDemo = onExitDemoMode) }
                    }

                    item {
                        VyaparCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Inventory Valuation (WAC)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = FinancialCalculator.formatInrPaise(data.smartInventory.totalValuationPaise),
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleLarge),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${data.analytics.activeProductsCount} active SKUs • ${data.smartInventory.lowStock.size} low • ${data.smartInventory.outOfStock.size} out",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (canManageProducts && data.activeBusiness != null && !data.isDemoMode) {
                                    Button(
                                        onClick = onAddProductClick,
                                        modifier = Modifier.testTag("inventory_add_product_btn")
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = "Add product", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Add SKU")
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenStockHistory,
                                    modifier = Modifier.testTag("inventory_history_btn")
                                ) {
                                    Icon(Icons.Outlined.History, contentDescription = "Stock history", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Audit Log (${data.snapshot.stockMovements.size})")
                                }
                                OutlinedButton(
                                    onClick = onManageBranches,
                                    modifier = Modifier.testTag("inventory_branches_btn")
                                ) {
                                    Icon(Icons.Outlined.Store, contentDescription = "Branches", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Branches (${data.snapshot.branches.size})")
                                }
                                if (!data.isDemoMode && canManageProducts) {
                                    OutlinedButton(
                                        onClick = { importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain")) },
                                        modifier = Modifier.testTag("inventory_import_csv_btn")
                                    ) {
                                        Icon(Icons.Outlined.FileUpload, contentDescription = "Import CSV", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Import CSV")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { exportCsvLauncher.launch("vyaparos_products_${System.currentTimeMillis() / 1000}.csv") },
                                    enabled = data.snapshot.products.isNotEmpty(),
                                    modifier = Modifier.testTag("inventory_export_csv_btn")
                                ) {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = "Export CSV", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Export CSV")
                                }
                            }
                        }
                    }

                    // Smart Inventory 6-bucket quick navigator
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SmartInventoryBucket.entries.forEach { bucket ->
                                val count = data.smartInventory.entriesFor(bucket).size
                                OutlinedButton(
                                    onClick = { onOpenSmartInventory(bucket) },
                                    modifier = Modifier.testTag("open_smart_${bucket.name.lowercase()}")
                                ) {
                                    Text("${bucket.shortTitle}: $count")
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Search product, SKU, barcode, brand, or HSN") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search catalog") },
                            trailingIcon = {
                                Row {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                                        }
                                    }
                                    IconButton(
                                        onClick = { showBarcodeSearchDialog = true },
                                        modifier = Modifier.testTag("inventory_scan_search_btn")
                                    ) {
                                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan barcode to search")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("inventory_search_input")
                        )
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                InventoryFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = selectedFilter == filter,
                                        onClick = { selectedFilter = filter },
                                        label = { Text(filter.label) },
                                        modifier = Modifier.testTag("inv_filter_${filter.name.lowercase()}")
                                    )
                                }
                            }
                            if (categories.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = selectedCategory.isBlank(),
                                        onClick = { selectedCategory = "" },
                                        label = { Text("All Categories") }
                                    )
                                    categories.forEach { cat ->
                                        FilterChip(
                                            selected = selectedCategory.equals(cat, ignoreCase = true),
                                            onClick = { selectedCategory = if (selectedCategory == cat) "" else cat },
                                            label = { Text(cat) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (filteredProducts.isEmpty()) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.Outlined.Inventory2,
                                title = "No matching products",
                                message = "Add products with barcodes, categories, HSN codes, GST slabs, and reorder levels—or import via CSV.",
                                actionLabel = if (canManageProducts && data.activeBusiness != null && !data.isDemoMode) "Add Product" else null,
                                onAction = if (canManageProducts && data.activeBusiness != null && !data.isDemoMode) onAddProductClick else null
                            )
                        }
                    } else {
                        items(filteredProducts, key = { it.id.ifBlank { it.sku } }) { product ->
                            val qtyStr = SmartInventoryEngine.formatUnits(product.stockQuantityMillis)
                            val isExpiring = product.isExpiringSoon()
                            val thumb = remember(product.imageBase64) {
                                LogoImageHelper.decodeBase64ToImageBitmap(product.imageBase64)
                            }
                            val branchMap = product.effectiveBranchStock()

                            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (thumb != null) {
                                            Image(
                                                bitmap = thumb,
                                                contentDescription = "${product.name} image",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(50.dp)
                                            )
                                        } else {
                                            Text(
                                                text = product.name.take(2).uppercase(),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = product.name,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = buildString {
                                                append("SKU ${product.sku}")
                                                if (product.brand.isNotBlank()) append(" • ${product.brand}")
                                                if (product.category.isNotBlank()) append(" • ${product.category}")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = buildString {
                                                if (product.barcode.isNotBlank()) append("Barcode ${product.barcode} • ")
                                                append("HSN ${product.hsnSacCode.ifBlank { "N/A" }} • GST ${product.gstRatePercent}%")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    if (!data.isDemoMode && canManageProducts) {
                                        IconButton(onClick = { onEditProduct(product) }) {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = "Edit ${product.name}"
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "WAC ${FinancialCalculator.formatInrCompact(product.purchasePricePaise)} • Sell ${FinancialCalculator.formatInrCompact(product.effectiveSellingPricePaise)}" +
                                                if (product.discountPercent > 0.0) " (-${product.discountPercent}%)" else "",
                                            style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall)
                                        )
                                        if (branchMap.size > 1) {
                                            Text(
                                                text = branchMap.entries.joinToString(" | ") { (bId, q) ->
                                                    val bName = data.snapshot.branches.firstOrNull { it.id == bId }?.code ?: bId
                                                    "$bName: ${SmartInventoryEngine.formatUnits(q)}"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        text = "$qtyStr ${product.unit}",
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                                        color = if (product.lowStock) semantic.loss else semantic.profit
                                    )
                                }

                                if (product.archived || product.lowStock || isExpiring) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (product.archived) {
                                            StatusPill(
                                                text = "ARCHIVED",
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (product.lowStock) {
                                            StatusPill(
                                                text = if (product.stockQuantityMillis <= 0L) "OUT OF STOCK" else "LOW STOCK",
                                                containerColor = semantic.lossContainer,
                                                contentColor = semantic.loss
                                            )
                                        }
                                        if (isExpiring && product.expiryDateMillis != null) {
                                            StatusPill(
                                                text = "EXP ${dateFmt.format(Date(product.expiryDateMillis))}",
                                                containerColor = semantic.warningContainer,
                                                contentColor = semantic.warning
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!data.isDemoMode && canManageStock && !product.archived) {
                                        OutlinedButton(onClick = { onAdjustStock(product) }) {
                                            Text("Stock +/-")
                                        }
                                        OutlinedButton(onClick = { onTransferStock(product) }) {
                                            Icon(Icons.Outlined.SwapHoriz, contentDescription = "Transfer", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.size(4.dp))
                                            Text("Transfer")
                                        }
                                    }
                                    OutlinedButton(onClick = { onPrintLabel(product) }) {
                                        Icon(Icons.Outlined.Print, contentDescription = "Print barcode label", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Label")
                                    }
                                    if (!data.isDemoMode && canManageProducts) {
                                        OutlinedButton(onClick = { onArchiveOrRestore(product, !product.archived) }) {
                                            Icon(
                                                imageVector = if (product.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                                contentDescription = if (product.archived) "Restore" else "Archive",
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.size(4.dp))
                                            Text(if (product.archived) "Restore" else "Archive")
                                        }
                                        IconButton(onClick = { deleteCandidate = product }) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Delete ${product.name}",
                                                tint = semantic.loss
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }

    if (showBarcodeSearchDialog) {
        CameraBarcodeScannerDialog(
            title = "Find Product by Barcode",
            onDismiss = { showBarcodeSearchDialog = false },
            onBarcodeDetected = { code ->
                showBarcodeSearchDialog = false
                searchQuery = code
                val exact = activeProductsSnapshot.firstOrNull {
                    it.barcode.equals(code, ignoreCase = true) || it.sku.equals(code, ignoreCase = true)
                }
                if (exact == null) {
                    onNotify("No product found with barcode '$code'.", true)
                } else {
                    onNotify("Found ${exact.name} (${exact.sku}).", false)
                }
            }
        )
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete '${target.name}'?") },
            text = {
                Text("Deleting permanently removes this SKU from your catalog. Prefer Archive if historical invoices reference it.")
            },
            confirmButton = {
                Button(onClick = {
                    onDeleteProduct(target)
                    deleteCandidate = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            }
        )
    }
}
