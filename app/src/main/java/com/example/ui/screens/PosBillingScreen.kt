package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.MutationState
import com.example.core.ui.UiState
import com.example.core.util.InvoicePdfUtility
import com.example.data.model.BusinessProfile
import com.example.data.model.IndianStates
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentMode
import com.example.data.model.Product
import com.example.data.model.SupplyType
import com.example.data.model.TaxSupplyCategory
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.tax.GstCalculator
import com.example.domain.tax.GstLineInput
import com.example.domain.tax.GstRuleConfig
import com.example.domain.tax.InvoiceNumberGenerator
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData
import java.math.BigDecimal
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PosBillingScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    mutationState: MutationState,
    draftInvoiceId: String?,
    onSaveOrFinalize: (Invoice, Map<String, Long>, Boolean, (String, String) -> Unit) -> Unit,
    onCreateCustomer: (Party, (Party) -> Unit) -> Unit,
    onNotify: (String, Boolean) -> Unit,
    onOpenInvoiceDetail: (Invoice) -> Unit,
    onExitToSales: () -> Unit,
    onExitDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onExitToSales() }

    Box(modifier = modifier.fillMaxSize()) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState("Loading POS & GST Billing...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) { VyaparErrorState(message = dashboardState.message) }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(
                    icon = Icons.Outlined.PointOfSale,
                    title = dashboardState.title,
                    message = dashboardState.message
                )
            }
            is UiState.Success -> {
                val data = dashboardState.data
                val business = data.activeBusiness
                if (business == null) {
                    Box(Modifier.padding(16.dp)) {
                        VyaparEmptyState(
                            icon = Icons.Outlined.PointOfSale,
                            title = "No active business",
                            message = "Create or select a business workspace before creating GST bills."
                        )
                    }
                } else {
                    PosBillingWorkspace(
                        data = data,
                        business = business,
                        isMutating = mutationState is MutationState.InProgress,
                        draftInvoiceId = draftInvoiceId,
                        onSaveOrFinalize = onSaveOrFinalize,
                        onCreateCustomer = onCreateCustomer,
                        onNotify = onNotify,
                        onOpenInvoiceDetail = onOpenInvoiceDetail,
                        onExitToSales = onExitToSales,
                        onExitDemoMode = onExitDemoMode
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PosBillingWorkspace(
    data: WorkspaceDashboardData,
    business: BusinessProfile,
    isMutating: Boolean,
    draftInvoiceId: String?,
    onSaveOrFinalize: (Invoice, Map<String, Long>, Boolean, (String, String) -> Unit) -> Unit,
    onCreateCustomer: (Party, (Party) -> Unit) -> Unit,
    onNotify: (String, Boolean) -> Unit,
    onOpenInvoiceDetail: (Invoice) -> Unit,
    onExitToSales: () -> Unit,
    onExitDemoMode: () -> Unit
) {
    val context = LocalContext.current
    val semantic = LocalVyaparColors.current
    val customers = remember(data.snapshot.parties) {
        data.snapshot.parties.filter {
            it.parsedPartyType == PartyType.CUSTOMER || it.parsedPartyType == PartyType.BOTH
        }
    }
    val activeProducts = remember(data.snapshot.products) {
        data.snapshot.products.filter { it.isVisibleActive }
    }
    val existingDraft = remember(draftInvoiceId, data.snapshot.invoices) {
        draftInvoiceId?.let { id ->
            data.snapshot.invoices.firstOrNull { it.id == id && it.parsedStatus == InvoiceStatus.DRAFT }
        }
    }

    var loadedDraftId by rememberSaveable { mutableStateOf("") }
    var docType by rememberSaveable { mutableStateOf(InvoiceType.TAX_INVOICE) }
    var selectedPartyId by rememberSaveable { mutableStateOf("") }
    var customerName by rememberSaveable { mutableStateOf("Walk-in Retail") }
    var customerGstin by rememberSaveable { mutableStateOf("") }
    var placeOfSupplyState by rememberSaveable { mutableStateOf(business.stateCode) }
    var cartItems by remember { mutableStateOf<List<PosCartItem>>(emptyList()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var invDiscountPctText by rememberSaveable { mutableStateOf("") }
    var invDiscountFlatText by rememberSaveable { mutableStateOf("") }
    var enableRoundOff by rememberSaveable { mutableStateOf(true) }
    var paymentMode by rememberSaveable { mutableStateOf(PaymentMode.UPI) }
    var paidFull by rememberSaveable { mutableStateOf(true) }
    var partialPaidText by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }

    var showScanner by remember { mutableStateOf(false) }
    var showAddCustomer by remember { mutableStateOf(false) }
    var editingCartItem by remember { mutableStateOf<PosCartItem?>(null) }
    var customerExpanded by remember { mutableStateOf(false) }
    var posStateExpanded by remember { mutableStateOf(false) }
    var compactTab by rememberSaveable { mutableIntStateOf(0) }
    var completedReceipt by remember { mutableStateOf<Pair<Invoice, Boolean>?>(null) }

    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val inv = completedReceipt?.first ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            val party = customers.firstOrNull { it.id == inv.partyId }
            InvoicePdfUtility.writePdfToUri(context, uri, business, inv, party).fold(
                onSuccess = { onNotify("PDF saved cleanly.", false) },
                onFailure = { onNotify(it.localizedMessage ?: "Failed to save PDF.", true) }
            )
        }
    }

    LaunchedEffect(existingDraft?.id) {
        if (existingDraft != null && loadedDraftId != existingDraft.id) {
            loadedDraftId = existingDraft.id
            docType = existingDraft.parsedType
            selectedPartyId = existingDraft.partyId
            customerName = existingDraft.partyName.ifBlank { "Walk-in Retail" }
            customerGstin = existingDraft.customerGstin.orEmpty()
            placeOfSupplyState = existingDraft.placeOfSupplyStateCode.ifBlank { business.stateCode }
            paymentMode = existingDraft.parsedPaymentMethod
            notes = existingDraft.notes.orEmpty()
            invDiscountFlatText = if (existingDraft.invoiceDiscountPaise > 0L) {
                BigDecimal(existingDraft.invoiceDiscountPaise)
                    .divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString()
            } else ""
            cartItems = existingDraft.lineItems.mapIndexed { idx, line ->
                val prod = data.snapshot.products.firstOrNull { it.id == line.productId }
                val qtySafe = line.quantityMillis.coerceAtLeast(1000L)
                val fallbackRate = if (line.unitPricePaise > 0L) line.unitPricePaise else {
                    BigDecimal(line.taxablePaise).multiply(BigDecimal(1000))
                        .divide(BigDecimal(qtySafe), 0, RoundingMode.HALF_UP).toLong()
                }
                PosCartItem(
                    lineKey = "${line.productId.ifBlank { "line" }}_$idx",
                    productId = line.productId,
                    productName = line.productName,
                    sku = line.sku.ifBlank { prod?.sku.orEmpty() },
                    hsnSacCode = line.hsnSacCode.ifBlank { prod?.hsnSacCode.orEmpty() },
                    unit = line.unit.ifBlank { prod?.unit ?: "PCS" },
                    availableStockMillis = prod?.stockQuantityMillis ?: 999_000L,
                    quantityMillis = qtySafe,
                    unitPricePaise = fallbackRate,
                    gstRatePercent = if (line.gstRatePercent > 0) line.gstRatePercent else (prod?.gstRatePercent?.toInt() ?: 0),
                    taxInclusive = line.taxInclusive,
                    discountPercent = line.discountPercent,
                    discountPaise = line.discountPaise,
                    supplyCategory = line.parsedSupplyCategory
                )
            }
        }
    }

    val isBillOfSupply = !business.gstRegistered || business.compositionScheme || docType == InvoiceType.BILL_OF_SUPPLY
    val gstComputation = remember(
        cartItems,
        business,
        placeOfSupplyState,
        isBillOfSupply,
        invDiscountPctText,
        invDiscountFlatText,
        enableRoundOff
    ) {
        val inputs = cartItems.map { item ->
            GstLineInput(
                description = item.productName,
                hsnSacCode = item.hsnSacCode,
                quantity = BigDecimal(item.quantityMillis).divide(BigDecimal(1000), 4, RoundingMode.HALF_UP),
                unitPriceRupees = BigDecimal(item.unitPricePaise).divide(BigDecimal(100), 4, RoundingMode.HALF_UP),
                discountRupees = BigDecimal(item.discountPaise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP),
                gstRatePercent = if (isBillOfSupply) 0 else item.gstRatePercent,
                taxInclusive = item.taxInclusive,
                discountPercent = BigDecimal.valueOf(item.discountPercent),
                supplyCategory = item.supplyCategory,
                productId = item.productId,
                sku = item.sku,
                unit = item.unit
            )
        }
        GstCalculator.summarizeInvoice(
            lines = inputs,
            supplierStateCode = business.stateCode,
            placeOfSupplyStateCode = placeOfSupplyState,
            isCompositionScheme = business.compositionScheme,
            invoiceDiscountRupees = invDiscountFlatText.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            invoiceDiscountPercent = invDiscountPctText.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            config = GstRuleConfig(
                enableRoundOff = enableRoundOff,
                isCompositionScheme = business.compositionScheme || isBillOfSupply,
                gstRegistered = business.gstRegistered && !isBillOfSupply
            )
        )
    }

    val grandTotalPaise = gstComputation.grandTotalPaise
    val paidPaise = when {
        paymentMode == PaymentMode.CREDIT -> 0L
        paidFull -> grandTotalPaise
        else -> (partialPaidText.toBigDecimalOrNull() ?: BigDecimal.ZERO)
            .max(BigDecimal.ZERO)
            .multiply(BigDecimal(100))
            .setScale(0, RoundingMode.HALF_UP)
            .min(BigDecimal.valueOf(grandTotalPaise))
            .toLong()
            .coerceIn(0L, grandTotalPaise)
    }
    val balancePaise = (grandTotalPaise - paidPaise).coerceAtLeast(0L)

    fun addProductToCart(prod: Product) {
        val existingIdx = cartItems.indexOfFirst { it.productId == prod.id }
        cartItems = if (existingIdx >= 0) {
            cartItems.toMutableList().apply {
                val cur = this[existingIdx]
                this[existingIdx] = cur.copy(quantityMillis = cur.quantityMillis + 1000L)
            }
        } else {
            cartItems + PosCartItem(
                lineKey = "${prod.id}_${System.nanoTime()}",
                productId = prod.id,
                productName = prod.name,
                sku = prod.sku,
                hsnSacCode = prod.hsnSacCode,
                unit = prod.unit.ifBlank { "PCS" },
                availableStockMillis = prod.stockQuantityMillis,
                quantityMillis = 1000L,
                unitPricePaise = prod.sellingPricePaise,
                gstRatePercent = prod.gstRatePercent.toInt(),
                taxInclusive = prod.taxInclusive,
                discountPercent = prod.discountPercent.coerceIn(0.0, 100.0)
            )
        }
    }

    fun stepQuantity(lineKey: String, deltaMillis: Long) {
        cartItems = cartItems.mapNotNull { item ->
            if (item.lineKey != lineKey) item
            else {
                val next = item.quantityMillis + deltaMillis
                if (next <= 0L) null else item.copy(quantityMillis = next)
            }
        }
    }

    fun buildInvoicePayload(saveAsDraft: Boolean): Invoice {
        val now = System.currentTimeMillis()
        val finalStatus = when {
            saveAsDraft -> InvoiceStatus.DRAFT
            paidPaise >= grandTotalPaise && grandTotalPaise > 0L -> InvoiceStatus.PAID
            paidPaise > 0L -> InvoiceStatus.PARTIALLY_PAID
            else -> InvoiceStatus.ISSUED
        }
        val fyStart = (data.businessSettings?.financialYearStartMonth ?: business.financialYearStartMonth).toInt()
        val fyCode = InvoiceNumberGenerator.computeFinancialYearCode(now, fyStart)
        val bizAddress = listOf(business.address, business.city, business.stateName, business.pinCode)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        val lineRecords = gstComputation.lines.map { line ->
            InvoiceLineRecord(
                productId = line.productId,
                productName = line.description,
                quantityMillis = line.quantity.multiply(BigDecimal(1000)).setScale(0, RoundingMode.HALF_UP).toLong(),
                taxablePaise = line.taxableAmountPaise,
                gstPaise = line.totalGstPaise,
                sku = line.sku,
                hsnSacCode = line.hsnSacCode,
                unit = line.unit,
                unitPricePaise = line.unitPricePaise,
                discountPercent = line.discountPercent,
                discountPaise = line.discountPaise,
                gstRatePercent = line.gstRatePercent,
                cgstPaise = line.cgstPaise,
                sgstPaise = line.sgstPaise,
                utgstPaise = line.utgstPaise,
                igstPaise = line.igstPaise,
                cessPaise = line.cessPaise,
                lineTotalPaise = line.lineTotalPaise,
                taxInclusive = line.taxInclusive,
                supplyCategory = line.supplyCategory.name
            )
        }
        return Invoice(
            id = existingDraft?.id.orEmpty(),
            invoiceNumber = existingDraft?.invoiceNumber.orEmpty(),
            invoiceType = docType.name,
            partyId = selectedPartyId.ifBlank { "walk_in" },
            partyName = customerName.trim().ifBlank { "Walk-in Retail" },
            placeOfSupplyStateCode = placeOfSupplyState,
            supplyType = gstComputation.supplyType.name,
            status = finalStatus.name,
            taxableTotalPaise = gstComputation.taxableTotalPaise,
            cgstTotalPaise = gstComputation.cgstTotalPaise,
            sgstTotalPaise = gstComputation.sgstTotalPaise,
            utgstTotalPaise = gstComputation.utgstTotalPaise,
            igstTotalPaise = gstComputation.igstTotalPaise,
            cessTotalPaise = gstComputation.cessTotalPaise,
            discountTotalPaise = gstComputation.discountTotalPaise,
            invoiceDiscountPaise = gstComputation.invoiceDiscountPaise,
            roundOffPaise = gstComputation.roundOffPaise,
            grandTotalPaise = gstComputation.grandTotalPaise,
            paidAmountPaise = if (saveAsDraft) 0L else paidPaise,
            itemCount = lineRecords.size.toLong(),
            invoiceDateMillis = now,
            lineItems = lineRecords,
            notes = notes.trim().ifBlank { null },
            businessName = business.name,
            businessAddress = bizAddress,
            businessGstin = business.gstin,
            customerGstin = customerGstin.trim().uppercase().ifBlank { null },
            paymentMethod = paymentMode.name,
            taxEngineVersion = gstComputation.taxEngineVersion,
            financialYearCode = fyCode
        )
    }

    fun submitBill(saveAsDraft: Boolean) {
        if (cartItems.isEmpty()) {
            onNotify("Add at least one item to the bill.", true)
            return
        }
        val gstinCheck = GstCalculator.validateGstin(customerGstin)
        if (!gstinCheck.isValid) {
            onNotify(gstinCheck.errorMessage ?: "Invalid Customer GSTIN.", true)
            return
        }
        val payload = buildInvoicePayload(saveAsDraft)
        val stockDelta = if (saveAsDraft) {
            emptyMap()
        } else {
            cartItems.filter { it.productId.isNotBlank() }
                .groupBy { it.productId }
                .mapValues { (_, items) -> -items.sumOf { it.quantityMillis } }
        }
        onSaveOrFinalize(payload, stockDelta, saveAsDraft) { docId, assignedNo ->
            completedReceipt = payload.copy(id = docId, invoiceNumber = assignedNo) to saveAsDraft
        }
    }

    val filteredProducts = remember(activeProducts, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) activeProducts
        else activeProducts.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.sku.contains(q, ignoreCase = true) ||
                it.barcode.contains(q, ignoreCase = true) ||
                it.hsnSacCode.contains(q, ignoreCase = true)
        }
    }

    val catalogPane: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top search + barcode scan + doc type
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (data.isDemoMode) {
                    DemoModeBanner(onExitDemo = onExitDemoMode)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search name, SKU, barcode, HSN...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search catalog") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pos_search_input")
                    )
                    OutlinedButton(
                        onClick = { showScanner = true },
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("pos_scan_barcode_btn")
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan barcode", modifier = Modifier.size(20.dp))
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(InvoiceType.TAX_INVOICE, InvoiceType.POS_RECEIPT, InvoiceType.BILL_OF_SUPPLY).forEach { t ->
                        FilterChip(
                            selected = docType == t,
                            onClick = { docType = t },
                            label = { Text(t.label) }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filteredProducts.isEmpty()) {
                    item {
                        VyaparEmptyState(
                            icon = Icons.Outlined.AddShoppingCart,
                            title = "No matching items",
                            message = "Try another name/SKU or scan a barcode."
                        )
                    }
                } else {
                    items(filteredProducts, key = { it.id.ifBlank { it.sku.ifBlank { it.name } } }) { prod ->
                        val inCartQty = cartItems.filter { it.productId == prod.id }.sumOf { it.quantityMillis }
                        val lowStock = prod.stockQuantityMillis <= prod.reorderLevelMillis
                        VyaparCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { addProductToCart(prod) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = prod.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "SKU ${prod.sku} • Stock ${prod.stockQuantityMillis / 1000L} ${prod.unit} • GST ${prod.gstRatePercent}%",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (lowStock) semantic.warning else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = FinancialCalculator.formatInrPaise(prod.sellingPricePaise),
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
                                    )
                                    if (inCartQty > 0L) {
                                        StatusPill(
                                            text = "IN CART: ${inCartQty / 1000L}",
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Text(
                                            text = "+ Add",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val cartAndCheckoutPane: @Composable () -> Unit = {
        val scroll = rememberScrollState()
        val selectedPosState = IndianStates.findByCode(placeOfSupplyState) ?: IndianStates.all.first()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Customer & Place of Supply card
            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Customer & Place of Supply", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(
                        onClick = { showAddCustomer = true },
                        modifier = Modifier.testTag("pos_add_customer_btn")
                    ) {
                        Icon(Icons.Outlined.PersonAdd, contentDescription = "New customer", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("New")
                    }
                }
                Spacer(Modifier.height(8.dp))
                ExposedDropdownMenuBox(
                    expanded = customerExpanded,
                    onExpandedChange = { customerExpanded = !customerExpanded }
                ) {
                    OutlinedTextField(
                        value = customerName,
                        onValueChange = {
                            customerName = it
                            selectedPartyId = ""
                        },
                        label = { Text("Customer") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = customerExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryEditable)
                            .fillMaxWidth(),
                        singleLine = true
                    )
                    ExposedDropdownMenu(
                        expanded = customerExpanded,
                        onDismissRequest = { customerExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Walk-in Retail (${business.stateName})") },
                            onClick = {
                                selectedPartyId = "walk_in"
                                customerName = "Walk-in Retail"
                                customerGstin = ""
                                placeOfSupplyState = business.stateCode
                                customerExpanded = false
                            }
                        )
                        customers.forEach { party ->
                            DropdownMenuItem(
                                text = { Text("${party.name} (${party.stateCode}${party.gstin?.let { " • $it" }.orEmpty()})") },
                                onClick = {
                                    selectedPartyId = party.id
                                    customerName = party.name
                                    customerGstin = party.gstin.orEmpty()
                                    placeOfSupplyState = party.stateCode
                                    customerExpanded = false
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExposedDropdownMenuBox(
                        expanded = posStateExpanded,
                        onExpandedChange = { posStateExpanded = !posStateExpanded },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = "${selectedPosState.code} • ${selectedPosState.name}",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Place of Supply") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = posStateExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = posStateExpanded,
                            onDismissRequest = { posStateExpanded = false }
                        ) {
                            IndianStates.all.forEach { st ->
                                DropdownMenuItem(
                                    text = { Text("${st.name} (${st.code})") },
                                    onClick = {
                                        placeOfSupplyState = st.code
                                        posStateExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = customerGstin,
                        onValueChange = { raw ->
                            customerGstin = raw.uppercase()
                            val check = GstCalculator.validateGstin(customerGstin)
                            if (check.isValid && check.stateCode != null) {
                                placeOfSupplyState = check.stateCode
                            }
                        },
                        label = { Text("Customer GSTIN") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Supply Rule: ${gstComputation.supplyType.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Cart items
            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                Text("Cart Items (${cartItems.size})", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                if (cartItems.isEmpty()) {
                    Text(
                        text = "Tap any product from the catalog or scan a barcode to start billing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    cartItems.forEachIndexed { idx, item ->
                        val lineCalc = gstComputation.lines.getOrNull(idx)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.productName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    val sub = buildString {
                                        append(FinancialCalculator.formatInrPaise(item.unitPricePaise))
                                        append("/${item.unit}")
                                        if (item.supplyCategory != TaxSupplyCategory.TAXABLE) {
                                            append(" • ${item.supplyCategory.label}")
                                        } else {
                                            append(" • GST ${item.gstRatePercent}%")
                                        }
                                        if (item.discountPercent > 0.0) append(" • -${item.discountPercent}%")
                                        if (item.discountPaise > 0L) append(" • -${FinancialCalculator.formatInrPaise(item.discountPaise)}")
                                    }
                                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { editingCartItem = item }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Configure ${item.productName}", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { stepQuantity(item.lineKey, -item.quantityMillis) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ${item.productName}", modifier = Modifier.size(18.dp), tint = semantic.loss)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { stepQuantity(item.lineKey, -1000L) }) {
                                        Icon(Icons.Outlined.Remove, contentDescription = "Decrease qty", modifier = Modifier.size(18.dp))
                                    }
                                    Text(
                                        text = "${BigDecimal(item.quantityMillis).divide(BigDecimal(1000), 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()} ${item.unit}",
                                        style = VyaparMonoStyle.merge(MaterialTheme.typography.bodyMedium)
                                    )
                                    IconButton(onClick = { stepQuantity(item.lineKey, 1000L) }) {
                                        Icon(Icons.Outlined.Add, contentDescription = "Increase qty", modifier = Modifier.size(18.dp))
                                    }
                                }
                                Text(
                                    text = FinancialCalculator.formatInrPaise(lineCalc?.lineTotalPaise ?: 0L),
                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall)
                                )
                            }
                        }
                        if (idx < cartItems.lastIndex) HorizontalDivider()
                    }
                }
            }

            // Invoice Discounts, Round-Off, and Live Tax Summary
            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                Text("Discounts & GST Summary", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = invDiscountPctText,
                        onValueChange = { invDiscountPctText = it },
                        label = { Text("Invoice Disc %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = invDiscountFlatText,
                        onValueChange = { invDiscountFlatText = it },
                        label = { Text("Invoice Disc (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Round off to nearest ₹", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enableRoundOff, onCheckedChange = { enableRoundOff = it })
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                PosSummaryRow("Taxable Value", FinancialCalculator.formatInrPaise(gstComputation.taxableTotalPaise))
                if (gstComputation.discountTotalPaise > 0L) {
                    PosSummaryRow("Total Discounts", "-${FinancialCalculator.formatInrPaise(gstComputation.discountTotalPaise)}")
                }
                if (gstComputation.cgstTotalPaise > 0L) PosSummaryRow("CGST", FinancialCalculator.formatInrPaise(gstComputation.cgstTotalPaise))
                if (gstComputation.sgstTotalPaise > 0L) PosSummaryRow("SGST", FinancialCalculator.formatInrPaise(gstComputation.sgstTotalPaise))
                if (gstComputation.utgstTotalPaise > 0L) PosSummaryRow("UTGST", FinancialCalculator.formatInrPaise(gstComputation.utgstTotalPaise))
                if (gstComputation.igstTotalPaise > 0L) PosSummaryRow("IGST", FinancialCalculator.formatInrPaise(gstComputation.igstTotalPaise))
                if (gstComputation.roundOffPaise != 0L) {
                    val sign = if (gstComputation.roundOffPaise > 0L) "+" else "-"
                    PosSummaryRow("Round-Off", "$sign${FinancialCalculator.formatInrPaise(kotlin.math.abs(gstComputation.roundOffPaise))}")
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Grand Total", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = FinancialCalculator.formatInrPaise(grandTotalPaise),
                        style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "Engine ${gstComputation.taxEngineVersion} • Local GST calc; manual GSTN filing",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Payment & Save Actions
            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                Text("Payment Mode", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PaymentMode.entries.forEach { mode ->
                        FilterChip(
                            selected = paymentMode == mode,
                            onClick = { paymentMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }
                if (paymentMode != PaymentMode.CREDIT) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Collect full payment (${FinancialCalculator.formatInrPaise(grandTotalPaise)})", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = paidFull, onCheckedChange = { paidFull = it })
                    }
                    if (!paidFull) {
                        OutlinedTextField(
                            value = partialPaidText,
                            onValueChange = { partialPaidText = it },
                            label = { Text("Amount Paid Now (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (balancePaise > 0L) {
                    Text(
                        text = "Credit / Balance Due: ${FinancialCalculator.formatInrPaise(balancePaise)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.warning
                    )
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Invoice Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { submitBill(saveAsDraft = true) },
                        enabled = !isMutating && cartItems.isNotEmpty() && !data.isDemoMode,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pos_save_draft_btn")
                    ) {
                        Text("Save Draft")
                    }
                    Button(
                        onClick = { submitBill(saveAsDraft = false) },
                        enabled = !isMutating && cartItems.isNotEmpty() && !data.isDemoMode,
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("pos_finalize_btn")
                    ) {
                        Text("Finalize Bill")
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(0.52f).fillMaxHeight()) {
                    catalogPane()
                }
                Box(modifier = Modifier.weight(0.48f).fillMaxHeight()) {
                    cartAndCheckoutPane()
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                TabRow(selectedTabIndex = compactTab) {
                    Tab(
                        selected = compactTab == 0,
                        onClick = { compactTab = 0 },
                        text = { Text("Catalog (${filteredProducts.size})") }
                    )
                    Tab(
                        selected = compactTab == 1,
                        onClick = { compactTab = 1 },
                        text = { Text("Cart (${cartItems.size}) • ${FinancialCalculator.formatInrCompact(grandTotalPaise)}") }
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (compactTab == 0) catalogPane() else cartAndCheckoutPane()
                }
                if (compactTab == 0 && cartItems.isNotEmpty()) {
                    Surface(
                        tonalElevation = 3.dp,
                        shadowElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("${cartItems.size} items in bill", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    FinancialCalculator.formatInrPaise(grandTotalPaise),
                                    style = VyaparMonoStyle.merge(MaterialTheme.typography.titleMedium),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Button(onClick = { compactTab = 1 }) {
                                Text("Checkout")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showScanner) {
        CameraBarcodeScannerDialog(
            title = "Scan Barcode to Add Item",
            onDismiss = { showScanner = false },
            onBarcodeDetected = { code ->
                showScanner = false
                val match = activeProducts.firstOrNull {
                    it.barcode.equals(code, ignoreCase = true) || it.sku.equals(code, ignoreCase = true)
                }
                if (match != null) {
                    addProductToCart(match)
                    onNotify("Added ${match.name} to bill.", false)
                } else {
                    onNotify("No active product matches '$code'.", true)
                }
            }
        )
    }

    if (showAddCustomer) {
        PosQuickCustomerDialog(
            defaultStateCode = business.stateCode,
            onDismiss = { showAddCustomer = false },
            onSubmit = { party ->
                onCreateCustomer(party) { created ->
                    selectedPartyId = created.id
                    customerName = created.name
                    customerGstin = created.gstin.orEmpty()
                    placeOfSupplyState = created.stateCode
                    showAddCustomer = false
                }
            }
        )
    }

    editingCartItem?.let { editing ->
        PosCartLineConfigDialog(
            item = editing,
            gstRegistered = business.gstRegistered,
            isBillOfSupply = isBillOfSupply,
            onDismiss = { editingCartItem = null },
            onSave = { updated ->
                cartItems = cartItems.map { if (it.lineKey == updated.lineKey) updated else it }
                editingCartItem = null
            },
            onRemove = {
                cartItems = cartItems.filterNot { it.lineKey == editing.lineKey }
                editingCartItem = null
            }
        )
    }

    completedReceipt?.let { (inv, isDraft) ->
        PosFinalizedReceiptDialog(
            invoiceNumber = inv.invoiceNumber,
            isDraft = isDraft,
            onPrint = {
                val party = customers.firstOrNull { it.id == inv.partyId }
                val started = InvoicePdfUtility.printInvoice(context, business, inv, party)
                if (!started) onNotify("Print service unavailable on this device.", true)
            },
            onSharePdf = {
                val party = customers.firstOrNull { it.id == inv.partyId }
                InvoicePdfUtility.shareInvoicePdf(context, business, inv, party).onFailure {
                    onNotify(it.localizedMessage ?: "Failed to share PDF.", true)
                }
            },
            onSavePdf = {
                createPdfLauncher.launch(InvoicePdfUtility.suggestedPdfFilename(inv))
            },
            onViewDetails = {
                completedReceipt = null
                onOpenInvoiceDetail(inv)
            },
            onNewBill = {
                completedReceipt = null
                loadedDraftId = ""
                cartItems = emptyList()
                invDiscountPctText = ""
                invDiscountFlatText = ""
                partialPaidText = ""
                notes = ""
            },
            onDoneToSales = {
                completedReceipt = null
                onExitToSales()
            }
        )
    }
}

@Composable
private fun PosSummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = VyaparMonoStyle.merge(MaterialTheme.typography.bodySmall))
    }
}
