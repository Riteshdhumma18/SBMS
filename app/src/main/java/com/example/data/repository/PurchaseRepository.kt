package com.example.data.repository

import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.data.model.BranchLocation
import com.example.data.model.InputTaxCreditRecord
import com.example.data.model.Invoice
import com.example.data.model.InvoiceAuditAction
import com.example.data.model.InvoiceAuditLog
import com.example.data.model.InvoiceCounter
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.ItcRecordType
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.StockLockRecord
import com.example.data.model.StockMovement
import com.example.data.model.StockMovementType
import com.example.data.model.StockReferenceType
import com.example.domain.inventory.InventoryCostingEngine
import com.example.domain.purchase.PurchaseDomainEngine
import com.example.domain.tax.InvoiceNumberGenerator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Atomic transactional repository for Purchase Orders, finalized Purchase Bills,
 * Purchase Returns (Debit Notes), Supplier Payments, separate ITC ledger records,
 * and duplicate-transaction idempotency locks.
 */
class PurchaseRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "User must be signed in with Google before saving purchase records."
        }
        return uid
    }

    private fun resolveMembers(uid: String, memberUids: List<String>): List<String> =
        (memberUids + uid).filter { it.isNotBlank() }.distinct().take(50)

    /**
     * Atomically creates a Purchase Order or finalizes a Purchase Bill.
     * - Prevents duplicate submissions using `stock_locks/{idempotencyKey}` AND
     *   `stock_locks/{supplierId}_{normalizedSupplierInvoiceNumber}`.
     * - On finalized Purchase Bill: increases product stock, updates WAC/FIFO purchase cost,
     *   logs stock_movements (`PURCHASE`), increments supplier balance, records a separate
     *   `input_tax_records` entry, records `payment_transactions` (`OUTFLOW`) if paid > 0,
     *   writes immutable audit logs, and marks any linked Purchase Order as converted (`PAID`).
     */
    suspend fun saveOrFinalizePurchase(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        invoice: Invoice,
        basePrefix: String,
        financialYearStartMonth: Int,
        idempotencyKey: String,
        convertFromPoId: String? = null
    ): Result<Pair<String, String>> {
        val bizRef = db.collection("businesses").document(businessId)
        val isPo = invoice.parsedType == InvoiceType.PURCHASE_ORDER
        val isBill = invoice.parsedType == InvoiceType.PURCHASE_BILL
        require(isPo || isBill) { "Unsupported purchase document type." }

        val docRef = bizRef.collection("invoices").document()
        return try {
            val uid = requireUserId()
            if (invoice.partyName.trim().length !in 1..150) {
                return Result.failure(IllegalArgumentException("Select a valid supplier."))
            }
            if (invoice.lineItems.isEmpty()) {
                return Result.failure(IllegalArgumentException("Add at least one product line item."))
            }
            val cleanSupplierInv = invoice.supplierInvoiceNumber?.trim().orEmpty()
            if (isBill && cleanSupplierInv.isEmpty()) {
                return Result.failure(IllegalArgumentException("Supplier invoice number is required to finalize a purchase bill."))
            }
            val effectiveKey = idempotencyKey.trim().ifBlank { invoice.idempotencyKey.orEmpty().trim() }
            if (effectiveKey.isEmpty()) {
                return Result.failure(IllegalArgumentException("Missing idempotency token. Reopen the purchase form and try again."))
            }

            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val effectiveDate = invoice.invoiceDateMillis?.takeIf { it > 0L } ?: now
            val fyCode = InvoiceNumberGenerator.computeFinancialYearCode(effectiveDate, financialYearStartMonth)

            val counterId = InvoiceNumberGenerator.counterDocumentId(basePrefix, fyCode, invoice.parsedType)
            val counterRef = bizRef.collection("invoice_counters").document(counterId)

            val txLockId = PurchaseDomainEngine.purchaseTxLockId(effectiveKey)
            val txLockRef = bizRef.collection("stock_locks").document(txLockId)
            val supplierInvLockRef = if (isBill && cleanSupplierInv.isNotEmpty()) {
                bizRef.collection("stock_locks").document(
                    PurchaseDomainEngine.supplierInvoiceLockId(invoice.partyId, cleanSupplierInv)
                )
            } else null

            val poRef = convertFromPoId?.takeIf { it.isNotBlank() && isBill }?.let {
                bizRef.collection("invoices").document(it)
            }
            val partyRef = invoice.partyId.takeIf { it.isNotBlank() }?.let {
                bizRef.collection("parties").document(it)
            }

            val stockDeltaByProduct = if (isBill) {
                invoice.lineItems
                    .filter { it.productId.isNotBlank() && it.quantityMillis > 0L }
                    .groupBy { it.productId }
                    .mapValues { (_, lines) -> lines.sumOf { it.quantityMillis } }
            } else emptyMap()

            val lineCostByProduct = invoice.lineItems
                .filter { it.productId.isNotBlank() && it.quantityMillis > 0L && it.taxablePaise > 0L }
                .groupBy { it.productId }
                .mapValues { (_, lines) ->
                    val totalTaxable = lines.sumOf { it.taxablePaise }
                    val totalQty = lines.sumOf { it.quantityMillis }
                    BigDecimal(totalTaxable)
                        .multiply(BigDecimal(1000))
                        .divide(BigDecimal(totalQty), 0, RoundingMode.HALF_UP)
                        .min(BigDecimal.valueOf(Long.MAX_VALUE))
                        .toLong()
                }

            val assignedNumber = db.runTransaction { tx ->
                // 1. ALL reads before any writes
                if (tx.get(txLockRef).exists()) {
                    throw IllegalStateException("Duplicate purchase transaction blocked. This entry was already submitted.")
                }
                if (supplierInvLockRef != null && tx.get(supplierInvLockRef).exists()) {
                    throw IllegalStateException(
                        "Duplicate supplier invoice '$cleanSupplierInv' for ${invoice.partyName}. Purchase bill already recorded."
                    )
                }

                val counterSnap = tx.get(counterRef)
                val seq = if (counterSnap.exists()) counterSnap.getLong("nextSeq") ?: 1L else 1L
                val number = InvoiceNumberGenerator.formatInvoiceNumber(
                    basePrefix = basePrefix,
                    financialYearCode = fyCode,
                    sequenceNumber = seq,
                    invoiceType = invoice.parsedType
                )

                val poSnap = poRef?.let { tx.get(it) }
                val sourcePo = poSnap?.toObject(Invoice::class.java)
                if (poRef != null && (poSnap == null || !poSnap.exists() || sourcePo == null)) {
                    throw IllegalStateException("Source purchase order no longer exists.")
                }
                if (sourcePo != null && !PurchaseDomainEngine.canConvertPurchaseOrder(sourcePo)) {
                    throw IllegalStateException("Purchase Order ${sourcePo.invoiceNumber} has already been converted or cancelled.")
                }

                val partySnap = partyRef?.let { tx.get(it) }

                val preparedStock = stockDeltaByProduct.mapNotNull { (productId, addQty) ->
                    val pRef = bizRef.collection("products").document(productId)
                    val snap = tx.get(pRef)
                    if (!snap.exists()) null else {
                        val prod = snap.toObject(Product::class.java) ?: return@mapNotNull null
                        val prevStock = prod.stockQuantityMillis.coerceAtLeast(0L)
                        val branchMap = prod.effectiveBranchStock(BranchLocation.DEFAULT_MAIN_BRANCH_ID).toMutableMap()
                        val mainBefore = branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] ?: 0L
                        val strategy = InventoryCostingEngine.strategyFor(prod.parsedCostingMethod)
                        val unitCost = lineCostByProduct[productId] ?: prod.purchasePricePaise
                        val outcome = strategy.applyInward(
                            currentStockMillis = prevStock,
                            currentWacPaise = prod.purchasePricePaise,
                            currentLots = prod.fifoLots,
                            addedQtyMillis = addQty,
                            unitCostPaise = unitCost,
                            timestampMillis = effectiveDate,
                            referenceId = number
                        )
                        branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] = mainBefore + (outcome.newStockMillis - prevStock)
                        Triple(pRef, prod, Triple(outcome, branchMap, unitCost))
                    }
                }

                // 2. Compute settlement & ITC
                val resolvedPaid = if (isPo || invoice.parsedPaymentMethod == PaymentMode.CREDIT) {
                    0L
                } else {
                    invoice.paidAmountPaise.coerceIn(0L, invoice.grandTotalPaise)
                }
                val resolvedStatus = when {
                    isPo -> InvoiceStatus.ISSUED
                    resolvedPaid >= invoice.grandTotalPaise && invoice.grandTotalPaise > 0L -> InvoiceStatus.PAID
                    resolvedPaid > 0L -> InvoiceStatus.PARTIALLY_PAID
                    else -> InvoiceStatus.ISSUED
                }
                val outstanding = (invoice.grandTotalPaise - resolvedPaid).coerceAtLeast(0L)

                val itcCgst = if (isBill && invoice.itcEligible) invoice.cgstTotalPaise else 0L
                val itcSgst = if (isBill && invoice.itcEligible) invoice.sgstTotalPaise else 0L
                val itcUtgst = if (isBill && invoice.itcEligible) invoice.utgstTotalPaise else 0L
                val itcIgst = if (isBill && invoice.itcEligible) invoice.igstTotalPaise else 0L
                val itcCess = if (isBill && invoice.itcEligible) invoice.cessTotalPaise else 0L
                val totalItc = itcCgst + itcSgst + itcUtgst + itcIgst + itcCess

                val savedInvoice = invoice.copy(
                    invoiceNumber = number,
                    status = resolvedStatus.name,
                    paidAmountPaise = resolvedPaid,
                    financialYearCode = fyCode,
                    invoiceDateMillis = effectiveDate,
                    supplierInvoiceNumber = cleanSupplierInv.ifBlank { null },
                    purchaseOrderId = sourcePo?.id ?: invoice.purchaseOrderId,
                    purchaseOrderNumber = sourcePo?.invoiceNumber ?: invoice.purchaseOrderNumber,
                    itcCgstPaise = itcCgst,
                    itcSgstPaise = itcSgst,
                    itcUtgstPaise = itcUtgst,
                    itcIgstPaise = itcIgst,
                    itcCessPaise = itcCess,
                    idempotencyKey = effectiveKey
                )

                // 3. Execute ALL writes atomically
                tx.set(docRef, savedInvoice.toCreateMap(uid, businessId, members))

                // Idempotency lock (always) + supplier invoice uniqueness lock (for finalized bills)
                tx.set(
                    txLockRef,
                    StockLockRecord.toCreateMap(
                        businessId = businessId,
                        memberUids = members,
                        actorUid = uid,
                        referenceId = docRef.id,
                        movementType = invoice.invoiceType
                    )
                )
                if (supplierInvLockRef != null) {
                    tx.set(
                        supplierInvLockRef,
                        StockLockRecord.toCreateMap(
                            businessId = businessId,
                            memberUids = members,
                            actorUid = uid,
                            referenceId = docRef.id,
                            movementType = "SUPPLIER_INVOICE"
                        )
                    )
                }

                // Counter update
                val seriesPrefix = InvoiceNumberGenerator.resolveSeriesPrefix(basePrefix, invoice.parsedType)
                if (counterSnap.exists()) {
                    tx.update(
                        counterRef,
                        mapOf(
                            "memberUids" to members,
                            "nextSeq" to (seq + 1L),
                            "updatedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        counterRef,
                        InvoiceCounter.buildCounterMap(
                            businessId = businessId,
                            members = members,
                            prefix = seriesPrefix,
                            financialYearCode = fyCode,
                            nextSeq = seq + 1L,
                            actorUid = uid
                        )
                    )
                }

                // Mark source PO as converted (PAID status stops open PO count)
                if (poRef != null && sourcePo != null) {
                    tx.update(
                        poRef,
                        mapOf(
                            "status" to InvoiceStatus.PAID.name,
                            "notes" to "Converted to Purchase Bill $number".take(500),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val poAuditRef = bizRef.collection("invoice_audit_logs").document()
                    tx.set(
                        poAuditRef,
                        InvoiceAuditLog(
                            invoiceId = sourcePo.id,
                            invoiceNumber = sourcePo.invoiceNumber,
                            action = InvoiceAuditAction.PO_CONVERTED.name,
                            summary = "Converted to finalized bill $number (Sup Inv: $cleanSupplierInv)",
                            actorUid = uid,
                            actorName = actorName,
                            eventDateMillis = now
                        ).toCreateMap(uid, businessId, members, uid)
                    )
                }

                // Inventory integration, cost update & stock movements
                preparedStock.forEach { (pRef, prod, triple) ->
                    val (outcome, branchMap, unitCost) = triple
                    val prevStock = prod.stockQuantityMillis.coerceAtLeast(0L)
                    tx.update(
                        pRef,
                        mapOf(
                            "stockQuantityMillis" to outcome.newStockMillis,
                            "branchStockMillis" to branchMap,
                            "purchasePricePaise" to outcome.newWeightedAvgCostPaise,
                            "fifoLots" to outcome.updatedFifoLots.map { it.toMap() },
                            "lastRestockedAtMillis" to now,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val movRef = bizRef.collection("stock_movements").document()
                    val mov = StockMovement(
                        productId = prod.id,
                        productName = prod.name,
                        sku = prod.sku,
                        barcode = prod.barcode,
                        movementType = StockMovementType.PURCHASE.name,
                        quantityDeltaMillis = outcome.newStockMillis - prevStock,
                        previousStockMillis = prevStock,
                        newStockMillis = outcome.newStockMillis,
                        unitCostPaise = unitCost,
                        weightedAvgCostAfterPaise = outcome.newWeightedAvgCostPaise,
                        branchId = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
                        branchName = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
                        referenceType = StockReferenceType.INVOICE.name,
                        referenceId = number,
                        idempotencyKey = txLockId,
                        notes = "Purchase $cleanSupplierInv • ${invoice.partyName}".take(500),
                        movementDateMillis = effectiveDate
                    )
                    tx.set(movRef, mov.toCreateMap(uid, businessId, members, uid))
                }

                // Update supplier payable balance atomically
                if (isBill && partyRef != null && partySnap != null && partySnap.exists() && outstanding > 0L) {
                    val curBal = partySnap.getLong("currentBalancePaise") ?: 0L
                    tx.update(
                        partyRef,
                        mapOf(
                            "currentBalancePaise" to (curBal + outstanding),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                // Separate immutable Input Tax Credit (ITC) ledger entry
                if (isBill && invoice.totalGstPaise > 0L) {
                    val itcRef = bizRef.collection("input_tax_records").document()
                    val recType = if (invoice.itcEligible) ItcRecordType.PURCHASE_ITC else ItcRecordType.INELIGIBLE
                    val itcRecord = InputTaxCreditRecord(
                        invoiceId = docRef.id,
                        invoiceNumber = number,
                        supplierInvoiceNumber = cleanSupplierInv.ifBlank { null },
                        supplierId = invoice.partyId,
                        supplierName = invoice.partyName,
                        supplierGstin = invoice.customerGstin,
                        recordType = recType.name,
                        supplyType = invoice.supplyType,
                        taxableValuePaise = invoice.taxableTotalPaise,
                        cgstPaise = invoice.cgstTotalPaise,
                        sgstPaise = invoice.sgstTotalPaise,
                        utgstPaise = invoice.utgstTotalPaise,
                        igstPaise = invoice.igstTotalPaise,
                        cessPaise = invoice.cessTotalPaise,
                        totalItcPaise = if (invoice.itcEligible) totalItc else invoice.totalGstPaise,
                        itcEligible = invoice.itcEligible,
                        financialYearCode = fyCode,
                        invoiceDateMillis = effectiveDate,
                        actorUid = uid
                    )
                    tx.set(itcRef, itcRecord.toCreateMap(uid, businessId, members, uid))
                }

                // Immediate full/partial supplier payout entry
                if (isBill && resolvedPaid > 0L && invoice.parsedPaymentMethod != PaymentMode.CREDIT) {
                    val payRef = bizRef.collection("payment_transactions").document()
                    val payout = PaymentTransaction(
                        invoiceId = docRef.id,
                        invoiceNumber = number,
                        invoiceType = InvoiceType.PURCHASE_BILL.name,
                        partyId = invoice.partyId,
                        partyName = invoice.partyName,
                        direction = PaymentDirection.OUTFLOW.name,
                        paymentMode = invoice.parsedPaymentMethod.name,
                        amountPaise = resolvedPaid,
                        referenceNumber = cleanSupplierInv.ifBlank { null },
                        notes = "Initial payment on purchase bill $number",
                        actorUid = uid,
                        paymentDateMillis = effectiveDate
                    )
                    tx.set(payRef, payout.toCreateMap(uid, businessId, members, uid))
                }

                // Immutable audit trail entry
                val auditRef = bizRef.collection("invoice_audit_logs").document()
                val auditAction = if (isPo) InvoiceAuditAction.PO_CREATED else InvoiceAuditAction.PURCHASE_FINALIZED
                val summaryText = if (isPo) {
                    "Purchase Order created for ${invoice.partyName} (${invoice.lineItems.size} items)"
                } else {
                    "Purchase finalized (Sup Inv: $cleanSupplierInv, Paid: ₹${resolvedPaid / 100.0}, ITC: ₹${totalItc / 100.0})"
                }
                tx.set(
                    auditRef,
                    InvoiceAuditLog(
                        invoiceId = docRef.id,
                        invoiceNumber = number,
                        action = auditAction.name,
                        summary = summaryText.take(400),
                        actorUid = uid,
                        actorName = actorName,
                        eventDateMillis = now
                    ).toCreateMap(uid, businessId, members, uid)
                )

                number
            }.await()

            Result.success(docRef.id to assignedNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Atomically issues a Debit Note (Purchase Return) against a finalized Purchase Bill:
     * decreases inventory, logs PURCHASE_RETURN stock movements, reverses ITC in a separate
     * `input_tax_records` entry, adjusts supplier balance, and writes audit trail entries.
     */
    suspend fun issueDebitNotePurchaseReturn(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        originalBill: Invoice,
        returnedLines: List<InvoiceLineRecord>,
        refundReceivedPaise: Long,
        refundMode: PaymentMode,
        basePrefix: String,
        financialYearStartMonth: Int,
        idempotencyKey: String,
        reasonNotes: String? = null
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val dnRef = bizRef.collection("invoices").document()
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && originalBill.id.isNotBlank()) { "Original purchase bill is required." }
            if (originalBill.parsedType != InvoiceType.PURCHASE_BILL || !originalBill.isFinalized) {
                return Result.failure(IllegalArgumentException("Only finalized purchase bills can have purchase returns."))
            }
            if (returnedLines.isEmpty()) {
                return Result.failure(IllegalArgumentException("Select at least one line item to return."))
            }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val fyCode = InvoiceNumberGenerator.computeFinancialYearCode(now, financialYearStartMonth)
            val counterId = InvoiceNumberGenerator.counterDocumentId(basePrefix, fyCode, InvoiceType.DEBIT_NOTE)
            val counterRef = bizRef.collection("invoice_counters").document(counterId)
            val lockId = PurchaseDomainEngine.purchaseTxLockId(idempotencyKey.ifBlank { dnRef.id })
            val lockRef = bizRef.collection("stock_locks").document(lockId)
            val partyRef = originalBill.partyId.takeIf { it.isNotBlank() }?.let {
                bizRef.collection("parties").document(it)
            }

            val taxableTotal = returnedLines.sumOf { it.taxablePaise }
            val cgstTotal = returnedLines.sumOf { it.cgstPaise }
            val sgstTotal = returnedLines.sumOf { it.sgstPaise }
            val utgstTotal = returnedLines.sumOf { it.utgstPaise }
            val igstTotal = returnedLines.sumOf { it.igstPaise }
            val cessTotal = returnedLines.sumOf { it.cessPaise }
            val grandTotal = returnedLines.sumOf { it.effectiveLineTotalPaise }
            val totalTax = cgstTotal + sgstTotal + utgstTotal + igstTotal + cessTotal
            val safeRefund = if (refundMode == PaymentMode.CREDIT) 0L else refundReceivedPaise.coerceIn(0L, grandTotal)
            val balanceReduction = (grandTotal - safeRefund).coerceAtLeast(0L)
            val dnStatus = when {
                safeRefund >= grandTotal && grandTotal > 0L -> InvoiceStatus.PAID
                safeRefund > 0L -> InvoiceStatus.PARTIALLY_PAID
                else -> InvoiceStatus.ISSUED
            }

            val stockDeductMap = returnedLines
                .filter { it.productId.isNotBlank() && it.quantityMillis > 0L }
                .groupBy { it.productId }
                .mapValues { (_, list) -> list.sumOf { it.quantityMillis } }

            val assignedNumber = db.runTransaction { tx ->
                // Reads first
                if (tx.get(lockRef).exists()) {
                    throw IllegalStateException("Duplicate purchase return blocked.")
                }
                val counterSnap = tx.get(counterRef)
                val seq = if (counterSnap.exists()) counterSnap.getLong("nextSeq") ?: 1L else 1L
                val dnNumber = InvoiceNumberGenerator.formatInvoiceNumber(
                    basePrefix = basePrefix,
                    financialYearCode = fyCode,
                    sequenceNumber = seq,
                    invoiceType = InvoiceType.DEBIT_NOTE
                )
                val partySnap = partyRef?.let { tx.get(it) }

                val productPrep = stockDeductMap.mapNotNull { (productId, removeQty) ->
                    val pRef = bizRef.collection("products").document(productId)
                    val snap = tx.get(pRef)
                    if (!snap.exists()) null else {
                        val prod = snap.toObject(Product::class.java) ?: return@mapNotNull null
                        val prev = prod.stockQuantityMillis.coerceAtLeast(0L)
                        val clampedRemove = removeQty.coerceAtMost(prev)
                        if (clampedRemove <= 0L) null else {
                            val branchMap = prod.effectiveBranchStock(BranchLocation.DEFAULT_MAIN_BRANCH_ID).toMutableMap()
                            val mainBefore = branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] ?: 0L
                            val strategy = InventoryCostingEngine.strategyFor(prod.parsedCostingMethod)
                            val outcome = strategy.applyOutward(
                                currentStockMillis = prev,
                                currentWacPaise = prod.purchasePricePaise,
                                currentLots = prod.fifoLots,
                                removedQtyMillis = clampedRemove
                            )
                            branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] =
                                (mainBefore - (prev - outcome.newStockMillis)).coerceAtLeast(0L)
                            Triple(pRef, prod, outcome to branchMap)
                        }
                    }
                }

                val debitNote = Invoice(
                    invoiceNumber = dnNumber,
                    invoiceType = InvoiceType.DEBIT_NOTE.name,
                    partyId = originalBill.partyId,
                    partyName = originalBill.partyName,
                    placeOfSupplyStateCode = originalBill.placeOfSupplyStateCode,
                    supplyType = originalBill.supplyType,
                    status = dnStatus.name,
                    taxableTotalPaise = taxableTotal,
                    cgstTotalPaise = cgstTotal,
                    sgstTotalPaise = sgstTotal,
                    utgstTotalPaise = utgstTotal,
                    igstTotalPaise = igstTotal,
                    cessTotalPaise = cessTotal,
                    grandTotalPaise = grandTotal,
                    paidAmountPaise = safeRefund,
                    itemCount = returnedLines.size.toLong(),
                    invoiceDateMillis = now,
                    lineItems = returnedLines,
                    notes = reasonNotes?.trim()?.takeIf { it.isNotEmpty() } ?: "Purchase Return against ${originalBill.invoiceNumber}",
                    businessName = originalBill.businessName,
                    businessAddress = originalBill.businessAddress,
                    businessGstin = originalBill.businessGstin,
                    customerGstin = originalBill.customerGstin,
                    supplierInvoiceNumber = originalBill.supplierInvoiceNumber,
                    paymentMethod = refundMode.name,
                    originalInvoiceId = originalBill.id,
                    originalInvoiceNumber = originalBill.invoiceNumber,
                    itcEligible = originalBill.itcEligible,
                    itcCgstPaise = if (originalBill.itcEligible) cgstTotal else 0L,
                    itcSgstPaise = if (originalBill.itcEligible) sgstTotal else 0L,
                    itcUtgstPaise = if (originalBill.itcEligible) utgstTotal else 0L,
                    itcIgstPaise = if (originalBill.itcEligible) igstTotal else 0L,
                    itcCessPaise = if (originalBill.itcEligible) cessTotal else 0L,
                    idempotencyKey = lockId,
                    taxEngineVersion = originalBill.taxEngineVersion,
                    financialYearCode = fyCode
                )

                // Writes
                tx.set(dnRef, debitNote.toCreateMap(uid, businessId, members))
                tx.set(
                    lockRef,
                    StockLockRecord.toCreateMap(
                        businessId = businessId,
                        memberUids = members,
                        actorUid = uid,
                        referenceId = dnRef.id,
                        movementType = StockMovementType.PURCHASE_RETURN.name
                    )
                )

                val dnSeries = InvoiceNumberGenerator.resolveSeriesPrefix(basePrefix, InvoiceType.DEBIT_NOTE)
                if (counterSnap.exists()) {
                    tx.update(
                        counterRef,
                        mapOf(
                            "memberUids" to members,
                            "nextSeq" to (seq + 1L),
                            "updatedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        counterRef,
                        InvoiceCounter.buildCounterMap(
                            businessId = businessId,
                            members = members,
                            prefix = dnSeries,
                            financialYearCode = fyCode,
                            nextSeq = seq + 1L,
                            actorUid = uid
                        )
                    )
                }

                productPrep.forEach { (pRef, prod, outcomePair) ->
                    val (outcome, branchMap) = outcomePair
                    val prev = prod.stockQuantityMillis.coerceAtLeast(0L)
                    tx.update(
                        pRef,
                        mapOf(
                            "stockQuantityMillis" to outcome.newStockMillis,
                            "branchStockMillis" to branchMap,
                            "fifoLots" to outcome.updatedFifoLots.map { it.toMap() },
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val movRef = bizRef.collection("stock_movements").document()
                    tx.set(
                        movRef,
                        StockMovement(
                            productId = prod.id,
                            productName = prod.name,
                            sku = prod.sku,
                            barcode = prod.barcode,
                            movementType = StockMovementType.PURCHASE_RETURN.name,
                            quantityDeltaMillis = outcome.newStockMillis - prev,
                            previousStockMillis = prev,
                            newStockMillis = outcome.newStockMillis,
                            unitCostPaise = prod.purchasePricePaise,
                            weightedAvgCostAfterPaise = outcome.newWeightedAvgCostPaise,
                            branchId = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
                            branchName = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
                            referenceType = StockReferenceType.INVOICE.name,
                            referenceId = dnNumber,
                            idempotencyKey = lockId,
                            notes = "Return to supplier (${originalBill.invoiceNumber})",
                            movementDateMillis = now
                        ).toCreateMap(uid, businessId, members, uid)
                    )
                }

                // Separate ITC Reversal entry
                if (originalBill.itcEligible && totalTax > 0L) {
                    val itcRef = bizRef.collection("input_tax_records").document()
                    tx.set(
                        itcRef,
                        InputTaxCreditRecord(
                            invoiceId = dnRef.id,
                            invoiceNumber = dnNumber,
                            supplierInvoiceNumber = originalBill.supplierInvoiceNumber,
                            supplierId = originalBill.partyId,
                            supplierName = originalBill.partyName,
                            supplierGstin = originalBill.customerGstin,
                            recordType = ItcRecordType.DEBIT_NOTE_REVERSAL.name,
                            supplyType = originalBill.supplyType,
                            taxableValuePaise = taxableTotal,
                            cgstPaise = cgstTotal,
                            sgstPaise = sgstTotal,
                            utgstPaise = utgstTotal,
                            igstPaise = igstTotal,
                            cessPaise = cessTotal,
                            totalItcPaise = totalTax,
                            itcEligible = true,
                            financialYearCode = fyCode,
                            invoiceDateMillis = now,
                            actorUid = uid
                        ).toCreateMap(uid, businessId, members, uid)
                    )
                }

                if (partyRef != null && partySnap != null && partySnap.exists() && balanceReduction > 0L) {
                    val curBal = partySnap.getLong("currentBalancePaise") ?: 0L
                    tx.update(
                        partyRef,
                        mapOf(
                            "currentBalancePaise" to (curBal - balanceReduction).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (safeRefund > 0L && refundMode != PaymentMode.CREDIT) {
                    val payRef = bizRef.collection("payment_transactions").document()
                    tx.set(
                        payRef,
                        PaymentTransaction(
                            invoiceId = dnRef.id,
                            invoiceNumber = dnNumber,
                            invoiceType = InvoiceType.DEBIT_NOTE.name,
                            partyId = originalBill.partyId,
                            partyName = originalBill.partyName,
                            direction = PaymentDirection.INFLOW.name,
                            paymentMode = refundMode.name,
                            amountPaise = safeRefund,
                            notes = "Supplier refund for ${originalBill.invoiceNumber}",
                            actorUid = uid,
                            paymentDateMillis = now
                        ).toCreateMap(uid, businessId, members, uid)
                    )
                }

                val auditDnRef = bizRef.collection("invoice_audit_logs").document()
                val auditOrigRef = bizRef.collection("invoice_audit_logs").document()
                tx.set(
                    auditDnRef,
                    InvoiceAuditLog(
                        invoiceId = dnRef.id,
                        invoiceNumber = dnNumber,
                        action = InvoiceAuditAction.PURCHASE_RETURN_ISSUED.name,
                        summary = "Debit Note issued against ${originalBill.invoiceNumber} (ITC reversed: ₹${totalTax / 100.0})",
                        actorUid = uid,
                        actorName = actorName,
                        eventDateMillis = now
                    ).toCreateMap(uid, businessId, members, uid)
                )
                tx.set(
                    auditOrigRef,
                    InvoiceAuditLog(
                        invoiceId = originalBill.id,
                        invoiceNumber = originalBill.invoiceNumber,
                        action = InvoiceAuditAction.PURCHASE_RETURN_ISSUED.name,
                        summary = "Linked Debit Note $dnNumber issued",
                        actorUid = uid,
                        actorName = actorName,
                        eventDateMillis = now
                    ).toCreateMap(uid, businessId, members, uid)
                )

                dnNumber
            }.await()

            Result.success(assignedNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, dnRef.path)
            Result.failure(e)
        }
    }

    /**
     * Records a full or partial supplier payment entry with idempotency lock protection.
     */
    suspend fun recordSupplierPayment(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        invoiceId: String,
        amountPaise: Long,
        paymentMode: PaymentMode,
        idempotencyKey: String,
        referenceNumber: String? = null,
        notes: String? = null,
        paymentDateMillis: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val bizRef = db.collection("businesses").document(businessId)
        val docRef = bizRef.collection("invoices").document(invoiceId)
        return try {
            val uid = requireUserId()
            if (paymentMode == PaymentMode.CREDIT) {
                return Result.failure(IllegalArgumentException("Select Cash, UPI, Card, or Bank Transfer to record a supplier payment."))
            }
            if (amountPaise <= 0L) {
                return Result.failure(IllegalArgumentException("Payment amount must be greater than zero."))
            }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val lockRef = bizRef.collection("stock_locks").document(
                PurchaseDomainEngine.paymentTxLockId(idempotencyKey.ifBlank { "${invoiceId}_${amountPaise}_${referenceNumber.orEmpty()}" })
            )

            db.runTransaction { tx ->
                if (tx.get(lockRef).exists()) {
                    throw IllegalStateException("Duplicate payment entry blocked.")
                }
                val snap = tx.get(docRef)
                if (!snap.exists()) throw IllegalStateException("Purchase bill not found.")
                val existing = snap.toObject(Invoice::class.java)
                    ?: throw IllegalStateException("Failed to decode purchase bill.")
                if (existing.parsedType != InvoiceType.PURCHASE_BILL || !existing.isFinalized) {
                    throw IllegalStateException("Payments can only be recorded against finalized purchase bills.")
                }
                val applied = amountPaise.coerceAtMost(existing.outstandingPaise)
                if (applied <= 0L) {
                    throw IllegalStateException("This purchase bill is already fully paid.")
                }
                val partyRef = existing.partyId.takeIf { it.isNotBlank() }?.let {
                    bizRef.collection("parties").document(it)
                }
                val partySnap = partyRef?.let { tx.get(it) }

                val nextPaid = (existing.paidAmountPaise + applied).coerceAtMost(existing.grandTotalPaise)
                val nextStatus = if (nextPaid >= existing.grandTotalPaise) InvoiceStatus.PAID else InvoiceStatus.PARTIALLY_PAID

                tx.update(
                    docRef,
                    mapOf(
                        "paidAmountPaise" to nextPaid,
                        "status" to nextStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    lockRef,
                    StockLockRecord.toCreateMap(
                        businessId = businessId,
                        memberUids = members,
                        actorUid = uid,
                        referenceId = invoiceId,
                        movementType = "SUPPLIER_PAYMENT"
                    )
                )
                if (partyRef != null && partySnap != null && partySnap.exists()) {
                    val curBal = partySnap.getLong("currentBalancePaise") ?: 0L
                    tx.update(
                        partyRef,
                        mapOf(
                            "currentBalancePaise" to (curBal - applied).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                val payRef = bizRef.collection("payment_transactions").document()
                tx.set(
                    payRef,
                    PaymentTransaction(
                        invoiceId = invoiceId,
                        invoiceNumber = existing.invoiceNumber,
                        invoiceType = existing.invoiceType,
                        partyId = existing.partyId,
                        partyName = existing.partyName,
                        direction = PaymentDirection.OUTFLOW.name,
                        paymentMode = paymentMode.name,
                        amountPaise = applied,
                        referenceNumber = referenceNumber,
                        notes = notes?.ifBlank { null } ?: "Supplier payment settlement",
                        actorUid = uid,
                        paymentDateMillis = paymentDateMillis.takeIf { it > 0L } ?: now
                    ).toCreateMap(uid, businessId, members, uid)
                )
                val auditRef = bizRef.collection("invoice_audit_logs").document()
                tx.set(
                    auditRef,
                    InvoiceAuditLog(
                        invoiceId = invoiceId,
                        invoiceNumber = existing.invoiceNumber,
                        action = InvoiceAuditAction.SUPPLIER_PAYMENT_RECORDED.name,
                        summary = "Paid ₹${applied / 100.0} via ${paymentMode.label}" +
                            (referenceNumber?.takeIf { it.isNotBlank() }?.let { " (Ref: $it)" }.orEmpty()),
                        actorUid = uid,
                        actorName = actorName,
                        eventDateMillis = now
                    ).toCreateMap(uid, businessId, members, uid)
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }
}
