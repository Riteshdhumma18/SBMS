package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.network.unwrapFirestoreRootError
import com.example.core.preferences.AppPreferences
import com.example.core.preferences.AppPreferencesRepository
import com.example.core.preferences.ThemePreference
import com.example.core.ui.MutationState
import com.example.core.ui.UiState
import com.example.data.model.BranchLocation
import com.example.data.model.BusinessMembership
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessSettings
import com.example.data.model.CustomExpenseCategory
import com.example.data.model.CustomerNote
import com.example.data.model.Employee
import com.example.data.model.Expense
import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.JournalEntry
import com.example.data.model.MembershipStatus
import com.example.data.model.Party
import com.example.data.model.PaymentMode
import com.example.data.model.Product
import com.example.data.model.StockMovementType
import com.example.data.model.StockReferenceType
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.InvoiceLineRecord
import com.example.data.repository.BusinessRepository
import com.example.data.repository.DemoDataProvider
import com.example.data.repository.PurchaseRepository
import com.example.data.repository.TeamBranchRepository
import com.example.data.repository.WorkspaceSnapshot
import com.example.data.repository.WorkspaceSnapshotRepository
import com.example.domain.accounting.DashboardAnalytics
import com.example.domain.accounting.DashboardAnalyticsEngine
import com.example.domain.accounting.DashboardDateFilter
import com.example.domain.accounting.DeterministicBusinessSummary
import com.example.domain.accounting.FinancialCalculator
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.branch.MultiBranchEngine
import com.example.domain.inventory.SmartInventoryEngine
import com.example.domain.inventory.SmartInventoryReport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WorkspaceDashboardData(
    val userProfile: UserProfile? = null,
    val activeBusiness: BusinessProfile? = null,
    val businesses: List<BusinessProfile> = emptyList(),
    val activeMembership: BusinessMembership? = null,
    val activeRole: UserRole = UserRole.OWNER,
    val businessMembers: List<BusinessMembership> = emptyList(),
    val businessSettings: BusinessSettings? = null,
    val snapshot: WorkspaceSnapshot = WorkspaceSnapshot(),
    val summary: DeterministicBusinessSummary = DeterministicBusinessSummary(),
    val analytics: DashboardAnalytics = DashboardAnalytics(),
    val smartInventory: SmartInventoryReport = SmartInventoryReport(),
    val dateFilter: DashboardDateFilter = DashboardDateFilter.TODAY,
    val customDateRange: Pair<Long, Long>? = null,
    val isDemoMode: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class WorkspaceViewModel(
    private val currentUserId: String,
    private val businessRepository: BusinessRepository,
    private val snapshotRepository: WorkspaceSnapshotRepository,
    private val purchaseRepository: PurchaseRepository,
    private val teamBranchRepository: TeamBranchRepository,
    private val preferencesRepository: AppPreferencesRepository
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = preferencesRepository.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = AppPreferences()
        )

    private val _businessesState = MutableStateFlow<UiState<List<BusinessProfile>>>(UiState.Loading)
    val businessesState: StateFlow<UiState<List<BusinessProfile>>> = _businessesState.asStateFlow()

    private val _mutationState = MutableStateFlow<MutationState>(MutationState.Idle)
    val mutationState: StateFlow<MutationState> = _mutationState.asStateFlow()

    private val _dateFilter = MutableStateFlow(DashboardDateFilter.TODAY)
    val dateFilter: StateFlow<DashboardDateFilter> = _dateFilter.asStateFlow()

    private val _customDateRange = MutableStateFlow<Pair<Long, Long>?>(null)
    val customDateRange: StateFlow<Pair<Long, Long>?> = _customDateRange.asStateFlow()

    private val dateSelectionFlow = combine(_dateFilter, _customDateRange) { filter, customRange ->
        filter to customRange
    }

    private val userProfileFlow = businessRepository.observeUserProfile(currentUserId)
        .catch { error ->
            Log.w(TAG, "Error observing user profile", unwrapFirestoreRootError(error))
            emit(null)
        }

    val userProfile: StateFlow<UserProfile?> = userProfileFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = null
    )

    private val businessesFlow = businessRepository.observeBusinesses(currentUserId)
        .map<List<BusinessProfile>, UiState<List<BusinessProfile>>> { list ->
            UiState.Success(list)
        }
        .catch { error ->
            val rootError = unwrapFirestoreRootError(error)
            Log.w(TAG, "Error observing businesses", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load business workspaces"))
        }

    val dashboardState: StateFlow<UiState<WorkspaceDashboardData>> = combine(
        businessesFlow,
        userProfileFlow,
        preferencesRepository.preferences
    ) { bizState, profile, prefs ->
        Triple(bizState, profile, prefs)
    }.flatMapLatest { (bizState, profile, prefs) ->
        if (prefs.demoModeEnabled) {
            val realBusinesses = (bizState as? UiState.Success)?.data ?: emptyList()
            dateSelectionFlow.map<Pair<DashboardDateFilter, Pair<Long, Long>?>, UiState<WorkspaceDashboardData>> { (filter, customRange) ->
                val demoSnapshot = DemoDataProvider.buildDemoSnapshot()
                val demoSummary = FinancialCalculator.computeSummary(
                    invoices = demoSnapshot.invoices,
                    expenses = demoSnapshot.expenses,
                    products = demoSnapshot.products,
                    parties = demoSnapshot.parties,
                    paymentTransactions = demoSnapshot.paymentTransactions
                )
                val demoAnalytics = DashboardAnalyticsEngine.compute(
                    invoices = demoSnapshot.invoices,
                    expenses = demoSnapshot.expenses,
                    products = demoSnapshot.products,
                    parties = demoSnapshot.parties,
                    filter = filter,
                    customStartMillis = customRange?.first,
                    customEndMillis = customRange?.second
                )
                val demoSmart = SmartInventoryEngine.analyze(
                    products = demoSnapshot.products,
                    invoices = demoSnapshot.invoices,
                    stockMovements = demoSnapshot.stockMovements
                )
                UiState.Success(
                    WorkspaceDashboardData(
                        userProfile = profile,
                        activeBusiness = DemoDataProvider.demoBusiness,
                        businesses = realBusinesses,
                        activeMembership = null,
                        activeRole = UserRole.OWNER,
                        businessMembers = emptyList(),
                        businessSettings = BusinessSettings(
                            businessId = DemoDataProvider.demoBusiness.id,
                            ownerId = DemoDataProvider.demoBusiness.ownerId,
                            financialYearStartMonth = DemoDataProvider.demoBusiness.financialYearStartMonth,
                            invoicePrefix = DemoDataProvider.demoBusiness.invoicePrefix,
                            gstRegistered = DemoDataProvider.demoBusiness.gstRegistered,
                            compositionScheme = DemoDataProvider.demoBusiness.compositionScheme
                        ),
                        snapshot = demoSnapshot,
                        summary = demoSummary,
                        analytics = demoAnalytics,
                        smartInventory = demoSmart,
                        dateFilter = filter,
                        customDateRange = customRange,
                        isDemoMode = true
                    )
                )
            }
        } else {
            when (bizState) {
                is UiState.Loading -> flowOf(UiState.Loading)
                is UiState.Error -> flowOf(UiState.Error(bizState.message))
                is UiState.Empty -> flowOf(UiState.Empty(bizState.title, bizState.message))
                is UiState.Success -> {
                    val businesses = bizState.data
                    val active = businesses.firstOrNull { it.id == prefs.selectedBusinessId }
                        ?: businesses.firstOrNull { it.id == profile?.activeBusinessId }
                        ?: businesses.firstOrNull()
                    if (active == null) {
                        flowOf(
                            UiState.Success(
                                WorkspaceDashboardData(
                                    userProfile = profile,
                                    activeBusiness = null,
                                    businesses = emptyList(),
                                    activeMembership = null,
                                    activeRole = UserRole.OWNER,
                                    businessMembers = emptyList(),
                                    businessSettings = null,
                                    snapshot = WorkspaceSnapshot(),
                                    summary = DeterministicBusinessSummary(),
                                    analytics = DashboardAnalytics(),
                                    isDemoMode = false
                                )
                            )
                        )
                    } else {
                        val snapshotFlow = snapshotRepository.observeBusinessSnapshot(currentUserId, active.id)
                        val membershipFlow = businessRepository.observeMembership(currentUserId, active.id)
                            .catch { emit(null) }
                        val membersFlow = businessRepository.observeBusinessMembers(currentUserId, active.id)
                            .catch { emit(emptyList()) }
                        val settingsFlow = businessRepository.observeBusinessSettings(currentUserId, active.id)
                            .catch { emit(null) }

                        val employeesFlow = teamBranchRepository.observeEmployees(currentUserId, active.id)
                            .catch { emit(emptyList()) }
                        val transfersFlow = teamBranchRepository.observeStockTransfers(currentUserId, active.id)
                            .catch { emit(emptyList()) }
                        val teamLogsFlow = membershipFlow.flatMapLatest { mem ->
                            val role = mem?.parsedRole
                                ?: if (active.ownerId == currentUserId) UserRole.OWNER else UserRole.SALESPERSON
                            val canSeeAllLogs = role in setOf(UserRole.OWNER, UserRole.ADMIN, UserRole.MANAGER)
                            teamBranchRepository.observeActivityLogs(currentUserId, active.id, canSeeAllLogs)
                                .catch { emit(emptyList()) }
                        }
                        val teamExtrasFlow = combine(employeesFlow, transfersFlow, teamLogsFlow) { emps, trfs, logs ->
                            Triple(emps, trfs, logs)
                        }

                        combine(
                            combine(snapshotFlow, teamExtrasFlow) { snap, (emps, trfs, logs) ->
                                snap.copy(
                                    employees = emps,
                                    stockTransfers = trfs,
                                    activityLogs = logs
                                )
                            },
                            membershipFlow,
                            membersFlow,
                            settingsFlow,
                            dateSelectionFlow
                        ) { rawSnapshot, membership, members, settings, (filter, customRange) ->
                            val resolvedRole = membership?.parsedRole
                                ?: if (active.ownerId == currentUserId) UserRole.OWNER else UserRole.SALESPERSON
                            // Strict branch access enforcement: branch-restricted employees
                            // never receive other branches' financial figures in memory or reports.
                            val snapshot = MultiBranchEngine.filterSnapshotForAccess(
                                snapshot = rawSnapshot,
                                membership = membership,
                                role = resolvedRole
                            )
                            val summary = FinancialCalculator.computeSummary(
                                invoices = snapshot.invoices,
                                expenses = snapshot.expenses,
                                products = snapshot.products,
                                parties = snapshot.parties,
                                paymentTransactions = snapshot.paymentTransactions
                            )
                            val analytics = DashboardAnalyticsEngine.compute(
                                invoices = snapshot.invoices,
                                expenses = snapshot.expenses,
                                products = snapshot.products,
                                parties = snapshot.parties,
                                filter = filter,
                                customStartMillis = customRange?.first,
                                customEndMillis = customRange?.second
                            )
                            val smartInventory = SmartInventoryEngine.analyze(
                                products = snapshot.products,
                                invoices = snapshot.invoices,
                                stockMovements = snapshot.stockMovements
                            )
                            WorkspaceDashboardData(
                                userProfile = profile,
                                activeBusiness = active,
                                businesses = businesses,
                                activeMembership = membership,
                                activeRole = resolvedRole,
                                businessMembers = members,
                                businessSettings = settings,
                                snapshot = snapshot,
                                summary = summary,
                                analytics = analytics,
                                smartInventory = smartInventory,
                                dateFilter = filter,
                                customDateRange = customRange,
                                isDemoMode = false
                            )
                        }.map<WorkspaceDashboardData, UiState<WorkspaceDashboardData>> { data ->
                            UiState.Success(data)
                        }.catch { error ->
                            val rootError = unwrapFirestoreRootError(error)
                            Log.w(TAG, "Error observing business snapshot", rootError)
                            emit(
                                UiState.Error(
                                    rootError.message ?: "Failed to load business workspace data"
                                )
                            )
                        }
                    }
                }
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = UiState.Loading
    )

    init {
        viewModelScope.launch {
            businessRepository.syncUserProfile()
        }
        viewModelScope.launch {
            businessesFlow.collect { state ->
                _businessesState.value = state
            }
        }
    }

    fun setDateFilter(filter: DashboardDateFilter) {
        _dateFilter.value = filter
    }

    fun setCustomDateRange(startMillis: Long, endMillis: Long) {
        _customDateRange.value = startMillis to endMillis
        _dateFilter.value = DashboardDateFilter.CUSTOM
    }

    fun selectBusiness(businessId: String) {
        viewModelScope.launch {
            preferencesRepository.setDemoModeEnabled(false)
            preferencesRepository.setSelectedBusinessId(businessId)
            businessRepository.setActiveBusinessId(businessId)
        }
    }

    fun setDemoMode(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDemoModeEnabled(enabled)
        }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch {
            preferencesRepository.setThemePreference(theme)
        }
    }

    fun saveBusinessOnboarding(
        profile: BusinessProfile,
        settings: BusinessSettings,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            val result = businessRepository.createBusiness(profile, settings).map { newId ->
                preferencesRepository.setSelectedBusinessId(newId)
                preferencesRepository.setDemoModeEnabled(false)
            }
            result.fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Business workspace created & RBAC initialized.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to create business workspace."
                    )
                }
            )
        }
    }

    fun saveBusiness(profile: BusinessProfile, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            val result = if (profile.id.isBlank()) {
                businessRepository.createBusiness(profile).map { newId ->
                    preferencesRepository.setSelectedBusinessId(newId)
                    preferencesRepository.setDemoModeEnabled(false)
                }
            } else {
                businessRepository.updateBusiness(profile)
            }
            result.fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success(
                        if (profile.id.isBlank()) "Business workspace created." else "Business profile updated."
                    )
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to save business profile."
                    )
                }
            )
        }
    }

    fun updateBusinessSettings(
        businessId: String,
        settings: BusinessSettings,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            businessRepository.updateBusinessSettings(businessId, settings).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Business settings saved.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to update business settings."
                    )
                }
            )
        }
    }

    fun updateUserProfile(
        displayName: String,
        phone: String?,
        designation: String?,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            businessRepository.updateUserProfile(displayName, phone, designation).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Account profile updated.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to update account profile."
                    )
                }
            )
        }
    }

    fun addOrUpdateMember(
        businessId: String,
        targetUserId: String,
        displayName: String,
        email: String,
        role: UserRole,
        status: MembershipStatus,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            businessRepository.addOrUpdateMember(
                businessId = businessId,
                targetUserId = targetUserId,
                displayName = displayName,
                email = email,
                role = role,
                status = status
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Team member role saved.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to save team member."
                    )
                }
            )
        }
    }

    fun removeMember(
        businessId: String,
        targetUserId: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            businessRepository.removeMember(businessId, targetUserId).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Team member removed.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to remove team member."
                    )
                }
            )
        }
    }

    fun createProduct(product: Product, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_PRODUCTS) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.createProduct(
                businessId = data.activeBusiness!!.id,
                memberUids = data.activeBusiness.memberUids,
                product = product
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Product '${product.name}' added to catalog.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to add product."
                    )
                }
            )
        }
    }

    fun updateProduct(product: Product, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_INVENTORY) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.updateProduct(
                businessId = data.activeBusiness!!.id,
                product = product
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Product '${product.name}' updated.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to update product."
                    )
                }
            )
        }
    }

    fun archiveOrRestoreProduct(product: Product, archived: Boolean, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_PRODUCTS) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.archiveOrRestoreProduct(
                businessId = data.activeBusiness!!.id,
                productId = product.id,
                archived = archived
            ).fold(
                onSuccess = {
                    val label = if (archived) "archived" else "restored"
                    _mutationState.value = MutationState.Success("Product '${product.name}' $label.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to update archive status."
                    )
                }
            )
        }
    }

    fun deleteProduct(product: Product, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_PRODUCTS) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.deleteProduct(
                businessId = data.activeBusiness!!.id,
                productId = product.id
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Product '${product.name}' deleted.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to delete product."
                    )
                }
            )
        }
    }

    fun importProductsBatch(products: List<Product>, skippedCount: Int = 0, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_PRODUCTS) ?: return
        if (products.isEmpty()) {
            _mutationState.value = MutationState.Error("No valid non-duplicate rows found to import.")
            return
        }
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.importProductsBatch(
                businessId = data.activeBusiness!!.id,
                memberUids = data.activeBusiness.memberUids,
                products = products
            ).fold(
                onSuccess = { count ->
                    val skipNote = if (skippedCount > 0) " ($skippedCount duplicate/invalid skipped)" else ""
                    _mutationState.value = MutationState.Success("Imported $count products$skipNote.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to import products."
                    )
                }
            )
        }
    }

    fun recordStockMovement(
        productId: String,
        movementType: StockMovementType,
        quantityDeltaMillis: Long,
        unitCostPaise: Long = 0L,
        branchId: String = BranchLocation.DEFAULT_MAIN_BRANCH_ID,
        branchName: String = BranchLocation.DEFAULT_MAIN_BRANCH_NAME,
        referenceType: StockReferenceType = StockReferenceType.MANUAL,
        referenceId: String = "",
        idempotencyKey: String? = null,
        notes: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_INVENTORY) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.recordStockMovement(
                businessId = data.activeBusiness!!.id,
                memberUids = data.activeBusiness.memberUids,
                productId = productId,
                movementType = movementType,
                quantityDeltaMillis = quantityDeltaMillis,
                unitCostPaise = unitCostPaise,
                branchId = branchId,
                branchName = branchName,
                referenceType = referenceType,
                referenceId = referenceId,
                idempotencyKey = idempotencyKey,
                notes = notes
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("${movementType.label} recorded cleanly.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to update stock."
                    )
                }
            )
        }
    }

    fun transferStockBetweenBranches(
        product: Product,
        sourceBranchId: String,
        sourceBranchName: String,
        targetBranchId: String,
        targetBranchName: String,
        quantityMillis: Long,
        notes: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_INVENTORY) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.transferStockBetweenBranches(
                businessId = data.activeBusiness!!.id,
                memberUids = data.activeBusiness.memberUids,
                productId = product.id,
                sourceBranchId = sourceBranchId,
                sourceBranchName = sourceBranchName,
                targetBranchId = targetBranchId,
                targetBranchName = targetBranchName,
                quantityMillis = quantityMillis,
                notes = notes
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success(
                        "Transferred ${product.name} from $sourceBranchName to $targetBranchName."
                    )
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to transfer stock."
                    )
                }
            )
        }
    }

    fun createBranch(branch: BranchLocation, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_INVENTORY) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.createBranch(
                businessId = data.activeBusiness!!.id,
                memberUids = data.activeBusiness.memberUids,
                branch = branch
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Branch '${branch.name}' added.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to create branch."
                    )
                }
            )
        }
    }

    fun showMessage(message: String, isError: Boolean = false) {
        _mutationState.value = if (isError) MutationState.Error(message) else MutationState.Success(message)
    }

    fun createParty(party: Party, isSupplier: Boolean = false, onSuccess: () -> Unit = {}) {
        val requiredPerm = if (isSupplier) ErpPermission.MANAGE_SUPPLIERS else ErpPermission.MANAGE_CUSTOMERS
        val data = requireProductionWorkspace(requiredPerm) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.createParty(
                businessId = data.activeBusiness!!.id,
                memberUids = data.activeBusiness.memberUids,
                party = party
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Party '${party.name}' saved.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to save party."
                    )
                }
            )
        }
    }

    fun updateParty(
        party: Party,
        isSupplier: Boolean = party.isSupplierAccount,
        onSuccess: () -> Unit = {}
    ) {
        val requiredPerm = if (isSupplier) ErpPermission.MANAGE_SUPPLIERS else ErpPermission.MANAGE_CUSTOMERS
        val data = requireProductionWorkspace(requiredPerm) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.updateParty(
                businessId = data.activeBusiness!!.id,
                memberUids = data.activeBusiness.memberUids,
                party = party
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("'${party.name}' updated.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to update party."
                    )
                }
            )
        }
    }

    fun archiveOrRestoreParty(
        party: Party,
        archived: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val requiredPerm = if (party.isSupplierAccount) ErpPermission.MANAGE_SUPPLIERS else ErpPermission.MANAGE_CUSTOMERS
        val data = requireProductionWorkspace(requiredPerm) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.archiveOrRestoreParty(
                businessId = data.activeBusiness!!.id,
                partyId = party.id,
                archived = archived
            ).fold(
                onSuccess = {
                    val label = if (archived) "archived" else "restored"
                    _mutationState.value = MutationState.Success("'${party.name}' $label.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to update archive status."
                    )
                }
            )
        }
    }

    fun addCustomerNote(note: CustomerNote, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_CUSTOMERS) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.addCustomerNote(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                note = note
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Customer note added.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to save note."
                    )
                }
            )
        }
    }

    fun deleteCustomerNote(noteId: String, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_CUSTOMERS) ?: return
        val business = data.activeBusiness!!
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.deleteCustomerNote(
                businessId = business.id,
                noteId = noteId
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Customer note deleted.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to delete note."
                    )
                }
            )
        }
    }

    fun saveOrFinalizePurchase(
        invoice: Invoice,
        idempotencyKey: String,
        convertFromPoId: String? = null,
        onSuccess: (String, String) -> Unit = { _, _ -> }
    ) {
        val data = requireProductionWorkspace(ErpPermission.CREATE_PURCHASE_BILL) ?: return
        val business = data.activeBusiness!!
        val settings = data.businessSettings
        val basePrefix = settings?.invoicePrefix?.ifBlank { business.invoicePrefix } ?: business.invoicePrefix
        val fyStart = (settings?.financialYearStartMonth ?: business.financialYearStartMonth).toInt()
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName

        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            purchaseRepository.saveOrFinalizePurchase(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                invoice = invoice,
                basePrefix = basePrefix,
                financialYearStartMonth = fyStart,
                idempotencyKey = idempotencyKey,
                convertFromPoId = convertFromPoId
            ).fold(
                onSuccess = { (docId, assignedNumber) ->
                    val label = if (invoice.parsedType == InvoiceType.PURCHASE_ORDER) {
                        "Purchase Order $assignedNumber created."
                    } else {
                        "Purchase Bill $assignedNumber finalized & inventory updated."
                    }
                    _mutationState.value = MutationState.Success(label)
                    onSuccess(docId, assignedNumber)
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to save purchase document."
                    )
                }
            )
        }
    }

    fun issueDebitNotePurchaseReturn(
        originalBill: Invoice,
        returnedLines: List<InvoiceLineRecord>,
        refundReceivedPaise: Long,
        refundMode: PaymentMode,
        idempotencyKey: String,
        reasonNotes: String?,
        onSuccess: (String) -> Unit = {}
    ) {
        val data = requireProductionWorkspace(ErpPermission.CREATE_PURCHASE_BILL) ?: return
        val business = data.activeBusiness!!
        val settings = data.businessSettings
        val basePrefix = settings?.invoicePrefix?.ifBlank { business.invoicePrefix } ?: business.invoicePrefix
        val fyStart = (settings?.financialYearStartMonth ?: business.financialYearStartMonth).toInt()
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName

        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            purchaseRepository.issueDebitNotePurchaseReturn(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                originalBill = originalBill,
                returnedLines = returnedLines,
                refundReceivedPaise = refundReceivedPaise,
                refundMode = refundMode,
                basePrefix = basePrefix,
                financialYearStartMonth = fyStart,
                idempotencyKey = idempotencyKey,
                reasonNotes = reasonNotes
            ).fold(
                onSuccess = { dnNumber ->
                    _mutationState.value = MutationState.Success("Purchase Return $dnNumber issued, stock & ITC updated.")
                    onSuccess(dnNumber)
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to issue purchase return."
                    )
                }
            )
        }
    }

    fun recordSupplierPayment(
        invoice: Invoice,
        amountPaise: Long,
        paymentMode: PaymentMode,
        idempotencyKey: String,
        referenceNumber: String? = null,
        notes: String? = null,
        paymentDateMillis: Long = System.currentTimeMillis(),
        onSuccess: () -> Unit = {}
    ) {
        val data = requireProductionWorkspace(ErpPermission.CREATE_PURCHASE_BILL) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName

        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            purchaseRepository.recordSupplierPayment(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                invoiceId = invoice.id,
                amountPaise = amountPaise,
                paymentMode = paymentMode,
                idempotencyKey = idempotencyKey,
                referenceNumber = referenceNumber,
                notes = notes,
                paymentDateMillis = paymentDateMillis
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Supplier payment recorded for ${invoice.invoiceNumber}.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to record supplier payment."
                    )
                }
            )
        }
    }

    fun createInvoice(
        invoice: Invoice,
        stockDeltaByProductId: Map<String, Long> = emptyMap(),
        onSuccess: () -> Unit = {}
    ) {
        val requiredPerm = when (invoice.parsedType) {
            InvoiceType.PURCHASE_BILL, InvoiceType.DEBIT_NOTE -> ErpPermission.CREATE_PURCHASE_BILL
            else -> ErpPermission.CREATE_SALES_INVOICE
        }
        val data = requireProductionWorkspace(requiredPerm) ?: return
        val filteredDeltas = when (data.activeRole) {
            UserRole.SALESPERSON -> stockDeltaByProductId.filterValues { it < 0L }
            UserRole.ACCOUNTANT -> emptyMap()
            else -> stockDeltaByProductId
        }
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.createInvoiceWithStockAdjustment(
                businessId = data.activeBusiness!!.id,
                memberUids = data.activeBusiness.memberUids,
                invoice = invoice,
                stockDeltaByProductId = filteredDeltas,
                isSalespersonRestricted = data.activeRole == UserRole.SALESPERSON
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("${invoice.parsedType.label} ${invoice.invoiceNumber} saved.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to save invoice."
                    )
                }
            )
        }
    }

    fun createPartyAndReturn(
        party: Party,
        isSupplier: Boolean = false,
        onSuccess: (Party) -> Unit
    ) {
        val requiredPerm = if (isSupplier) ErpPermission.MANAGE_SUPPLIERS else ErpPermission.MANAGE_CUSTOMERS
        val data = requireProductionWorkspace(requiredPerm) ?: return
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.createParty(
                businessId = data.activeBusiness!!.id,
                memberUids = data.activeBusiness.memberUids,
                party = party
            ).fold(
                onSuccess = { newId ->
                    _mutationState.value = MutationState.Success("Customer '${party.name}' added.")
                    onSuccess(party.copy(id = newId, businessId = data.activeBusiness.id))
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to add customer."
                    )
                }
            )
        }
    }

    fun saveOrFinalizePosInvoice(
        invoice: Invoice,
        stockDeltaByProductId: Map<String, Long>,
        saveAsDraft: Boolean,
        onSuccess: (String, String) -> Unit = { _, _ -> }
    ) {
        val requiredPerm = when (invoice.parsedType) {
            InvoiceType.PURCHASE_BILL, InvoiceType.DEBIT_NOTE -> ErpPermission.CREATE_PURCHASE_BILL
            else -> ErpPermission.CREATE_SALES_INVOICE
        }
        val data = requireProductionWorkspace(requiredPerm) ?: return
        val business = data.activeBusiness!!
        val settings = data.businessSettings
        val basePrefix = settings?.invoicePrefix?.ifBlank { business.invoicePrefix } ?: business.invoicePrefix
        val fyStart = (settings?.financialYearStartMonth ?: business.financialYearStartMonth).toInt()
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName

        val filteredDeltas = when (data.activeRole) {
            UserRole.SALESPERSON -> stockDeltaByProductId.filterValues { it < 0L }
            UserRole.ACCOUNTANT -> emptyMap()
            else -> stockDeltaByProductId
        }

        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.saveOrFinalizePosInvoice(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                invoice = invoice,
                basePrefix = basePrefix,
                financialYearStartMonth = fyStart,
                stockDeltaByProductId = filteredDeltas,
                isSalespersonRestricted = data.activeRole == UserRole.SALESPERSON,
                saveAsDraft = saveAsDraft
            ).fold(
                onSuccess = { (docId, assignedNumber) ->
                    val actionWord = if (saveAsDraft) "saved as Draft" else "finalized"
                    _mutationState.value = MutationState.Success("${invoice.parsedType.label} $assignedNumber $actionWord.")
                    onSuccess(docId, assignedNumber)
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to save invoice."
                    )
                }
            )
        }
    }

    fun issueCreditNoteReturn(
        originalInvoice: Invoice,
        returnedLines: List<InvoiceLineRecord>,
        refundAmountPaise: Long,
        refundMode: PaymentMode,
        reasonNotes: String?,
        onSuccess: (String) -> Unit = {}
    ) {
        val data = requireProductionWorkspace(ErpPermission.CREATE_SALES_INVOICE) ?: return
        if (data.activeRole == UserRole.SALESPERSON || data.activeRole == UserRole.ACCOUNTANT) {
            _mutationState.value = MutationState.Error("Manager, Owner, or Inventory Manager role required to restore stock on Sales Returns.")
            return
        }
        val business = data.activeBusiness!!
        val settings = data.businessSettings
        val basePrefix = settings?.invoicePrefix?.ifBlank { business.invoicePrefix } ?: business.invoicePrefix
        val fyStart = (settings?.financialYearStartMonth ?: business.financialYearStartMonth).toInt()
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName

        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.issueCreditNoteReturn(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                originalInvoice = originalInvoice,
                returnedLines = returnedLines,
                refundAmountPaise = refundAmountPaise,
                refundMode = refundMode,
                basePrefix = basePrefix,
                financialYearStartMonth = fyStart,
                reasonNotes = reasonNotes
            ).fold(
                onSuccess = { cnNumber ->
                    _mutationState.value = MutationState.Success("Credit Note $cnNumber issued & stock restored.")
                    onSuccess(cnNumber)
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to issue Credit Note."
                    )
                }
            )
        }
    }

    fun recordInvoicePayment(
        invoice: Invoice,
        additionalPaymentPaise: Long,
        paymentMode: PaymentMode = PaymentMode.UPI,
        referenceNumber: String? = null,
        notes: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        val requiredPerm = if (invoice.parsedType == InvoiceType.PURCHASE_BILL) {
            ErpPermission.CREATE_PURCHASE_BILL
        } else {
            ErpPermission.CREATE_SALES_INVOICE
        }
        val data = requireProductionWorkspace(requiredPerm) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName

        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.recordAdditionalInvoicePayment(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                invoiceId = invoice.id,
                additionalPaymentPaise = additionalPaymentPaise,
                paymentMode = paymentMode,
                referenceNumber = referenceNumber,
                notes = notes
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Payment recorded for ${invoice.invoiceNumber}.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to record payment."
                    )
                }
            )
        }
    }

    fun cancelInvoice(invoice: Invoice, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.CREATE_SALES_INVOICE) ?: return
        if (invoice.parsedStatus == InvoiceStatus.CANCELLED) {
            _mutationState.value = MutationState.Error("Document is already cancelled.")
            return
        }
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.updateInvoiceStatusAndPayment(
                businessId = business.id,
                invoiceId = invoice.id,
                newStatus = InvoiceStatus.CANCELLED,
                newPaidAmountPaise = invoice.paidAmountPaise,
                notes = "Cancelled",
                memberUids = business.memberUids,
                actorName = actorName,
                invoiceNumber = invoice.invoiceNumber
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("${invoice.invoiceNumber} marked Cancelled.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to cancel document."
                    )
                }
            )
        }
    }

    fun createExpense(expense: Expense, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_EXPENSES) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.createExpenseWithJournal(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                expense = expense
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Expense '${expense.title}' posted with balanced journal entry.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to record expense."
                    )
                }
            )
        }
    }

    fun reverseExpense(expense: Expense, reason: String, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_EXPENSES) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.reverseExpenseWithJournal(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                expense = expense,
                reason = reason
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Expense reversed & offsetting journal entry posted.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to reverse expense."
                    )
                }
            )
        }
    }

    fun createCustomExpenseCategory(category: CustomExpenseCategory, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_EXPENSES) ?: return
        val business = data.activeBusiness!!
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.createCustomExpenseCategory(
                businessId = business.id,
                memberUids = business.memberUids,
                category = category
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Category '${category.name}' added.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to create category."
                    )
                }
            )
        }
    }

    fun postManualJournalEntry(entry: JournalEntry, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_EXPENSES) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.postManualJournalEntry(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                entry = entry
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Balanced journal entry posted.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to post journal entry."
                    )
                }
            )
        }
    }

    fun reverseJournalEntry(entry: JournalEntry, reason: String, onSuccess: () -> Unit = {}) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_EXPENSES) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            snapshotRepository.reverseJournalEntry(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                original = entry,
                reason = reason
            ).fold(
                onSuccess = {
                    _mutationState.value = MutationState.Success("Journal ${entry.entryNumber} reversed.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to reverse journal entry."
                    )
                }
            )
        }
    }

    fun saveOrInviteEmployee(
        employee: Employee,
        isInvite: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_TEAM_MEMBERS) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            teamBranchRepository.saveOrInviteEmployee(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                actorRole = data.activeRole,
                employee = employee,
                isInvite = isInvite
            ).fold(
                onSuccess = {
                    val verb = if (employee.id.isNotBlank()) "updated" else if (isInvite) "invited" else "created"
                    _mutationState.value = MutationState.Success("Employee ${employee.fullName} $verb.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to save employee."
                    )
                }
            )
        }
    }

    fun setEmployeeAccountEnabled(
        employee: Employee,
        enabled: Boolean,
        reason: String = "",
        onSuccess: () -> Unit = {}
    ) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_TEAM_MEMBERS) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            teamBranchRepository.setEmployeeAccountEnabled(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                actorRole = data.activeRole,
                employee = employee,
                enabled = enabled,
                reason = reason
            ).fold(
                onSuccess = {
                    val statusLabel = if (enabled) "enabled" else "disabled"
                    _mutationState.value = MutationState.Success("${employee.fullName}'s account has been $statusLabel.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to update employee status."
                    )
                }
            )
        }
    }

    fun saveBranch(
        branch: BranchLocation,
        onSuccess: () -> Unit = {}
    ) {
        val data = requireProductionWorkspace(ErpPermission.EDIT_BUSINESS_SETTINGS) ?: return
        val business = data.activeBusiness!!
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            teamBranchRepository.saveBranch(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                actorRole = data.activeRole,
                branch = branch
            ).fold(
                onSuccess = {
                    val verb = if (branch.id.isBlank()) "created" else "updated"
                    _mutationState.value = MutationState.Success("Branch ${branch.name} $verb.")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to save branch."
                    )
                }
            )
        }
    }

    fun executeBranchStockTransfer(
        productId: String,
        sourceBranchId: String,
        sourceBranchName: String,
        targetBranchId: String,
        targetBranchName: String,
        quantityMillis: Long,
        notes: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        val data = requireProductionWorkspace(ErpPermission.MANAGE_INVENTORY) ?: return
        val business = data.activeBusiness!!
        if (!RolePermissionMatrix.canAccessBranch(data.activeMembership, data.activeRole, sourceBranchId)) {
            _mutationState.value = MutationState.Error("You do not have access to transfer stock out of $sourceBranchName.")
            return
        }
        val actorName = data.userProfile?.displayName?.ifBlank { business.ownerName } ?: business.ownerName
        viewModelScope.launch {
            _mutationState.value = MutationState.InProgress
            teamBranchRepository.executeStockTransfer(
                businessId = business.id,
                memberUids = business.memberUids,
                actorName = actorName,
                actorRole = data.activeRole,
                productId = productId,
                sourceBranchId = sourceBranchId,
                sourceBranchName = sourceBranchName,
                targetBranchId = targetBranchId,
                targetBranchName = targetBranchName,
                quantityMillis = quantityMillis,
                notes = notes
            ).fold(
                onSuccess = { trfNo ->
                    _mutationState.value = MutationState.Success("Transfer $trfNo completed ($sourceBranchName → $targetBranchName).")
                    onSuccess()
                },
                onFailure = { error ->
                    _mutationState.value = MutationState.Error(
                        error.localizedMessage ?: "Failed to transfer stock."
                    )
                }
            )
        }
    }

    private fun requireProductionWorkspace(permission: ErpPermission): WorkspaceDashboardData? {
        val data = (dashboardState.value as? UiState.Success)?.data
        if (data == null || data.activeBusiness == null) {
            _mutationState.value = MutationState.Error("Create or select a business workspace first.")
            return null
        }
        if (data.isDemoMode) {
            _mutationState.value = MutationState.Error("Exit Demo Mode to save real records to Firestore.")
            return null
        }
        if (!RolePermissionMatrix.hasEffectivePermission(data.activeMembership, data.activeRole, permission)) {
            _mutationState.value = MutationState.Error("Your account permissions (${data.activeRole.label}) do not allow this action.")
            return null
        }
        return data
    }

    fun clearMutationState() {
        _mutationState.value = MutationState.Idle
    }

    private companion object {
        const val TAG = "WorkspaceVM"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
