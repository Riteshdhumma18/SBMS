package com.example.data.repository

import com.example.core.network.OperationType
import com.example.core.network.handleFirestoreError
import com.example.data.model.BusinessMembership
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessSettings
import com.example.data.model.MembershipStatus
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.domain.validation.BusinessValidators
import com.example.domain.validation.ValidationResult
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class BusinessRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val uidRegex = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "User must be signed in with Google before accessing Firestore."
        }
        return uid
    }

    suspend fun syncUserProfile(): Result<Unit> {
        val currentUser = auth.currentUser ?: return Result.failure(
            IllegalStateException("User not signed in.")
        )
        val uid = currentUser.uid
        val userDocRef = db.collection("users").document(uid)
        val path = userDocRef.path
        return try {
            val snapshot = userDocRef.get().await()
            val displayName = currentUser.displayName?.takeIf { it.isNotBlank() }
                ?: currentUser.email?.substringBefore("@")
                ?: "Business Owner"

            if (!snapshot.exists()) {
                val profile = UserProfile(
                    userId = uid,
                    displayName = displayName,
                    email = currentUser.email
                )
                userDocRef.set(profile.toCreateMap()).await()
            } else {
                val existingName = snapshot.getString("displayName")?.takeIf { it.isNotBlank() }
                val updatePayload = buildMap<String, Any> {
                    put("displayName", (existingName ?: displayName).take(100))
                    currentUser.email?.takeIf { it.isNotBlank() }?.let { put("email", it.take(150)) }
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                userDocRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user profile observation." }
        val userDocRef = db.collection("users").document(uid)
        emitAll(
            userDocRef.snapshots()
                .map { snap ->
                    snap.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catchFirestore(uid, OperationType.GET, userDocRef.path)
        )
    }

    suspend fun updateUserProfile(
        displayName: String,
        phone: String?,
        designation: String?
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(
            IllegalStateException("User not signed in.")
        )
        val trimmedName = displayName.trim()
        if (trimmedName.length !in 1..100) {
            return Result.failure(IllegalArgumentException("Display name must be 1 to 100 characters."))
        }
        val userDocRef = db.collection("users").document(uid)
        return try {
            val payload = UserProfile(
                userId = uid,
                displayName = trimmedName,
                phone = phone?.trim()?.takeIf { it.isNotEmpty() },
                designation = designation?.trim()?.takeIf { it.isNotEmpty() }
            ).toProfileUpdateMap()
            userDocRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userDocRef.path)
            Result.failure(e)
        }
    }

    fun observeBusinesses(userId: String): Flow<List<BusinessProfile>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user business query." }
        val path = "businesses"
        emitAll(
            db.collection("businesses")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BusinessProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.name.lowercase() }
                }
                .catchFirestore(uid, OperationType.LIST, path)
        )
    }

    fun observeMembership(userId: String, businessId: String): Flow<BusinessMembership?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user membership query." }
        val docRef = db.collection("businesses")
            .document(businessId)
            .collection("memberships")
            .document(uid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    snap.toObject(
                        BusinessMembership::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catchFirestore(uid, OperationType.GET, docRef.path)
        )
    }

    fun observeBusinessMembers(userId: String, businessId: String): Flow<List<BusinessMembership>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user business members query." }
        val colRef = db.collection("businesses")
            .document(businessId)
            .collection("memberships")
        emitAll(
            colRef.whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BusinessMembership::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.parsedRole.ordinal }
                }
                .catchFirestore(uid, OperationType.LIST, colRef.path)
        )
    }

    fun observeBusinessSettings(userId: String, businessId: String): Flow<BusinessSettings?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user business settings query." }
        val docRef = db.collection("businesses")
            .document(businessId)
            .collection("settings")
            .document(BusinessSettings.GENERAL_DOC_ID)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    snap.toObject(
                        BusinessSettings::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catchFirestore(uid, OperationType.GET, docRef.path)
        )
    }

    suspend fun createBusiness(
        profile: BusinessProfile,
        settings: BusinessSettings = BusinessSettings(
            financialYearStartMonth = profile.financialYearStartMonth,
            invoicePrefix = profile.invoicePrefix,
            gstRegistered = profile.gstRegistered,
            compositionScheme = profile.compositionScheme
        )
    ): Result<String> {
        var docPath = "businesses"
        return try {
            val currentUser = auth.currentUser
                ?: return Result.failure(IllegalStateException("User must be signed in with Google."))
            val uid = currentUser.uid

            val validation = BusinessValidators.validateBusinessInput(
                name = profile.name,
                ownerName = profile.ownerName,
                address = profile.address,
                stateCode = profile.stateCode,
                city = profile.city,
                pinCode = profile.pinCode,
                contactNumber = profile.contactNumber,
                email = profile.email,
                gstRegistered = profile.gstRegistered,
                gstin = profile.gstin.orEmpty(),
                pan = profile.pan.orEmpty(),
                invoicePrefix = settings.invoicePrefix
            )
            if (validation is ValidationResult.Invalid) {
                return Result.failure(IllegalArgumentException(validation.message))
            }

            syncUserProfile()

            val bizRef = db.collection("businesses").document()
            docPath = bizRef.path
            val membershipRef = bizRef.collection("memberships").document(uid)
            val settingsRef = bizRef.collection("settings").document(BusinessSettings.GENERAL_DOC_ID)
            val userDocRef = db.collection("users").document(uid)

            val ownerMembership = BusinessMembership(
                businessId = bizRef.id,
                userId = uid,
                memberUids = listOf(uid),
                displayName = profile.ownerName.trim().ifBlank { currentUser.displayName ?: "Owner" },
                email = currentUser.email ?: profile.email,
                role = UserRole.OWNER.name,
                status = MembershipStatus.ACTIVE.name,
                invitedByUid = uid
            )

            val initialSettings = settings.copy(
                businessId = bizRef.id,
                ownerId = uid,
                memberUids = listOf(uid),
                invoicePrefix = settings.invoicePrefix.ifBlank { profile.invoicePrefix },
                financialYearStartMonth = settings.financialYearStartMonth,
                gstRegistered = profile.gstRegistered,
                compositionScheme = profile.compositionScheme
            )

            val syncedProfile = profile.copy(
                invoicePrefix = initialSettings.invoicePrefix,
                financialYearStartMonth = initialSettings.financialYearStartMonth,
                compositionScheme = initialSettings.compositionScheme
            )

            val batch = db.batch()
            batch.set(bizRef, syncedProfile.toCreateMap(uid))
            batch.set(membershipRef, ownerMembership.toCreateMap())
            batch.set(settingsRef, initialSettings.toCreateMap())
            batch.update(
                userDocRef,
                mapOf(
                    "activeBusinessId" to bizRef.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            Result.success(bizRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBusiness(profile: BusinessProfile): Result<Unit> {
        var docPath = "businesses/${profile.id}"
        return try {
            requireUserId()
            require(profile.id.isNotBlank()) { "Business ID must not be blank for update." }
            val validation = BusinessValidators.validateBusinessInput(
                name = profile.name,
                ownerName = profile.ownerName,
                address = profile.address,
                stateCode = profile.stateCode,
                city = profile.city,
                pinCode = profile.pinCode,
                contactNumber = profile.contactNumber,
                email = profile.email,
                gstRegistered = profile.gstRegistered,
                gstin = profile.gstin.orEmpty(),
                pan = profile.pan.orEmpty(),
                invoicePrefix = profile.invoicePrefix
            )
            if (validation is ValidationResult.Invalid) {
                return Result.failure(IllegalArgumentException(validation.message))
            }

            val bizRef = db.collection("businesses").document(profile.id)
            docPath = bizRef.path
            bizRef.update(profile.toUpdateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBusinessSettings(businessId: String, settings: BusinessSettings): Result<Unit> {
        val uid = requireUserId()
        require(businessId.isNotBlank()) { "Business ID must not be blank." }
        val validation = BusinessValidators.validateFinancialYearStep(
            financialYearStartMonth = settings.financialYearStartMonth,
            invoicePrefix = settings.invoicePrefix
        )
        if (validation is ValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.message))
        }

        val bizRef = db.collection("businesses").document(businessId)
        val settingsRef = bizRef.collection("settings").document(BusinessSettings.GENERAL_DOC_ID)
        return try {
            val batch = db.batch()
            val snap = settingsRef.get().await()
            if (snap.exists()) {
                batch.update(settingsRef, settings.toUpdateMap())
            } else {
                val bizSnap = bizRef.get().await()
                val existingMembers = (bizSnap.get("memberUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?.takeIf { it.isNotEmpty() } ?: listOf(uid)
                val ownerId = bizSnap.getString("ownerId") ?: uid
                batch.set(
                    settingsRef,
                    settings.copy(
                        businessId = businessId,
                        ownerId = ownerId,
                        memberUids = existingMembers
                    ).toCreateMap()
                )
            }
            batch.update(
                bizRef,
                mapOf(
                    "financialYearStartMonth" to settings.financialYearStartMonth.coerceIn(1L, 12L),
                    "invoicePrefix" to settings.invoicePrefix.trim().uppercase().ifBlank { "INV" }.take(12),
                    "gstRegistered" to settings.gstRegistered,
                    "compositionScheme" to settings.compositionScheme,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, settingsRef.path)
            Result.failure(e)
        }
    }

    suspend fun addOrUpdateMember(
        businessId: String,
        targetUserId: String,
        displayName: String,
        email: String,
        role: UserRole,
        status: MembershipStatus
    ): Result<Unit> {
        val callerUid = requireUserId()
        val normalizedUid = targetUserId.trim()
        if (!uidRegex.matches(normalizedUid)) {
            return Result.failure(IllegalArgumentException("Enter a valid Firebase User UID (alphanumeric, _ or -)."))
        }
        val normalizedName = displayName.trim()
        if (normalizedName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Member display name is required."))
        }

        val bizRef = db.collection("businesses").document(businessId)
        val membershipRef = bizRef.collection("memberships").document(normalizedUid)
        val settingsRef = bizRef.collection("settings").document(BusinessSettings.GENERAL_DOC_ID)

        return try {
            val bizSnap = bizRef.get().await()
            val currentMembers = (bizSnap.get("memberUids") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
            val updatedMembers = (currentMembers + normalizedUid).distinct().take(50)
            val membershipsCol = bizRef.collection("memberships")
            val existingMemberDocs = membershipsCol
                .whereArrayContains("memberUids", callerUid)
                .get()
                .await()
            val memberSnap = membershipRef.get().await()
            val settingsSnap = settingsRef.get().await()

            val batch = db.batch()
            if (updatedMembers != currentMembers) {
                batch.update(
                    bizRef,
                    mapOf(
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (settingsSnap.exists()) {
                    batch.update(
                        settingsRef,
                        mapOf(
                            "memberUids" to updatedMembers,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                existingMemberDocs.documents.forEach { doc ->
                    if (doc.id != normalizedUid) {
                        batch.update(
                            doc.reference,
                            mapOf(
                                "memberUids" to updatedMembers,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }

            if (memberSnap.exists()) {
                batch.update(
                    membershipRef,
                    mapOf(
                        "memberUids" to updatedMembers,
                        "displayName" to normalizedName.take(100),
                        "email" to email.trim().take(150),
                        "role" to role.name,
                        "status" to status.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                val membership = BusinessMembership(
                    businessId = businessId,
                    userId = normalizedUid,
                    memberUids = updatedMembers,
                    displayName = normalizedName,
                    email = email.trim(),
                    role = role.name,
                    status = status.name,
                    invitedByUid = callerUid
                )
                batch.set(membershipRef, membership.toCreateMap())
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, membershipRef.path)
            Result.failure(e)
        }
    }

    suspend fun removeMember(businessId: String, targetUserId: String): Result<Unit> {
        val callerUid = requireUserId()
        val bizRef = db.collection("businesses").document(businessId)
        val membershipRef = bizRef.collection("memberships").document(targetUserId)
        val settingsRef = bizRef.collection("settings").document(BusinessSettings.GENERAL_DOC_ID)

        return try {
            val bizSnap = bizRef.get().await()
            val ownerId = bizSnap.getString("ownerId")
            if (ownerId == targetUserId) {
                return Result.failure(IllegalArgumentException("Cannot remove the primary business owner."))
            }
            val currentMembers = (bizSnap.get("memberUids") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
            val updatedMembers = currentMembers.filterNot { it == targetUserId }
            val existingMemberDocs = bizRef.collection("memberships")
                .whereArrayContains("memberUids", callerUid)
                .get()
                .await()
            val settingsSnap = settingsRef.get().await()

            val batch = db.batch()
            batch.update(
                bizRef,
                mapOf(
                    "memberUids" to updatedMembers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (settingsSnap.exists()) {
                batch.update(
                    settingsRef,
                    mapOf(
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            existingMemberDocs.documents.forEach { doc ->
                if (doc.id != targetUserId) {
                    batch.update(
                        doc.reference,
                        mapOf(
                            "memberUids" to updatedMembers,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.delete(membershipRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, membershipRef.path)
            Result.failure(e)
        }
    }

    suspend fun setActiveBusinessId(businessId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(
            IllegalStateException("User not signed in.")
        )
        val userDocRef = db.collection("users").document(uid)
        return try {
            userDocRef.update(
                mapOf(
                    "activeBusinessId" to businessId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userDocRef.path)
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
