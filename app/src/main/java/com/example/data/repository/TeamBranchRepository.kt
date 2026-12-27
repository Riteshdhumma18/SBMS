package com.example.data.repository

import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.data.model.BranchLocation
import com.example.data.model.BusinessMembership
import com.example.data.model.BusinessSettings
import com.example.data.model.Employee
import com.example.data.model.EmployeeAccountStatus
import com.example.data.model.EmployeeActivityAction
import com.example.data.model.EmployeeActivityLog
import com.example.data.model.MembershipStatus
import com.example.data.model.Product
import com.example.data.model.StockLockRecord
import com.example.data.model.StockMovement
import com.example.data.model.StockMovementType
import com.example.data.model.StockReferenceType
import com.example.data.model.StockTransferRecord
import com.example.data.model.StockTransferStatus
import com.example.data.model.UserRole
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
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Firestore repository managing Employees, granular permissions, immutable activity audit logs,
 * Multi-Branch metadata, and atomic inter-branch stock transfers.
 */
class TeamBranchRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val uidRegex = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "User must be signed in with Google before managing employees or branches."
        }
        return uid
    }

    private fun resolveMembers(uid: String, memberUids: List<String>): List<String> =
        (memberUids + uid).filter { it.isNotBlank() }.distinct().take(50)

    fun observeEmployees(userId: String, businessId: String): Flow<List<Employee>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user employee read." }
        val col = db.collection("businesses").document(businessId).collection("employees")
        emitAll(
            col.whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Employee::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<Employee> { it.active }.thenBy { it.fullName.lowercase() })
                }
                .catchFirestore(uid, OperationType.LIST, col.path)
        )
    }

    fun observeActivityLogs(
        userId: String,
        businessId: String,
        canViewAllLogs: Boolean
    ): Flow<List<EmployeeActivityLog>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user activity log read." }
        val col = db.collection("businesses").document(businessId).collection("employee_activity_logs")
        val baseQuery = col.whereArrayContains("memberUids", uid)
        // Firestore rules are NOT filters: non-managers must constrain list query to actorUid == uid
        val scopedQuery = if (canViewAllLogs) baseQuery else baseQuery.whereEqualTo("actorUid", uid)
        emitAll(
            scopedQuery.snapshots()
                .map { snap ->
                    snap.toObjects(EmployeeActivityLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.effectiveDateMillis }
                }
                .catchFirestore(uid, OperationType.LIST, col.path)
        )
    }

    fun observeStockTransfers(userId: String, businessId: String): Flow<List<StockTransferRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user stock transfer read." }
        val col = db.collection("businesses").document(businessId).collection("stock_transfers")
        emitAll(
            col.whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StockTransferRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.effectiveDateMillis }
                }
                .catchFirestore(uid, OperationType.LIST, col.path)
        )
    }

    suspend fun saveOrInviteEmployee(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        actorRole: UserRole,
        employee: Employee,
        isInvite: Boolean
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val isNew = employee.id.isBlank()
        val empRef = if (isNew) bizRef.collection("employees").document()
        else bizRef.collection("employees").document(employee.id)

        return try {
            val uid = requireUserId()
            if (employee.fullName.trim().isEmpty()) {
                return Result.failure(IllegalArgumentException("Employee name is required."))
            }
            val linkedUid = employee.linkedUserId?.trim()?.takeIf { it.isNotEmpty() }
            if (linkedUid != null && !uidRegex.matches(linkedUid)) {
                return Result.failure(IllegalArgumentException("Invalid Firebase User UID format."))
            }
            val members = resolveMembers(uid, if (linkedUid != null) memberUids + linkedUid else memberUids)
            val now = System.currentTimeMillis()
            val normalizedEmp = employee.copy(
                inviteStatus = when {
                    !employee.active -> EmployeeAccountStatus.DISABLED.name
                    isInvite && isNew -> EmployeeAccountStatus.INVITED.name
                    else -> EmployeeAccountStatus.fromRaw(employee.inviteStatus, employee.active).name
                },
                inviteToken = if (isInvite && isNew) {
                    "INV-${UUID.randomUUID().toString().take(8).uppercase()}"
                } else {
                    employee.inviteToken
                },
                invitedByUid = employee.invitedByUid ?: uid
            )

            val batch = db.batch()
            if (isNew) {
                batch.set(empRef, normalizedEmp.toCreateMap(uid, businessId, members))
            } else {
                batch.update(empRef, normalizedEmp.toUpdateMap(members))
            }

            // If linked to a real Firebase Auth UID, keep membership + granular permissions synchronized
            if (linkedUid != null) {
                val bizSnap = bizRef.get().await()
                val existingMembers = (bizSnap.get("memberUids") as? List<*>).orEmpty().filterIsInstance<String>()
                val mergedMembers = (existingMembers + linkedUid + uid).distinct().take(50)
                if (mergedMembers != existingMembers) {
                    batch.update(
                        bizRef,
                        mapOf("memberUids" to mergedMembers, "updatedAt" to FieldValue.serverTimestamp())
                    )
                    val settingsRef = bizRef.collection("settings").document(BusinessSettings.GENERAL_DOC_ID)
                    if (settingsRef.get().await().exists()) {
                        batch.update(
                            settingsRef,
                            mapOf("memberUids" to mergedMembers, "updatedAt" to FieldValue.serverTimestamp())
                        )
                    }
                }
                val memRef = bizRef.collection("memberships").document(linkedUid)
                val memSnap = memRef.get().await()
                val targetStatus = when {
                    !normalizedEmp.active -> MembershipStatus.SUSPENDED
                    normalizedEmp.parsedAccountStatus == EmployeeAccountStatus.INVITED -> MembershipStatus.INVITED
                    else -> MembershipStatus.ACTIVE
                }
                val targetRole = normalizedEmp.parsedRole.mappedUserRole
                if (memSnap.exists()) {
                    batch.update(
                        memRef,
                        mapOf(
                            "memberUids" to mergedMembers,
                            "displayName" to normalizedEmp.fullName.trim().take(100),
                            "email" to normalizedEmp.email.orEmpty().trim().take(150),
                            "role" to targetRole.name,
                            "status" to targetStatus.name,
                            "assignedBranchIds" to normalizedEmp.effectiveBranchIds.take(25),
                            "allBranchesAccess" to normalizedEmp.allBranchesAccess,
                            "grantedPermissions" to normalizedEmp.grantedPermissions.distinct().take(25),
                            "permissionOverridesEnabled" to normalizedEmp.permissionOverridesEnabled,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    val membership = BusinessMembership(
                        businessId = businessId,
                        userId = linkedUid,
                        memberUids = mergedMembers,
                        displayName = normalizedEmp.fullName,
                        email = normalizedEmp.email.orEmpty(),
                        role = targetRole.name,
                        status = targetStatus.name,
                        invitedByUid = uid,
                        assignedBranchIds = normalizedEmp.effectiveBranchIds,
                        allBranchesAccess = normalizedEmp.allBranchesAccess,
                        grantedPermissions = normalizedEmp.grantedPermissions,
                        permissionOverridesEnabled = normalizedEmp.permissionOverridesEnabled
                    )
                    batch.set(memRef, membership.toCreateMap())
                }
            }

            val action = when {
                isNew && isInvite -> EmployeeActivityAction.EMPLOYEE_INVITED
                isNew -> EmployeeActivityAction.EMPLOYEE_CREATED
                employee.permissionOverridesEnabled -> EmployeeActivityAction.PERMISSIONS_UPDATED
                else -> EmployeeActivityAction.EMPLOYEE_UPDATED
            }
            val logRef = bizRef.collection("employee_activity_logs").document()
            val branchLabel = normalizedEmp.assignedBranchName ?: if (normalizedEmp.allBranchesAccess) "All Branches" else "Unassigned"
            val auditLog = EmployeeActivityLog(
                actorName = actorName,
                actorRole = actorRole.name,
                targetEmployeeId = empRef.id,
                targetName = normalizedEmp.fullName,
                branchId = normalizedEmp.assignedBranchId,
                branchName = normalizedEmp.assignedBranchName,
                action = action.name,
                category = action.category.name,
                summary = "${action.label}: ${normalizedEmp.fullName} (${normalizedEmp.parsedRole.label}, $branchLabel, " +
                    "${if (normalizedEmp.permissionOverridesEnabled) "${normalizedEmp.grantedPermissions.size} custom modules" else "role defaults"})",
                eventDateMillis = now
            )
            batch.set(logRef, auditLog.toCreateMap(uid, businessId, members, uid))

            batch.commit().await()
            Result.success(empRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, empRef.path)
            Result.failure(e)
        }
    }

    suspend fun setEmployeeAccountEnabled(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        actorRole: UserRole,
        employee: Employee,
        enabled: Boolean,
        reason: String = ""
    ): Result<Unit> {
        val bizRef = db.collection("businesses").document(businessId)
        val empRef = bizRef.collection("employees").document(employee.id)
        return try {
            val uid = requireUserId()
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val batch = db.batch()
            batch.update(
                empRef,
                mapOf(
                    "active" to enabled,
                    "inviteStatus" to if (enabled) EmployeeAccountStatus.ACTIVE.name else EmployeeAccountStatus.DISABLED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            employee.linkedUserId?.trim()?.takeIf { it.isNotEmpty() }?.let { linkedUid ->
                val memRef = bizRef.collection("memberships").document(linkedUid)
                if (memRef.get().await().exists()) {
                    val updates = buildMap<String, Any> {
                        put("status", if (enabled) MembershipStatus.ACTIVE.name else MembershipStatus.SUSPENDED.name)
                        if (!enabled && reason.isNotBlank()) put("disabledReason", reason.trim().take(200))
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                    batch.update(memRef, updates)
                }
            }
            val action = if (enabled) EmployeeActivityAction.ACCOUNT_ENABLED else EmployeeActivityAction.ACCOUNT_DISABLED
            val logRef = bizRef.collection("employee_activity_logs").document()
            val log = EmployeeActivityLog(
                actorName = actorName,
                actorRole = actorRole.name,
                targetEmployeeId = employee.id,
                targetName = employee.fullName,
                branchId = employee.assignedBranchId,
                branchName = employee.assignedBranchName,
                action = action.name,
                category = action.category.name,
                summary = "${action.label}: ${employee.fullName}" + if (reason.isNotBlank()) " — $reason" else "",
                eventDateMillis = now
            )
            batch.set(logRef, log.toCreateMap(uid, businessId, members, uid))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, empRef.path)
            Result.failure(e)
        }
    }

    suspend fun saveBranch(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        actorRole: UserRole,
        branch: BranchLocation
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val isNew = branch.id.isBlank()
        val branchId = if (isNew) {
            StockLockRecord.sanitizeLockId(branch.code.uppercase().ifBlank { "BR_${System.currentTimeMillis() % 10000}" })
        } else {
            branch.id
        }
        val docRef = bizRef.collection("branches").document(branchId)
        return try {
            val uid = requireUserId()
            if (branch.name.trim().isEmpty()) {
                return Result.failure(IllegalArgumentException("Branch name is required."))
            }
            val members = resolveMembers(uid, memberUids)
            val batch = db.batch()
            if (isNew) {
                batch.set(docRef, branch.toCreateMap(uid, businessId, members))
            } else {
                batch.update(docRef, branch.toUpdateMap(members))
            }
            val action = if (isNew) EmployeeActivityAction.BRANCH_CREATED else EmployeeActivityAction.BRANCH_UPDATED
            val logRef = bizRef.collection("employee_activity_logs").document()
            val log = EmployeeActivityLog(
                actorName = actorName,
                actorRole = actorRole.name,
                branchId = branchId,
                branchName = branch.name.trim(),
                action = action.name,
                category = action.category.name,
                summary = "${action.label}: ${branch.name.trim()} (${branch.code.uppercase()})" +
                    (branch.managerName?.takeIf { it.isNotBlank() }?.let { " · Manager: $it" } ?: ""),
                eventDateMillis = System.currentTimeMillis()
            )
            batch.set(logRef, log.toCreateMap(uid, businessId, members, uid))
            batch.commit().await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun executeStockTransfer(
        businessId: String,
        memberUids: List<String>,
        actorName: String,
        actorRole: UserRole,
        productId: String,
        sourceBranchId: String,
        sourceBranchName: String,
        targetBranchId: String,
        targetBranchName: String,
        quantityMillis: Long,
        notes: String? = null
    ): Result<String> {
        val bizRef = db.collection("businesses").document(businessId)
        val productRef = bizRef.collection("products").document(productId)
        return try {
            val uid = requireUserId()
            if (sourceBranchId == targetBranchId) {
                return Result.failure(IllegalArgumentException("Source and destination branches must differ."))
            }
            if (quantityMillis <= 0L) {
                return Result.failure(IllegalArgumentException("Transfer quantity must be greater than zero."))
            }
            val members = resolveMembers(uid, memberUids)
            val now = System.currentTimeMillis()
            val transferNumber = "TRF-${(now % 1_000_000L).toString().padStart(6, '0')}"
            val transferRef = bizRef.collection("stock_transfers").document()

            db.runTransaction { tx ->
                val snap = tx.get(productRef)
                if (!snap.exists()) throw IllegalStateException("Product not found.")
                val product = snap.toObject(Product::class.java)
                    ?: throw IllegalStateException("Failed to decode product.")
                if (product.businessId != businessId) {
                    throw SecurityException("Cross-business branch transfer blocked.")
                }

                val branchMap = product.effectiveBranchStock(BranchLocation.DEFAULT_MAIN_BRANCH_ID).toMutableMap()
                val sourceBefore = branchMap[sourceBranchId] ?: 0L
                if (sourceBefore < quantityMillis) {
                    throw IllegalArgumentException(
                        "Insufficient stock in $sourceBranchName (${sourceBefore / 1000.0} ${product.unit} available)."
                    )
                }

                val targetBefore = branchMap[targetBranchId] ?: 0L
                branchMap[sourceBranchId] = sourceBefore - quantityMillis
                branchMap[targetBranchId] = targetBefore + quantityMillis
                val totalStock = branchMap.values.sum()

                tx.update(
                    productRef,
                    mapOf(
                        "branchStockMillis" to branchMap,
                        "stockQuantityMillis" to totalStock,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val unitCost = product.purchasePricePaise.coerceAtLeast(0L)
                val totalValue = BigDecimal(quantityMillis)
                    .multiply(BigDecimal(unitCost))
                    .divide(BigDecimal(1000), 0, RoundingMode.HALF_UP)
                    .longValueExact()

                val transferRecord = StockTransferRecord(
                    transferNumber = transferNumber,
                    productId = productId,
                    productName = product.name,
                    sku = product.sku,
                    unit = product.unit,
                    sourceBranchId = sourceBranchId,
                    sourceBranchName = sourceBranchName,
                    targetBranchId = targetBranchId,
                    targetBranchName = targetBranchName,
                    quantityMillis = quantityMillis,
                    unitCostPaise = unitCost,
                    totalValuePaise = totalValue,
                    status = StockTransferStatus.COMPLETED.name,
                    notes = notes?.takeIf { it.isNotBlank() },
                    requestedByName = actorName,
                    transferDateMillis = now
                )
                tx.set(transferRef, transferRecord.toCreateMap(uid, businessId, members, uid))

                val outRef = bizRef.collection("stock_movements").document()
                val inRef = bizRef.collection("stock_movements").document()
                val outMov = StockMovement(
                    productId = productId,
                    productName = product.name,
                    sku = product.sku,
                    barcode = product.barcode,
                    movementType = StockMovementType.TRANSFER_OUT.name,
                    quantityDeltaMillis = -quantityMillis,
                    previousStockMillis = sourceBefore,
                    newStockMillis = sourceBefore - quantityMillis,
                    unitCostPaise = unitCost,
                    weightedAvgCostAfterPaise = unitCost,
                    branchId = sourceBranchId,
                    branchName = sourceBranchName,
                    counterpartyBranchId = targetBranchId,
                    counterpartyBranchName = targetBranchName,
                    referenceType = StockReferenceType.TRANSFER.name,
                    referenceId = transferNumber,
                    notes = notes?.ifBlank { null } ?: "Transferred to $targetBranchName",
                    movementDateMillis = now
                )
                val inMov = StockMovement(
                    productId = productId,
                    productName = product.name,
                    sku = product.sku,
                    barcode = product.barcode,
                    movementType = StockMovementType.TRANSFER_IN.name,
                    quantityDeltaMillis = quantityMillis,
                    previousStockMillis = targetBefore,
                    newStockMillis = targetBefore + quantityMillis,
                    unitCostPaise = unitCost,
                    weightedAvgCostAfterPaise = unitCost,
                    branchId = targetBranchId,
                    branchName = targetBranchName,
                    counterpartyBranchId = sourceBranchId,
                    counterpartyBranchName = sourceBranchName,
                    referenceType = StockReferenceType.TRANSFER.name,
                    referenceId = transferNumber,
                    notes = notes?.ifBlank { null } ?: "Received from $sourceBranchName",
                    movementDateMillis = now
                )
                tx.set(outRef, outMov.toCreateMap(uid, businessId, members, uid))
                tx.set(inRef, inMov.toCreateMap(uid, businessId, members, uid))

                val logRef = bizRef.collection("employee_activity_logs").document()
                val qtyLabel = BigDecimal(quantityMillis).divide(BigDecimal(1000), 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                val log = EmployeeActivityLog(
                    actorName = actorName,
                    actorRole = actorRole.name,
                    branchId = sourceBranchId,
                    branchName = sourceBranchName,
                    action = EmployeeActivityAction.STOCK_TRANSFERRED.name,
                    category = EmployeeActivityAction.STOCK_TRANSFERRED.category.name,
                    summary = "$transferNumber: $qtyLabel ${product.unit} of ${product.name} ($sourceBranchName → $targetBranchName)",
                    eventDateMillis = now
                )
                tx.set(logRef, log.toCreateMap(uid, businessId, members, uid))
            }.await()

            Result.success(transferNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, productRef.path)
            Result.failure(e)
        }
    }

    suspend fun logActivity(
        businessId: String,
        memberUids: List<String>,
        log: EmployeeActivityLog
    ): Result<Unit> {
        val logRef = db.collection("businesses").document(businessId).collection("employee_activity_logs").document()
        return try {
            val uid = requireUserId()
            val members = resolveMembers(uid, memberUids)
            logRef.set(log.toCreateMap(uid, businessId, members, uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, logRef.path)
            Result.failure(e)
        }
    }

    private fun <T> Flow<T>.catchFirestore(uid: String, operation: OperationType, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, operation, path)
            }
            throw error
        }
}
