package com.example.data.repository

import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.data.model.BranchLocation
import com.example.data.model.CustomExpenseCategory
import com.example.data.model.CustomerNote
import com.example.data.model.Employee
import com.example.data.model.EmployeeActivityLog
import com.example.data.model.Expense
import com.example.data.model.ExpenseStatus
import com.example.data.model.InputTaxCreditRecord
import com.example.data.model.Invoice
import com.example.data.model.InvoiceAuditAction
import com.example.data.model.InvoiceAuditLog
import com.example.data.model.InvoiceCounter
import com.example.data.model.InvoiceLineRecord
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.JournalEntry
import com.example.data.model.JournalStatus
import com.example.data.model.Party
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.StockLockRecord
import com.example.data.model.StockMovement
import com.example.data.model.StockMovementType
import com.example.data.model.StockReferenceType
import com.example.data.model.StockTransferRecord
import com.example.domain.accounting.DoubleEntryEngine
import com.example.domain.inventory.InventoryCostingEngine
import com.example.domain.tax.GstCalculator
import com.example.domain.tax.InvoiceNumberGenerator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await

data class WorkspaceSnapshot(
    val products: List<Product> = emptyList(),
    val parties: List<Party> = emptyList(),
    val invoices: List<Invoice> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val stockMovements: List<StockMovement> = emptyList(),
    val branches: List<BranchLocation> = emptyList(),
    val paymentTransactions: List<PaymentTransaction> = emptyList(),
    val invoiceAuditLogs: List<InvoiceAuditLog> = emptyList(),
    val inputTaxRecords: List<InputTaxCreditRecord> = emptyList(),
    val customerNotes: List<CustomerNote> = emptyList(),
    val customExpenseCategories: List<CustomExpenseCategory> = emptyList(),
    val journalEntries: List<JournalEntry> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val activityLogs: List<EmployeeActivityLog> = emptyList(),
    val stockTransfers: List<StockTransferRecord> = emptyList()
)

class WorkspaceSnapshotRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "User must be signed in with Google before accessing business data."
        }
        return uid
    }

    private fun resolveMembers(uid: String, memberUids: List<String>): List<String> =
        (memberUids + uid).filter { it.isNotBlank() }.distinct().take(50)

    fun observeBusinessSnapshot(userId: String, businessId: String): Flow<WorkspaceSnapshot> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user workspace access." }
        require(businessId.isNotBlank()) { "Business ID must not be blank." }

        val businessRef = db.collection("businesses").document(businessId)

        val productsMapped = businessRef.collection("products")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/products")

        val partiesMapped = businessRef.collection("parties")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/parties")

        val invoicesMapped = businessRef.collection("invoices")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/invoices")

        val expensesMapped = businessRef.collection("expenses")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/expenses")

        val movementsMapped = businessRef.collection("stock_movements")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/stock_movements")

        val branchesMapped = businessRef.collection("branches")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/branches")

        val coreFlow = combine(productsMapped, partiesMapped, invoicesMapped, expensesMapped) { pSnap, partySnap, invSnap, expSnap ->
            val products = pSnap.toObjects(
                Product::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedBy { it.name.lowercase() }
            val parties = partySnap.toObjects(
                Party::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedBy { it.name.lowercase() }
            val invoices = invSnap.toObjects(
                Invoice::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.effectiveDateMillis }
            val expenses = expSnap.toObjects(
                Expense::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.effectiveDateMillis }
            WorkspaceSnapshot(
                products = products,
                parties = parties,
                invoices = invoices,
                expenses = expenses
            )
        }

        val inventoryFlow = combine(movementsMapped, branchesMapped) { movSnap, branchSnap ->
            val movements = movSnap.toObjects(
                StockMovement::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.effectiveDateMillis }
            val storedBranches = branchSnap.toObjects(
                BranchLocation::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).filter { it.active }
            val branches = if (storedBranches.any { it.id == BranchLocation.DEFAULT_MAIN_BRANCH_ID || it.isPrimary }) {
                storedBranches.sortedByDescending { it.isPrimary }
            } else {
                listOf(BranchLocation.defaultMainBranch(businessId)) + storedBranches
            }
            movements to branches
        }

        val paymentsMapped = businessRef.collection("payment_transactions")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/payment_transactions")

        val auditsMapped = businessRef.collection("invoice_audit_logs")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/invoice_audit_logs")

        val itcMapped = businessRef.collection("input_tax_records")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/input_tax_records")

        val notesMapped = businessRef.collection("customer_notes")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/customer_notes")

        val billingAuditFlow = combine(
            paymentsMapped,
            auditsMapped,
            itcMapped,
            notesMapped
        ) { paySnap, auditSnap, itcSnap, noteSnap ->
            val payments = paySnap.toObjects(
                PaymentTransaction::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.effectiveDateMillis }
            val audits = auditSnap.toObjects(
                InvoiceAuditLog::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.effectiveDateMillis }
            val itcRecords = itcSnap.toObjects(
                InputTaxCreditRecord::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.effectiveDateMillis }
            val customerNotes = noteSnap.toObjects(
                CustomerNote::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.effectiveDateMillis }
            listOf(payments, audits, itcRecords, customerNotes)
        }

        val customCategoriesMapped = businessRef.collection("expense_categories")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/expense_categories")

        val journalsMapped = businessRef.collection("journal_entries")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .catchWithFirestoreLog(uid, "${businessRef.path}/journal_entries")

        val accountingFlow = combine(customCategoriesMapped, journalsMapped) { catSnap, jvSnap ->
            val categories = catSnap.toObjects(
                CustomExpenseCategory::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedBy { it.name.lowercase() }
            val journals = jvSnap.toObjects(
                JournalEntry::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.effectiveDateMillis }
            categories to journals
        }

        emitAll(
            combine(coreFlow, inventoryFlow, billingAuditFlow, accountingFlow) { core, (movements, branches), extras, (categories, journals) ->
                @Suppress("UNCHECKED_CAST")
                core.copy(
                    stockMovements = movements,
                    branches = branches,
                    paymentTransactions = extras[0] as List<PaymentTransaction>,
                    invoiceAuditLogs = extras[1] as List<InvoiceAuditLog>,
                    inputTaxRecords = extras[2] as List<InputTaxCreditRecord>,
                    customerNotes = extras[3] as List<CustomerNote>,
                    customExpenseCategories = categories,
                    journalEntries = journals
                )
            }
        )
    }

    private suspend fun ensureNoDuplicateBarcode(
        businessId: String,
        uid: String,
        barcode: String,
        ignoreProductId: String = ""
    ) {
        val normalized = barcode.trim().uppercase()
        if (normalized.isEmpty()) return
        val existingSnap = db.collection("businesses").document(businessId)
            .collection("products")
            .whereArrayContains("memberUids", uid)
            .get()
            .await()
        val existingProducts = existingSnap.toObjects(Product::class.java)
        val conflictMessage = InventoryCostingEngine.validateUniqueBarcode(
            candidateBarcode = normalized,
            existingProducts = existingProducts,
            ignoreProductId = ignoreProductId
        )
        if (conflictMessage != null) {
            throw IllegalArgumentException(conflictMessage)
        }
    }

    suspend fun createProduct(
        businessId: String,
        memberUids: List<String>,
        product: Product
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val docRef = bizRef.collection("products").document()
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            if (product.name.trim().length !in 1..150) {
                return Result.failure(IllegalArgumentException("Product name must be 1 to 150 characters."))
            }
            if (product.sku.trim().length !in 1..64) {
                return Result.failure(IllegalArgumentException("Product SKU must be 1 to 64 characters."))
            }
            ensureNoDuplicateBarcode(businessId, uid, product.barcode)

            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val normalizedProduct = product.copy(
                openingStockMillis = product.openingStockMillis.coerceAtLeast(product.stockQuantityMillis.coerceAtLeast(0L)),
                lastRestockedAtMillis = if (product.stockQuantityMillis > 0L) now else product.lastRestockedAtMillis
            )

            db.runTransaction { tx ->
                tx.set(docRef, normalizedProduct.toCreateMap(uid, businessId, members))
                if (normalizedProduct.stockQuantityMillis > 0L) {
                    val movRef = bizRef.collection("stock_movements").document()
                    val movement = StockMovement(
                        productId = docRef.id,
                        productName = normalizedProduct.name,
                        sku = normalizedProduct.sku,
                        barcode = normalizedProduct.barcode,
                        movementType = StockMovementType.OPENING_STOCK.name,
                        quantityDeltaMillis = normalizedProduct.stockQuantityMillis,
                        previousStockMillis = 0L,
                        newStockMillis = normalizedProduct.stockQuantityMillis,
                        unitCostPaise = normalizedProduct.purchasePricePaise.coerceAtLeast(0L),
                        weightedAvgCostAfterPaise = normalizedProduct.purchasePricePaise.coerceAtLeast(0L),
                        branchId = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
                        branchName = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
                        referenceType = StockReferenceType.PRODUCT.name,
                        referenceId = docRef.id,
                        notes = "Initial opening stock",
                        movementDateMillis = now
                    )
                    tx.set(movRef, movement.toCreateMap(uid, businessId, members, uid))
                }
            }.await()

            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateProduct(
        businessId: String,
        product: Product
    ): Result<Unit> {
        val docRef = db.collection("businesses").document(businessId).collection("products").document(product.id)
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && product.id.isNotBlank()) { "Invalid product reference." }
            if (product.name.trim().length !in 1..150) {
                return Result.failure(IllegalArgumentException("Product name must be 1 to 150 characters."))
            }
            if (product.sku.trim().length !in 1..64) {
                return Result.failure(IllegalArgumentException("Product SKU must be 1 to 64 characters."))
            }
            ensureNoDuplicateBarcode(businessId, uid, product.barcode, ignoreProductId = product.id)
            docRef.update(product.toUpdateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun archiveOrRestoreProduct(
        businessId: String,
        productId: String,
        archived: Boolean
    ): Result<Unit> {
        val docRef = db.collection("businesses").document(businessId).collection("products").document(productId)
        return try {
            requireUserId()
            require(businessId.isNotBlank() && productId.isNotBlank()) { "Invalid product reference." }
            docRef.update(
                mapOf(
                    "archived" to archived,
                    "active" to !archived,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(
        businessId: String,
        productId: String
    ): Result<Unit> {
        val docRef = db.collection("businesses").document(businessId).collection("products").document(productId)
        return try {
            requireUserId()
            require(businessId.isNotBlank() && productId.isNotBlank()) { "Invalid product reference." }
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun importProductsBatch(
        businessId: String,
        memberUids: List<String>,
        products: List<Product>
    ): Result<Int> {
        val bizRef = db.collection("businesses").document(businessId)
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            if (products.isEmpty()) return Result.success(0)

            val existingSnap = bizRef.collection("products")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val existing = existingSnap.toObjects(Product::class.java)
            val existingBarcodes = existing.filter { !it.archived && it.barcode.isNotBlank() }
                .map { it.barcode.trim().uppercase() }
                .toMutableSet()
            val existingSkus = existing.filter { !it.archived && it.sku.isNotBlank() }
                .map { it.sku.trim().uppercase() }
                .toMutableSet()

            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val eligible = products.filter { prod ->
                val sku = prod.sku.trim().uppercase()
                val barcode = prod.barcode.trim().uppercase()
                val skuOk = sku.isNotBlank() && existingSkus.add(sku)
                val barcodeOk = barcode.isEmpty() || existingBarcodes.add(barcode)
                skuOk && barcodeOk
            }

            eligible.chunked(200).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { prod ->
                    val pRef = bizRef.collection("products").document()
                    val normalized = prod.copy(
                        openingStockMillis = prod.openingStockMillis.coerceAtLeast(prod.stockQuantityMillis),
                        lastRestockedAtMillis = if (prod.stockQuantityMillis > 0L) now else null
                    )
                    batch.set(pRef, normalized.toCreateMap(uid, businessId, members))
                    if (normalized.stockQuantityMillis > 0L) {
                        val mRef = bizRef.collection("stock_movements").document()
                        val mov = StockMovement(
                            productId = pRef.id,
                            productName = normalized.name,
                            sku = normalized.sku,
                            barcode = normalized.barcode,
                            movementType = StockMovementType.OPENING_STOCK.name,
                            quantityDeltaMillis = normalized.stockQuantityMillis,
                            previousStockMillis = 0L,
                            newStockMillis = normalized.stockQuantityMillis,
                            unitCostPaise = normalized.purchasePricePaise,
                            weightedAvgCostAfterPaise = normalized.purchasePricePaise,
                            branchId = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
                            branchName = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
                            referenceType = StockReferenceType.IMPORT.name,
                            referenceId = pRef.id,
                            notes = "Imported via CSV",
                            movementDateMillis = now
                        )
                        batch.set(mRef, mov.toCreateMap(uid, businessId, members, uid))
                    }
                }
                batch.commit().await()
            }
            Result.success(eligible.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "${bizRef.path}/products")
            Result.failure(e)
        }
    }

    suspend fun recordStockMovement(
        businessId: String,
        memberUids: List<String>,
        productId: String,
        movementType: StockMovementType,
        quantityDeltaMillis: Long,
        unitCostPaise: Long = 0L,
        branchId: String = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
        branchName: String = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
        referenceType: StockReferenceType = StockReferenceType.MANUAL,
        referenceId: String = "",
        idempotencyKey: String? = null,
        notes: String? = null
    ): Result<Unit> {
        val bizRef = db.collection("businesses").document(businessId)
        val productRef = bizRef.collection("products").document(productId)
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && productId.isNotBlank()) { "Invalid product reference." }
            if (quantityDeltaMillis == 0L) {
                return Result.failure(IllegalArgumentException("Stock change quantity must be non-zero."))
            }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val safeBranchId = branchId.ifBlank { BranchLocation.DEFAULT_MAIN_BRANCH_ID }
            val safeBranchName = branchName.ifBlank { BranchLocation.DEFAULT_MAIN_BRANCH_NAME }

            db.runTransaction { tx ->
                val lockRef = idempotencyKey?.takeIf { it.isNotBlank() }?.let { raw ->
                    bizRef.collection("stock_locks").document(StockLockRecord.sanitizeLockId(raw))
                }
                if (lockRef != null && tx.get(lockRef).exists()) {
                    return@runTransaction
                }

                val snap = tx.get(productRef)
                if (!snap.exists()) {
                    throw IllegalStateException("Product does not exist in this business.")
                }
                val product = snap.toObject(Product::class.java)
                    ?: throw IllegalStateException("Failed to decode product record.")
                if (product.businessId != businessId) {
                    throw SecurityException("Cross-business stock write blocked.")
                }

                val prevTotal = product.stockQuantityMillis.coerceAtLeast(0L)
                val branchMap = product.effectiveBranchStock(BranchLocation.DEFAULT_MAIN_BRANCH_ID).toMutableMap()
                val prevBranch = branchMap[safeBranchId] ?: 0L
                val strategy = InventoryCostingEngine.strategyFor(product.parsedCostingMethod)

                val effectiveUnitCost = if (unitCostPaise > 0L) unitCostPaise else product.purchasePricePaise
                val outcome = if (quantityDeltaMillis > 0L) {
                    strategy.applyInward(
                        currentStockMillis = prevTotal,
                        currentWacPaise = product.purchasePricePaise,
                        currentLots = product.fifoLots,
                        addedQtyMillis = quantityDeltaMillis,
                        unitCostPaise = effectiveUnitCost,
                        timestampMillis = now,
                        referenceId = referenceId.ifBlank { movementType.name }
                    )
                } else {
                    val removeQty = -quantityDeltaMillis
                    if (removeQty > prevTotal) {
                        throw IllegalArgumentException(
                            "Insufficient stock for ${product.name}: available ${prevTotal / 1000.0}, requested ${removeQty / 1000.0}."
                        )
                    }
                    strategy.applyOutward(
                        currentStockMillis = prevTotal,
                        currentWacPaise = product.purchasePricePaise,
                        currentLots = product.fifoLots,
                        removedQtyMillis = removeQty
                    )
                }

                val nextBranchQty = (prevBranch + quantityDeltaMillis).coerceAtLeast(0L)
                branchMap[safeBranchId] = nextBranchQty

                val productUpdates = buildMap<String, Any> {
                    put("stockQuantityMillis", outcome.newStockMillis)
                    put("branchStockMillis", branchMap)
                    put("purchasePricePaise", outcome.newWeightedAvgCostPaise)
                    put("fifoLots", outcome.updatedFifoLots.map { it.toMap() })
                    if (quantityDeltaMillis > 0L) put("lastRestockedAtMillis", now)
                    if (movementType == StockMovementType.SALE) put("lastSoldAtMillis", now)
                    put("updatedAt", FieldValue.serverTimestamp())
                }

                tx.update(productRef, productUpdates)

                if (lockRef != null) {
                    tx.set(
                        lockRef,
                        StockLockRecord.toCreateMap(
                            businessId = businessId,
                            memberUids = members,
                            actorUid = uid,
                            referenceId = referenceId.ifBlank { productId },
                            movementType = movementType.name
                        )
                    )
                }

                val movRef = bizRef.collection("stock_movements").document()
                val movement = StockMovement(
                    productId = productId,
                    productName = product.name,
                    sku = product.sku,
                    barcode = product.barcode,
                    movementType = movementType.name,
                    quantityDeltaMillis = outcome.newStockMillis - prevTotal,
                    previousStockMillis = prevTotal,
                    newStockMillis = outcome.newStockMillis,
                    unitCostPaise = effectiveUnitCost,
                    weightedAvgCostAfterPaise = outcome.newWeightedAvgCostPaise,
                    branchId = safeBranchId,
                    branchName = safeBranchName,
                    referenceType = referenceType.name,
                    referenceId = referenceId,
                    idempotencyKey = idempotencyKey,
                    notes = notes,
                    movementDateMillis = now
                )
                tx.set(movRef, movement.toCreateMap(uid, businessId, members, uid))
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, productRef.path)
            Result.failure(e)
        }
    }

    suspend fun transferStockBetweenBranches(
        businessId: String,
        memberUids: List<String>,
        productId: String,
        sourceBranchId: String,
        sourceBranchName: String,
        targetBranchId: String,
        targetBranchName: String,
        quantityMillis: Long,
        notes: String? = null
    ): Result<Unit> {
        val bizRef = db.collection("businesses").document(businessId)
        val productRef = bizRef.collection("products").document(productId)
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && productId.isNotBlank()) { "Invalid product reference." }
            if (sourceBranchId == targetBranchId) {
                return Result.failure(IllegalArgumentException("Source and destination branches must differ."))
            }
            if (quantityMillis <= 0L) {
                return Result.failure(IllegalArgumentException("Transfer quantity must be positive."))
            }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val transferRefId = "TRF-${now % 1_000_000L}"

            db.runTransaction { tx ->
                val snap = tx.get(productRef)
                if (!snap.exists()) {
                    throw IllegalStateException("Product not found.")
                }
                val product = snap.toObject(Product::class.java)
                    ?: throw IllegalStateException("Failed to decode product.")
                if (product.businessId != businessId) {
                    throw SecurityException("Cross-business branch transfer blocked.")
                }

                val branchMap = product.effectiveBranchStock(BranchLocation.DEFAULT_MAIN_BRANCH_ID).toMutableMap()
                val sourceAvail = branchMap[sourceBranchId] ?: 0L
                if (sourceAvail < quantityMillis) {
                    throw IllegalArgumentException(
                        "Insufficient stock in $sourceBranchName (${sourceAvail / 1000.0} ${product.unit} available)."
                    )
                }

                branchMap[sourceBranchId] = sourceAvail - quantityMillis
                branchMap[targetBranchId] = (branchMap[targetBranchId] ?: 0L) + quantityMillis
                val totalStock = branchMap.values.sum()

                tx.update(
                    productRef,
                    mapOf(
                        "branchStockMillis" to branchMap,
                        "stockQuantityMillis" to totalStock,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val outRef = bizRef.collection("stock_movements").document()
                val inRef = bizRef.collection("stock_movements").document()

                val outMov = StockMovement(
                    productId = productId,
                    productName = product.name,
                    sku = product.sku,
                    barcode = product.barcode,
                    movementType = StockMovementType.TRANSFER_OUT.name,
                    quantityDeltaMillis = -quantityMillis,
                    previousStockMillis = sourceAvail,
                    newStockMillis = sourceAvail - quantityMillis,
                    unitCostPaise = product.purchasePricePaise,
                    weightedAvgCostAfterPaise = product.purchasePricePaise,
                    branchId = sourceBranchId,
                    branchName = sourceBranchName,
                    counterpartyBranchId = targetBranchId,
                    counterpartyBranchName = targetBranchName,
                    referenceType = StockReferenceType.TRANSFER.name,
                    referenceId = transferRefId,
                    notes = notes?.ifBlank { null } ?: "Transferred to $targetBranchName",
                    movementDateMillis = now
                )

                val targetBefore = (branchMap[targetBranchId] ?: quantityMillis) - quantityMillis
                val inMov = StockMovement(
                    productId = productId,
                    productName = product.name,
                    sku = product.sku,
                    barcode = product.barcode,
                    movementType = StockMovementType.TRANSFER_IN.name,
                    quantityDeltaMillis = quantityMillis,
                    previousStockMillis = targetBefore,
                    newStockMillis = targetBefore + quantityMillis,
                    unitCostPaise = product.purchasePricePaise,
                    weightedAvgCostAfterPaise = product.purchasePricePaise,
                    branchId = targetBranchId,
                    branchName = targetBranchName,
                    counterpartyBranchId = sourceBranchId,
                    counterpartyBranchName = sourceBranchName,
                    referenceType = StockReferenceType.TRANSFER.name,
                    referenceId = transferRefId,
                    notes = notes?.ifBlank { null } ?: "Received from $sourceBranchName",
                    movementDateMillis = now
                )

                tx.set(outRef, outMov.toCreateMap(uid, businessId, members, uid))
                tx.set(inRef, inMov.toCreateMap(uid, businessId, members, uid))
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, productRef.path)
            Result.failure(e)
        }
    }

    suspend fun createBranch(
        businessId: String,
        memberUids: List<String>,
        branch: BranchLocation
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val branchId = StockLockRecord.sanitizeLockId(branch.code.uppercase().ifBlank { "BR_${System.currentTimeMillis() % 10_000}" })
        val docRef = bizRef.collection("branches").document(branchId)
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            if (branch.name.trim().isEmpty()) {
                return Result.failure(IllegalArgumentException("Branch name is required."))
            }
            val members = resolveMembers(uid, memberUids)
            docRef.set(branch.toCreateMap(uid, businessId, members)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun createParty(
        businessId: String,
        memberUids: List<String>,
        party: Party
    ): Result<String> {
        val docRef = db.collection("businesses").document(businessId).collection("parties").document()
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            if (party.name.trim().length !in 1..150) {
                return Result.failure(IllegalArgumentException("Party name must be 1 to 150 characters."))
            }
            val gstinCheck = GstCalculator.validateGstin(party.gstin.orEmpty())
            if (!gstinCheck.isValid) {
                return Result.failure(IllegalArgumentException(gstinCheck.errorMessage ?: "Invalid GSTIN."))
            }
            if ((party.customerCategory?.trim()?.length ?: 0) > 64) {
                return Result.failure(IllegalArgumentException("Customer category must be 64 characters or fewer."))
            }
            if ((party.customerGroup?.trim()?.length ?: 0) > 64) {
                return Result.failure(IllegalArgumentException("Customer group must be 64 characters or fewer."))
            }
            if ((party.notes?.trim()?.length ?: 0) > 1000) {
                return Result.failure(IllegalArgumentException("Notes must be 1000 characters or fewer."))
            }
            val members = resolveMembers(uid, memberUids)
            docRef.set(party.toCreateMap(uid, businessId, members)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateParty(
        businessId: String,
        memberUids: List<String>,
        party: Party
    ): Result<Unit> {
        val docRef = db.collection("businesses").document(businessId).collection("parties").document(party.id)
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && party.id.isNotBlank()) { "Invalid party reference." }
            if (party.businessId.isNotBlank() && party.businessId != businessId) {
                return Result.failure(IllegalArgumentException("Cross-business party update denied."))
            }
            if (party.name.trim().length !in 1..150) {
                return Result.failure(IllegalArgumentException("Name must be 1 to 150 characters."))
            }
            val gstinCheck = GstCalculator.validateGstin(party.gstin.orEmpty())
            if (!gstinCheck.isValid) {
                return Result.failure(IllegalArgumentException(gstinCheck.errorMessage ?: "Invalid GSTIN."))
            }
            if ((party.customerCategory?.trim()?.length ?: 0) > 64) {
                return Result.failure(IllegalArgumentException("Customer category must be 64 characters or fewer."))
            }
            if ((party.customerGroup?.trim()?.length ?: 0) > 64) {
                return Result.failure(IllegalArgumentException("Customer group must be 64 characters or fewer."))
            }
            if ((party.notes?.trim()?.length ?: 0) > 1000) {
                return Result.failure(IllegalArgumentException("Notes must be 1000 characters or fewer."))
            }
            val members = resolveMembers(uid, memberUids)
            docRef.update(party.toUpdateMap(members)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun archiveOrRestoreParty(
        businessId: String,
        partyId: String,
        archived: Boolean
    ): Result<Unit> {
        val docRef = db.collection("businesses").document(businessId).collection("parties").document(partyId)
        return try {
            requireUserId()
            require(businessId.isNotBlank() && partyId.isNotBlank()) { "Invalid party reference." }
            docRef.update(
                mapOf(
                    "archived" to archived,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun addCustomerNote(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        note: CustomerNote
    ): Result<String> {
        val docRef = db.collection("businesses").document(businessId).collection("customer_notes").document()
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            if (note.customerId.isBlank()) {
                return Result.failure(IllegalArgumentException("Customer ID is required."))
            }
            if (note.content.trim().length !in 1..1000) {
                return Result.failure(IllegalArgumentException("Note content must be 1 to 1000 characters."))
            }
            val members = resolveMembers(uid, memberUids)
            docRef.set(note.toCreateMap(uid, businessId, members, actorName)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomerNote(
        businessId: String,
        noteId: String
    ): Result<Unit> {
        val docRef = db.collection("businesses").document(businessId).collection("customer_notes").document(noteId)
        return try {
            requireUserId()
            require(businessId.isNotBlank() && noteId.isNotBlank()) { "Invalid note reference." }
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun createInvoiceWithStockAdjustment(
        businessId: String,
        memberUids: List<String>,
        invoice: Invoice,
        stockDeltaByProductId: Map<String, Long> = emptyMap(),
        isSalespersonRestricted: Boolean = false
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val invoiceRef = if (invoice.id.isNotBlank()) {
            bizRef.collection("invoices").document(invoice.id)
        } else {
            bizRef.collection("invoices").document()
        }
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            if (invoice.invoiceNumber.trim().length !in 1..40) {
                return Result.failure(IllegalArgumentException("Invoice number must be 1 to 40 characters."))
            }
            if (invoice.partyName.trim().length !in 1..150) {
                return Result.failure(IllegalArgumentException("Customer or supplier name is required."))
            }
            val members = resolveMembers(uid, memberUids)
            val nonZeroDeltas = stockDeltaByProductId.filter { it.key.isNotBlank() && it.value != 0L }
            val movementType = when (invoice.parsedType) {
                InvoiceType.PURCHASE_BILL -> StockMovementType.PURCHASE
                InvoiceType.CREDIT_NOTE -> StockMovementType.SALES_RETURN
                InvoiceType.DEBIT_NOTE -> StockMovementType.PURCHASE_RETURN
                else -> StockMovementType.SALE
            }
            val lineCostByProductId = invoice.lineItems
                .filter { it.productId.isNotBlank() && it.quantityMillis > 0L && it.taxablePaise > 0L }
                .associate { line ->
                    val perUnitPaise = BigDecimal(line.taxablePaise)
                        .multiply(BigDecimal(1000))
                        .divide(BigDecimal(line.quantityMillis), 0, RoundingMode.HALF_UP)
                        .longValueExact()
                    line.productId to perUnitPaise
                }

            val lockId = StockLockRecord.sanitizeLockId("${invoiceRef.id}_${movementType.name}")
            val lockRef = bizRef.collection("stock_locks").document(lockId)
            val now = System.currentTimeMillis()

            db.runTransaction { transaction ->
                val alreadyProcessed = nonZeroDeltas.isNotEmpty() && transaction.get(lockRef).exists()

                val preparedAdjustments = if (!alreadyProcessed) {
                    nonZeroDeltas.mapNotNull { (productId, delta) ->
                        val productRef = bizRef.collection("products").document(productId)
                        val snap = transaction.get(productRef)
                        if (!snap.exists()) {
                            null
                        } else {
                            val prod = snap.toObject(Product::class.java) ?: return@mapNotNull null
                            val prevStock = prod.stockQuantityMillis.coerceAtLeast(0L)
                            val branchMap = prod.effectiveBranchStock(BranchLocation.DEFAULT_MAIN_BRANCH_ID).toMutableMap()
                            val mainBefore = branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] ?: 0L
                            val strategy = InventoryCostingEngine.strategyFor(prod.parsedCostingMethod)
                            val lineCost = lineCostByProductId[productId] ?: prod.purchasePricePaise

                            val outcome = if (delta > 0L) {
                                strategy.applyInward(
                                    currentStockMillis = prevStock,
                                    currentWacPaise = prod.purchasePricePaise,
                                    currentLots = prod.fifoLots,
                                    addedQtyMillis = delta,
                                    unitCostPaise = lineCost,
                                    timestampMillis = now,
                                    referenceId = invoice.invoiceNumber
                                )
                            } else {
                                strategy.applyOutward(
                                    currentStockMillis = prevStock,
                                    currentWacPaise = prod.purchasePricePaise,
                                    currentLots = prod.fifoLots,
                                    removedQtyMillis = (-delta).coerceAtMost(prevStock)
                                )
                            }

                            branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] =
                                (mainBefore + (outcome.newStockMillis - prevStock)).coerceAtLeast(0L)

                            Triple(productRef, prod, Triple(outcome, branchMap, lineCost))
                        }
                    }
                } else {
                    emptyList()
                }

                transaction.set(invoiceRef, invoice.toCreateMap(uid, businessId, members))

                if (!alreadyProcessed && preparedAdjustments.isNotEmpty()) {
                    transaction.set(
                        lockRef,
                        StockLockRecord.toCreateMap(
                            businessId = businessId,
                            memberUids = members,
                            actorUid = uid,
                            referenceId = invoiceRef.id,
                            movementType = movementType.name
                        )
                    )
                }

                preparedAdjustments.forEach { (productRef, prod, stateTriple) ->
                    val (outcome, branchMap, unitCost) = stateTriple
                    val prevStock = prod.stockQuantityMillis.coerceAtLeast(0L)

                    val updateMap = if (isSalespersonRestricted) {
                        buildMap<String, Any> {
                            put("stockQuantityMillis", outcome.newStockMillis)
                            put("branchStockMillis", branchMap)
                            if (movementType == StockMovementType.SALE) {
                                put("lastSoldAtMillis", now)
                            }
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                    } else {
                        buildMap<String, Any> {
                            put("stockQuantityMillis", outcome.newStockMillis)
                            put("branchStockMillis", branchMap)
                            put("purchasePricePaise", outcome.newWeightedAvgCostPaise)
                            put("fifoLots", outcome.updatedFifoLots.map { it.toMap() })
                            if (movementType == StockMovementType.SALE) put("lastSoldAtMillis", now)
                            if (movementType == StockMovementType.PURCHASE) put("lastRestockedAtMillis", now)
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                    }
                    transaction.update(productRef, updateMap)

                    val movRef = bizRef.collection("stock_movements").document()
                    val movement = StockMovement(
                        productId = prod.id,
                        productName = prod.name,
                        sku = prod.sku,
                        barcode = prod.barcode,
                        movementType = movementType.name,
                        quantityDeltaMillis = outcome.newStockMillis - prevStock,
                        previousStockMillis = prevStock,
                        newStockMillis = outcome.newStockMillis,
                        unitCostPaise = unitCost,
                        weightedAvgCostAfterPaise = outcome.newWeightedAvgCostPaise,
                        branchId = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
                        branchName = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
                        referenceType = StockReferenceType.INVOICE.name,
                        referenceId = invoice.invoiceNumber,
                        idempotencyKey = lockId,
                        notes = "${invoice.parsedType.label} • ${invoice.partyName}",
                        movementDateMillis = now
                    )
                    transaction.set(movRef, movement.toCreateMap(uid, businessId, members, uid))
                }
            }.await()

            Result.success(invoiceRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, invoiceRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateInvoiceStatusAndPayment(
        businessId: String,
        invoiceId: String,
        newStatus: InvoiceStatus,
        newPaidAmountPaise: Long,
        notes: String? = null,
        memberUids: List<String> = emptyList(),
        actorName: String = "Staff",
        invoiceNumber: String = ""
    ): Result<Unit> {
        val bizRef = db.collection("businesses").document(businessId)
        val docRef = bizRef.collection("invoices").document(invoiceId)
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && invoiceId.isNotBlank()) { "Invalid invoice reference." }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val payload = buildMap<String, Any> {
                put("status", newStatus.name)
                put("paidAmountPaise", newPaidAmountPaise.coerceAtLeast(0L))
                notes?.trim()?.takeIf { it.isNotEmpty() }?.let { put("notes", it.take(500)) }
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.runTransaction { tx ->
                val invSnap = tx.get(docRef)
                val existingInv = invSnap.toObject(Invoice::class.java)
                val partyRef = existingInv?.takeIf {
                    newStatus == InvoiceStatus.CANCELLED &&
                        it.parsedType == InvoiceType.PURCHASE_BILL &&
                        it.parsedStatus != InvoiceStatus.CANCELLED &&
                        it.parsedStatus != InvoiceStatus.DRAFT &&
                        it.partyId.isNotBlank() &&
                        it.outstandingPaise > 0L
                }?.let { bizRef.collection("parties").document(it.partyId) }
                val partySnap = partyRef?.let { tx.get(it) }

                tx.update(docRef, payload)
                if (partyRef != null && partySnap != null && partySnap.exists() && existingInv != null) {
                    val curBal = partySnap.getLong("currentBalancePaise") ?: 0L
                    tx.update(
                        partyRef,
                        mapOf(
                            "currentBalancePaise" to (curBal - existingInv.outstandingPaise).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                if (newStatus == InvoiceStatus.CANCELLED) {
                    val auditRef = bizRef.collection("invoice_audit_logs").document()
                    val audit = InvoiceAuditLog(
                        invoiceId = invoiceId,
                        invoiceNumber = invoiceNumber.ifBlank { existingInv?.invoiceNumber ?: invoiceId },
                        action = InvoiceAuditAction.CANCELLED.name,
                        summary = notes?.ifBlank { null } ?: "Document marked Cancelled",
                        actorUid = uid,
                        actorName = actorName,
                        eventDateMillis = now
                    )
                    tx.set(auditRef, audit.toCreateMap(uid, businessId, members, uid))
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun saveOrFinalizePosInvoice(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        invoice: Invoice,
        basePrefix: String,
        financialYearStartMonth: Int,
        stockDeltaByProductId: Map<String, Long>,
        isSalespersonRestricted: Boolean,
        saveAsDraft: Boolean
    ): Result<Pair<String, String>> {
        val bizRef = db.collection("businesses").document(businessId)
        val isExistingDraft = invoice.id.isNotBlank()
        val invoiceRef = if (isExistingDraft) {
            bizRef.collection("invoices").document(invoice.id)
        } else {
            bizRef.collection("invoices").document()
        }
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            if (invoice.partyName.trim().length !in 1..150) {
                return Result.failure(IllegalArgumentException("Customer name is required."))
            }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val effectiveDate = invoice.invoiceDateMillis?.takeIf { it > 0L } ?: now
            val fyCode = InvoiceNumberGenerator.computeFinancialYearCode(effectiveDate, financialYearStartMonth)

            val movementType = when (invoice.parsedType) {
                InvoiceType.PURCHASE_BILL -> StockMovementType.PURCHASE
                InvoiceType.CREDIT_NOTE -> StockMovementType.SALES_RETURN
                InvoiceType.DEBIT_NOTE -> StockMovementType.PURCHASE_RETURN
                else -> StockMovementType.SALE
            }
            val nonZeroDeltas = if (saveAsDraft) {
                emptyMap()
            } else {
                stockDeltaByProductId.filter { it.key.isNotBlank() && it.value != 0L }
            }
            val lockId = StockLockRecord.sanitizeLockId("${invoiceRef.id}_${movementType.name}")
            val lockRef = bizRef.collection("stock_locks").document(lockId)

            val counterId = InvoiceNumberGenerator.counterDocumentId(basePrefix, fyCode, invoice.parsedType)
            val counterRef = bizRef.collection("invoice_counters").document(counterId)
            val needsSequentialNumber = !saveAsDraft &&
                (invoice.invoiceNumber.isBlank() || invoice.invoiceNumber.startsWith("DRF-"))

            val lineCostByProductId = invoice.lineItems
                .filter { it.productId.isNotBlank() && it.quantityMillis > 0L && it.taxablePaise > 0L }
                .associate { line ->
                    val perUnitPaise = BigDecimal(line.taxablePaise)
                        .multiply(BigDecimal(1000))
                        .divide(BigDecimal(line.quantityMillis), 0, RoundingMode.HALF_UP)
                        .longValueExact()
                    line.productId to perUnitPaise
                }

            val finalNumber = db.runTransaction { tx ->
                // 1. All reads MUST happen before writes in Firestore transactions
                val existingSnap = if (isExistingDraft) tx.get(invoiceRef) else null
                if (existingSnap != null && existingSnap.exists()) {
                    val existingInv = existingSnap.toObject(Invoice::class.java)
                    if (existingInv != null && existingInv.parsedStatus != InvoiceStatus.DRAFT) {
                        throw IllegalStateException("Finalized documents cannot be edited. Use Credit Note or Record Payment.")
                    }
                }

                val counterSnap = if (needsSequentialNumber) tx.get(counterRef) else null
                val seq = if (counterSnap != null && counterSnap.exists()) {
                    counterSnap.getLong("nextSeq") ?: 1L
                } else {
                    1L
                }

                val assignedNumber = when {
                    saveAsDraft -> invoice.invoiceNumber.ifBlank {
                        InvoiceNumberGenerator.formatDraftNumber(basePrefix, now)
                    }
                    needsSequentialNumber -> InvoiceNumberGenerator.formatInvoiceNumber(
                        basePrefix = basePrefix,
                        financialYearCode = fyCode,
                        sequenceNumber = seq,
                        invoiceType = invoice.parsedType
                    )
                    else -> invoice.invoiceNumber.trim()
                }

                val alreadyLocked = !saveAsDraft && nonZeroDeltas.isNotEmpty() && tx.get(lockRef).exists()
                val preparedAdjustments = if (!saveAsDraft && !alreadyLocked) {
                    nonZeroDeltas.mapNotNull { (productId, delta) ->
                        val productRef = bizRef.collection("products").document(productId)
                        val snap = tx.get(productRef)
                        if (!snap.exists()) null else {
                            val prod = snap.toObject(Product::class.java) ?: return@mapNotNull null
                            val prevStock = prod.stockQuantityMillis.coerceAtLeast(0L)
                            val branchMap = prod.effectiveBranchStock(BranchLocation.DEFAULT_MAIN_BRANCH_ID).toMutableMap()
                            val mainBefore = branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] ?: 0L
                            val strategy = InventoryCostingEngine.strategyFor(prod.parsedCostingMethod)
                            val lineCost = lineCostByProductId[productId] ?: prod.purchasePricePaise

                            val outcome = if (delta > 0L) {
                                strategy.applyInward(
                                    currentStockMillis = prevStock,
                                    currentWacPaise = prod.purchasePricePaise,
                                    currentLots = prod.fifoLots,
                                    addedQtyMillis = delta,
                                    unitCostPaise = lineCost,
                                    timestampMillis = now,
                                    referenceId = assignedNumber
                                )
                            } else {
                                strategy.applyOutward(
                                    currentStockMillis = prevStock,
                                    currentWacPaise = prod.purchasePricePaise,
                                    currentLots = prod.fifoLots,
                                    removedQtyMillis = (-delta).coerceAtMost(prevStock)
                                )
                            }
                            branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] =
                                (mainBefore + (outcome.newStockMillis - prevStock)).coerceAtLeast(0L)
                            Triple(productRef, prod, Triple(outcome, branchMap, lineCost))
                        }
                    }
                } else {
                    emptyList()
                }

                // 2. Now execute all atomic writes
                val resolvedStatus = if (saveAsDraft) {
                    InvoiceStatus.DRAFT
                } else {
                    when {
                        invoice.parsedPaymentMethod == PaymentMode.CREDIT -> InvoiceStatus.ISSUED
                        invoice.paidAmountPaise >= invoice.grandTotalPaise && invoice.grandTotalPaise > 0L -> InvoiceStatus.PAID
                        invoice.paidAmountPaise > 0L -> InvoiceStatus.PARTIALLY_PAID
                        else -> InvoiceStatus.ISSUED
                    }
                }
                val resolvedPaid = if (saveAsDraft || invoice.parsedPaymentMethod == PaymentMode.CREDIT) {
                    0L
                } else {
                    invoice.paidAmountPaise.coerceIn(0L, invoice.grandTotalPaise)
                }

                val resolvedInvoice = invoice.copy(
                    invoiceNumber = assignedNumber,
                    status = resolvedStatus.name,
                    paidAmountPaise = resolvedPaid,
                    financialYearCode = fyCode,
                    invoiceDateMillis = effectiveDate
                )

                if (existingSnap != null && existingSnap.exists()) {
                    tx.update(invoiceRef, resolvedInvoice.toDraftUpdateMap(members))
                } else {
                    tx.set(invoiceRef, resolvedInvoice.toCreateMap(uid, businessId, members))
                }

                if (needsSequentialNumber && counterSnap != null) {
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
                }

                if (!saveAsDraft && !alreadyLocked && preparedAdjustments.isNotEmpty()) {
                    tx.set(
                        lockRef,
                        StockLockRecord.toCreateMap(
                            businessId = businessId,
                            memberUids = members,
                            actorUid = uid,
                            referenceId = invoiceRef.id,
                            movementType = movementType.name
                        )
                    )
                }

                preparedAdjustments.forEach { (productRef, prod, stateTriple) ->
                    val (outcome, branchMap, unitCost) = stateTriple
                    val prevStock = prod.stockQuantityMillis.coerceAtLeast(0L)
                    val updateMap = if (isSalespersonRestricted) {
                        buildMap<String, Any> {
                            put("stockQuantityMillis", outcome.newStockMillis)
                            put("branchStockMillis", branchMap)
                            if (movementType == StockMovementType.SALE) put("lastSoldAtMillis", now)
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                    } else {
                        buildMap<String, Any> {
                            put("stockQuantityMillis", outcome.newStockMillis)
                            put("branchStockMillis", branchMap)
                            put("purchasePricePaise", outcome.newWeightedAvgCostPaise)
                            put("fifoLots", outcome.updatedFifoLots.map { it.toMap() })
                            if (movementType == StockMovementType.SALE) put("lastSoldAtMillis", now)
                            if (movementType == StockMovementType.PURCHASE) put("lastRestockedAtMillis", now)
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                    }
                    tx.update(productRef, updateMap)

                    val movRef = bizRef.collection("stock_movements").document()
                    val movement = StockMovement(
                        productId = prod.id,
                        productName = prod.name,
                        sku = prod.sku,
                        barcode = prod.barcode,
                        movementType = movementType.name,
                        quantityDeltaMillis = outcome.newStockMillis - prevStock,
                        previousStockMillis = prevStock,
                        newStockMillis = outcome.newStockMillis,
                        unitCostPaise = unitCost,
                        weightedAvgCostAfterPaise = outcome.newWeightedAvgCostPaise,
                        branchId = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
                        branchName = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
                        referenceType = StockReferenceType.INVOICE.name,
                        referenceId = assignedNumber,
                        idempotencyKey = lockId,
                        notes = "${resolvedInvoice.parsedType.label} • ${resolvedInvoice.partyName}",
                        movementDateMillis = now
                    )
                    tx.set(movRef, movement.toCreateMap(uid, businessId, members, uid))
                }

                // Never treat unpaid/credit invoices as collected cash
                if (!saveAsDraft && resolvedPaid > 0L && resolvedInvoice.parsedPaymentMethod != PaymentMode.CREDIT) {
                    val payRef = bizRef.collection("payment_transactions").document()
                    val dir = if (resolvedInvoice.parsedType == InvoiceType.PURCHASE_BILL ||
                        resolvedInvoice.parsedType == InvoiceType.CREDIT_NOTE
                    ) PaymentDirection.OUTFLOW else PaymentDirection.INFLOW
                    val paymentTx = PaymentTransaction(
                        invoiceId = invoiceRef.id,
                        invoiceNumber = assignedNumber,
                        invoiceType = resolvedInvoice.invoiceType,
                        partyId = resolvedInvoice.partyId,
                        partyName = resolvedInvoice.partyName,
                        direction = dir.name,
                        paymentMode = resolvedInvoice.parsedPaymentMethod.name,
                        amountPaise = resolvedPaid,
                        notes = "POS checkout settlement",
                        actorUid = uid,
                        paymentDateMillis = effectiveDate
                    )
                    tx.set(payRef, paymentTx.toCreateMap(uid, businessId, members, uid))
                }

                val auditRef = bizRef.collection("invoice_audit_logs").document()
                val auditAction = when {
                    saveAsDraft && existingSnap != null && existingSnap.exists() -> InvoiceAuditAction.UPDATED_DRAFT
                    saveAsDraft -> InvoiceAuditAction.CREATED_DRAFT
                    else -> InvoiceAuditAction.FINALIZED
                }
                val auditLog = InvoiceAuditLog(
                    invoiceId = invoiceRef.id,
                    invoiceNumber = assignedNumber,
                    action = auditAction.name,
                    summary = "${auditAction.label} for ${resolvedInvoice.partyName} (${resolvedInvoice.lineItems.size} items)",
                    actorUid = uid,
                    actorName = actorName,
                    eventDateMillis = now
                )
                tx.set(auditRef, auditLog.toCreateMap(uid, businessId, members, uid))

                assignedNumber
            }.await()

            Result.success(invoiceRef.id to finalNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, invoiceRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordAdditionalInvoicePayment(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        invoiceId: String,
        additionalPaymentPaise: Long,
        paymentMode: PaymentMode,
        referenceNumber: String? = null,
        notes: String? = null
    ): Result<Unit> {
        val bizRef = db.collection("businesses").document(businessId)
        val docRef = bizRef.collection("invoices").document(invoiceId)
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && invoiceId.isNotBlank()) { "Invalid invoice reference." }
            if (paymentMode == PaymentMode.CREDIT) {
                return Result.failure(IllegalArgumentException("Choose Cash, UPI, Card, or Bank Transfer to record a collected payment."))
            }
            if (additionalPaymentPaise <= 0L) {
                return Result.failure(IllegalArgumentException("Payment amount must be positive."))
            }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()

            db.runTransaction { tx ->
                val snap = tx.get(docRef)
                if (!snap.exists()) throw IllegalStateException("Invoice not found.")
                val existing = snap.toObject(Invoice::class.java)
                    ?: throw IllegalStateException("Failed to decode invoice.")
                if (existing.parsedStatus == InvoiceStatus.DRAFT || existing.parsedStatus == InvoiceStatus.CANCELLED) {
                    throw IllegalStateException("Only finalized active invoices can accept payments.")
                }
                val applied = additionalPaymentPaise.coerceAtMost(existing.outstandingPaise)
                if (applied <= 0L) {
                    throw IllegalStateException("Invoice is already settled in full.")
                }
                val nextPaid = (existing.paidAmountPaise + applied).coerceAtMost(existing.grandTotalPaise)
                val nextStatus = if (nextPaid >= existing.grandTotalPaise) {
                    InvoiceStatus.PAID
                } else {
                    InvoiceStatus.PARTIALLY_PAID
                }
                val partyRef = if (existing.parsedType == InvoiceType.PURCHASE_BILL && existing.partyId.isNotBlank()) {
                    bizRef.collection("parties").document(existing.partyId)
                } else null
                val partySnap = partyRef?.let { tx.get(it) }

                tx.update(
                    docRef,
                    mapOf(
                        "paidAmountPaise" to nextPaid,
                        "status" to nextStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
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
                val dir = if (existing.parsedType == InvoiceType.PURCHASE_BILL ||
                    existing.parsedType == InvoiceType.CREDIT_NOTE
                ) PaymentDirection.OUTFLOW else PaymentDirection.INFLOW
                val paymentTx = PaymentTransaction(
                    invoiceId = invoiceId,
                    invoiceNumber = existing.invoiceNumber,
                    invoiceType = existing.invoiceType,
                    partyId = existing.partyId,
                    partyName = existing.partyName,
                    direction = dir.name,
                    paymentMode = paymentMode.name,
                    amountPaise = applied,
                    referenceNumber = referenceNumber,
                    notes = notes?.ifBlank { null } ?: if (existing.parsedType == InvoiceType.PURCHASE_BILL) "Supplier payout" else "Payment settlement",
                    actorUid = uid,
                    paymentDateMillis = now
                )
                tx.set(payRef, paymentTx.toCreateMap(uid, businessId, members, uid))

                val auditRef = bizRef.collection("invoice_audit_logs").document()
                val auditAction = if (existing.parsedType == InvoiceType.PURCHASE_BILL) {
                    InvoiceAuditAction.SUPPLIER_PAYMENT_RECORDED
                } else {
                    InvoiceAuditAction.PAYMENT_RECORDED
                }
                val audit = InvoiceAuditLog(
                    invoiceId = invoiceId,
                    invoiceNumber = existing.invoiceNumber,
                    action = auditAction.name,
                    summary = "Recorded ${paymentMode.label} payment of ₹${applied / 100.0}" +
                        (referenceNumber?.takeIf { it.isNotBlank() }?.let { " (Ref: $it)" }.orEmpty()),
                    actorUid = uid,
                    actorName = actorName,
                    eventDateMillis = now
                )
                tx.set(auditRef, audit.toCreateMap(uid, businessId, members, uid))
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun issueCreditNoteReturn(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        originalInvoice: Invoice,
        returnedLines: List<InvoiceLineRecord>,
        refundAmountPaise: Long,
        refundMode: PaymentMode,
        basePrefix: String,
        financialYearStartMonth: Int,
        reasonNotes: String? = null
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val cnRef = bizRef.collection("invoices").document()
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && originalInvoice.id.isNotBlank()) { "Original invoice is required." }
            if (originalInvoice.parsedStatus == InvoiceStatus.DRAFT || originalInvoice.parsedStatus == InvoiceStatus.CANCELLED) {
                return Result.failure(IllegalArgumentException("Only finalized invoices can have sales returns."))
            }
            if (returnedLines.isEmpty()) {
                return Result.failure(IllegalArgumentException("Select at least one line item to return."))
            }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val fyCode = InvoiceNumberGenerator.computeFinancialYearCode(now, financialYearStartMonth)
            val counterId = InvoiceNumberGenerator.counterDocumentId(basePrefix, fyCode, InvoiceType.CREDIT_NOTE)
            val counterRef = bizRef.collection("invoice_counters").document(counterId)
            val lockId = StockLockRecord.sanitizeLockId("${cnRef.id}_${StockMovementType.SALES_RETURN.name}")
            val lockRef = bizRef.collection("stock_locks").document(lockId)

            val taxableTotal = returnedLines.sumOf { it.taxablePaise }
            val cgstTotal = returnedLines.sumOf { it.cgstPaise }
            val sgstTotal = returnedLines.sumOf { it.sgstPaise }
            val utgstTotal = returnedLines.sumOf { it.utgstPaise }
            val igstTotal = returnedLines.sumOf { it.igstPaise }
            val cessTotal = returnedLines.sumOf { it.cessPaise }
            val grandTotal = returnedLines.sumOf { it.effectiveLineTotalPaise }
            val safeRefund = if (refundMode == PaymentMode.CREDIT) 0L else refundAmountPaise.coerceIn(0L, grandTotal)
            val cnStatus = when {
                safeRefund >= grandTotal && grandTotal > 0L -> InvoiceStatus.PAID
                safeRefund > 0L -> InvoiceStatus.PARTIALLY_PAID
                else -> InvoiceStatus.ISSUED
            }

            val stockRestoreMap = returnedLines
                .filter { it.productId.isNotBlank() && it.quantityMillis > 0L }
                .groupBy { it.productId }
                .mapValues { (_, list) -> list.sumOf { it.quantityMillis } }

            val assignedNumber = db.runTransaction { tx ->
                val counterSnap = tx.get(counterRef)
                val seq = if (counterSnap.exists()) counterSnap.getLong("nextSeq") ?: 1L else 1L
                val cnNumber = InvoiceNumberGenerator.formatInvoiceNumber(
                    basePrefix = basePrefix,
                    financialYearCode = fyCode,
                    sequenceNumber = seq,
                    invoiceType = InvoiceType.CREDIT_NOTE
                )

                val alreadyLocked = stockRestoreMap.isNotEmpty() && tx.get(lockRef).exists()
                val productPrep = if (!alreadyLocked) {
                    stockRestoreMap.mapNotNull { (productId, addQty) ->
                        val pRef = bizRef.collection("products").document(productId)
                        val snap = tx.get(pRef)
                        if (!snap.exists()) null else {
                            val prod = snap.toObject(Product::class.java) ?: return@mapNotNull null
                            val prev = prod.stockQuantityMillis.coerceAtLeast(0L)
                            val branchMap = prod.effectiveBranchStock(BranchLocation.DEFAULT_MAIN_BRANCH_ID).toMutableMap()
                            val mainBefore = branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] ?: 0L
                            val strategy = InventoryCostingEngine.strategyFor(prod.parsedCostingMethod)
                            val outcome = strategy.applyInward(
                                currentStockMillis = prev,
                                currentWacPaise = prod.purchasePricePaise,
                                currentLots = prod.fifoLots,
                                addedQtyMillis = addQty,
                                unitCostPaise = prod.purchasePricePaise,
                                timestampMillis = now,
                                referenceId = cnNumber
                            )
                            branchMap[BranchLocation.DEFAULT_MAIN_BRANCH_ID] = mainBefore + (outcome.newStockMillis - prev)
                            Triple(pRef, prod, outcome to branchMap)
                        }
                    }
                } else emptyList()

                val creditNote = Invoice(
                    invoiceNumber = cnNumber,
                    invoiceType = InvoiceType.CREDIT_NOTE.name,
                    partyId = originalInvoice.partyId,
                    partyName = originalInvoice.partyName,
                    placeOfSupplyStateCode = originalInvoice.placeOfSupplyStateCode,
                    supplyType = originalInvoice.supplyType,
                    status = cnStatus.name,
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
                    notes = reasonNotes?.trim()?.takeIf { it.isNotEmpty() } ?: "Sales Return against ${originalInvoice.invoiceNumber}",
                    businessName = originalInvoice.businessName,
                    businessAddress = originalInvoice.businessAddress,
                    businessGstin = originalInvoice.businessGstin,
                    customerGstin = originalInvoice.customerGstin,
                    paymentMethod = refundMode.name,
                    originalInvoiceId = originalInvoice.id,
                    originalInvoiceNumber = originalInvoice.invoiceNumber,
                    taxEngineVersion = originalInvoice.taxEngineVersion,
                    financialYearCode = fyCode
                )
                tx.set(cnRef, creditNote.toCreateMap(uid, businessId, members))

                val cnSeries = InvoiceNumberGenerator.resolveSeriesPrefix(basePrefix, InvoiceType.CREDIT_NOTE)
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
                            prefix = cnSeries,
                            financialYearCode = fyCode,
                            nextSeq = seq + 1L,
                            actorUid = uid
                        )
                    )
                }

                if (!alreadyLocked && productPrep.isNotEmpty()) {
                    tx.set(
                        lockRef,
                        StockLockRecord.toCreateMap(
                            businessId = businessId,
                            memberUids = members,
                            actorUid = uid,
                            referenceId = cnRef.id,
                            movementType = StockMovementType.SALES_RETURN.name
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
                        movementType = StockMovementType.SALES_RETURN.name,
                        quantityDeltaMillis = outcome.newStockMillis - prev,
                        previousStockMillis = prev,
                        newStockMillis = outcome.newStockMillis,
                        unitCostPaise = prod.purchasePricePaise,
                        weightedAvgCostAfterPaise = outcome.newWeightedAvgCostPaise,
                        branchId = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
                        branchName = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
                        referenceType = StockReferenceType.INVOICE.name,
                        referenceId = cnNumber,
                        idempotencyKey = lockId,
                        notes = "Return from ${originalInvoice.invoiceNumber}",
                        movementDateMillis = now
                    )
                    tx.set(movRef, mov.toCreateMap(uid, businessId, members, uid))
                }

                if (safeRefund > 0L && refundMode != PaymentMode.CREDIT) {
                    val payRef = bizRef.collection("payment_transactions").document()
                    val refundTx = PaymentTransaction(
                        invoiceId = cnRef.id,
                        invoiceNumber = cnNumber,
                        invoiceType = InvoiceType.CREDIT_NOTE.name,
                        partyId = originalInvoice.partyId,
                        partyName = originalInvoice.partyName,
                        direction = PaymentDirection.OUTFLOW.name,
                        paymentMode = refundMode.name,
                        amountPaise = safeRefund,
                        notes = "Refund for ${originalInvoice.invoiceNumber}",
                        actorUid = uid,
                        paymentDateMillis = now
                    )
                    tx.set(payRef, refundTx.toCreateMap(uid, businessId, members, uid))
                }

                val auditCnRef = bizRef.collection("invoice_audit_logs").document()
                val auditOrigRef = bizRef.collection("invoice_audit_logs").document()
                tx.set(
                    auditCnRef,
                    InvoiceAuditLog(
                        invoiceId = cnRef.id,
                        invoiceNumber = cnNumber,
                        action = InvoiceAuditAction.RETURN_ISSUED.name,
                        summary = "Credit Note issued against ${originalInvoice.invoiceNumber}",
                        actorUid = uid,
                        actorName = actorName,
                        eventDateMillis = now
                    ).toCreateMap(uid, businessId, members, uid)
                )
                tx.set(
                    auditOrigRef,
                    InvoiceAuditLog(
                        invoiceId = originalInvoice.id,
                        invoiceNumber = originalInvoice.invoiceNumber,
                        action = InvoiceAuditAction.RETURN_ISSUED.name,
                        summary = "Linked Credit Note $cnNumber issued",
                        actorUid = uid,
                        actorName = actorName,
                        eventDateMillis = now
                    ).toCreateMap(uid, businessId, members, uid)
                )

                cnNumber
            }.await()

            Result.success(assignedNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, cnRef.path)
            Result.failure(e)
        }
    }

    suspend fun createExpense(
        businessId: String,
        memberUids: List<String>,
        expense: Expense
    ): Result<String> = createExpenseWithJournal(
        businessId = businessId,
        memberUids = memberUids,
        actorName = "Team Member",
        expense = expense
    )

    suspend fun createExpenseWithJournal(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        expense: Expense
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val expRef = bizRef.collection("expenses").document()
        val jvRef = bizRef.collection("journal_entries").document()
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            if (expense.title.trim().length !in 1..150) {
                return Result.failure(IllegalArgumentException("Expense title must be 1 to 150 characters."))
            }
            if (expense.amountPaise < 0L) {
                return Result.failure(IllegalArgumentException("Expense amount cannot be negative."))
            }
            if (expense.amountPaise + expense.gstInputCreditPaise <= 0L) {
                return Result.failure(IllegalArgumentException("Expense total must be greater than zero."))
            }
            if (!expense.vendorGstin.isNullOrBlank()) {
                val gstCheck = GstCalculator.validateGstin(expense.vendorGstin)
                if (!gstCheck.isValid) {
                    return Result.failure(IllegalArgumentException(gstCheck.errorMessage ?: "Invalid vendor GSTIN."))
                }
            }
            val now = System.currentTimeMillis()
            val fyCode = InvoiceNumberGenerator.computeFinancialYearCode(now, 4)
            val suffix = (now % 100_000L).toString().padStart(5, '0')
            val expNumber = expense.expenseNumber?.takeIf { it.isNotBlank() } ?: "EXP/$fyCode/$suffix"
            val jvNumber = "JV-E/$fyCode/$suffix"
            val members = resolveMembers(uid, memberUids)

            val expenseWithIds = expense.copy(
                id = expRef.id,
                expenseNumber = expNumber,
                status = ExpenseStatus.POSTED.name,
                journalEntryId = jvRef.id,
                expenseDateMillis = expense.expenseDateMillis?.takeIf { it > 0L } ?: now
            )
            val journalEntry = DoubleEntryEngine.buildExpenseJournal(
                expense = expenseWithIds,
                entryNumber = jvNumber,
                businessId = businessId,
                ownerId = uid,
                actorName = actorName
            )

            db.runTransaction { tx ->
                tx.set(expRef, expenseWithIds.toCreateMap(uid, businessId, members))
                tx.set(jvRef, journalEntry.toCreateMap(uid, businessId, members, actorName))
            }.await()

            Result.success(expRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, expRef.path)
            Result.failure(e)
        }
    }

    suspend fun reverseExpenseWithJournal(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        expense: Expense,
        reason: String
    ): Result<Unit> {
        val bizRef = db.collection("businesses").document(businessId)
        val expRef = bizRef.collection("expenses").document(expense.id)
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && expense.id.isNotBlank()) { "Invalid expense reference." }
            if (expense.isReversed) {
                return Result.failure(IllegalArgumentException("Expense is already reversed."))
            }
            val cleanReason = reason.trim()
            if (cleanReason.length !in 3..300) {
                return Result.failure(IllegalArgumentException("Please enter a reversal reason (3–300 chars)."))
            }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val fyCode = InvoiceNumberGenerator.computeFinancialYearCode(now, 4)
            val revNumber = "REV-E/$fyCode/${(now % 100_000L).toString().padStart(5, '0')}"
            val revJvRef = bizRef.collection("journal_entries").document()
            val origJvRef = expense.journalEntryId?.takeIf { it.isNotBlank() }
                ?.let { bizRef.collection("journal_entries").document(it) }

            db.runTransaction { tx ->
                val expSnap = tx.get(expRef)
                if (!expSnap.exists()) {
                    throw IllegalStateException("Expense record not found.")
                }
                val origJv = origJvRef?.let { ref ->
                    val snap = tx.get(ref)
                    if (snap.exists()) snap.toObject(JournalEntry::class.java)?.copy(id = snap.id) else null
                }
                val sourceForReversal = origJv ?: DoubleEntryEngine.buildExpenseJournal(
                    expense = expense,
                    entryNumber = expense.expenseNumber ?: "EXP",
                    businessId = businessId,
                    ownerId = uid,
                    actorName = actorName
                )
                val reversalJv = DoubleEntryEngine.buildReversalJournal(
                    original = sourceForReversal,
                    entryNumber = revNumber,
                    reason = cleanReason,
                    actorUid = uid,
                    actorName = actorName,
                    nowMillis = now
                )

                tx.update(
                    expRef,
                    mapOf(
                        "status" to ExpenseStatus.REVERSED.name,
                        "reversedAtMillis" to now,
                        "reversalReason" to cleanReason,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(revJvRef, reversalJv.toCreateMap(uid, businessId, members, actorName))
                if (origJvRef != null && origJv != null && !origJv.isReversed) {
                    tx.update(
                        origJvRef,
                        mapOf(
                            "status" to JournalStatus.REVERSED.name,
                            "reversedByEntryId" to revJvRef.id,
                            "reversalReason" to cleanReason,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, expRef.path)
            Result.failure(e)
        }
    }

    suspend fun createCustomExpenseCategory(
        businessId: String,
        memberUids: List<String>,
        category: CustomExpenseCategory
    ): Result<String> {
        val docRef = db.collection("businesses").document(businessId).collection("expense_categories").document()
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            if (category.name.trim().length !in 2..64) {
                return Result.failure(IllegalArgumentException("Category name must be 2 to 64 characters."))
            }
            val members = resolveMembers(uid, memberUids)
            docRef.set(category.toCreateMap(uid, businessId, members)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun postManualJournalEntry(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        entry: JournalEntry
    ): Result<String> {
        val docRef = db.collection("businesses").document(businessId).collection("journal_entries").document()
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank()) { "Business workspace is required." }
            DoubleEntryEngine.validateBalanced(entry.lines)
            val now = System.currentTimeMillis()
            val fyCode = InvoiceNumberGenerator.computeFinancialYearCode(now, 4)
            val jvNumber = entry.entryNumber.ifBlank { "JV/$fyCode/${(now % 100_000L).toString().padStart(5, '0')}" }
            val balanced = DoubleEntryEngine.buildManualJournal(
                businessId = businessId,
                entryNumber = jvNumber,
                narration = entry.narration,
                lines = entry.lines,
                entryDateMillis = entry.entryDateMillis.takeIf { it > 0L } ?: now,
                actorUid = uid,
                actorName = actorName
            )
            val members = resolveMembers(uid, memberUids)
            docRef.set(balanced.toCreateMap(uid, businessId, members, actorName)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun reverseJournalEntry(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        original: JournalEntry,
        reason: String
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val origRef = bizRef.collection("journal_entries").document(original.id)
        val revRef = bizRef.collection("journal_entries").document()
        return try {
            val uid = requireUserId()
            require(businessId.isNotBlank() && original.id.isNotBlank()) { "Invalid journal entry reference." }
            if (original.id.startsWith("auto_")) {
                return Result.failure(IllegalArgumentException("Projected entries are reversed from their source document (e.g. Expenses or Invoices)."))
            }
            if (original.isReversed) {
                return Result.failure(IllegalArgumentException("Journal entry ${original.entryNumber} is already reversed."))
            }
            val cleanReason = reason.trim()
            if (cleanReason.length !in 3..300) {
                return Result.failure(IllegalArgumentException("Please enter a reversal reason (3–300 chars)."))
            }
            val now = System.currentTimeMillis()
            val fyCode = InvoiceNumberGenerator.computeFinancialYearCode(now, 4)
            val revNumber = "REV/$fyCode/${(now % 100_000L).toString().padStart(5, '0')}"
            val members = resolveMembers(uid, memberUids)

            db.runTransaction { tx ->
                val snap = tx.get(origRef)
                if (!snap.exists()) {
                    throw IllegalStateException("Original journal entry not found.")
                }
                val live = snap.toObject(JournalEntry::class.java)?.copy(id = snap.id)
                    ?: throw IllegalStateException("Unable to decode original journal entry.")
                if (live.isReversed) {
                    throw IllegalStateException("Journal entry ${live.entryNumber} is already reversed.")
                }
                val reversal = DoubleEntryEngine.buildReversalJournal(
                    original = live,
                    entryNumber = revNumber,
                    reason = cleanReason,
                    actorUid = uid,
                    actorName = actorName,
                    nowMillis = now
                )
                tx.set(revRef, reversal.toCreateMap(uid, businessId, members, actorName))
                tx.update(
                    origRef,
                    mapOf(
                        "status" to JournalStatus.REVERSED.name,
                        "reversedByEntryId" to revRef.id,
                        "reversalReason" to cleanReason,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(revRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, origRef.path)
            Result.failure(e)
        }
    }

    private fun <T> Flow<T>.catchWithFirestoreLog(uid: String, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, OperationType.LIST, path)
            }
            throw error
        }
}
