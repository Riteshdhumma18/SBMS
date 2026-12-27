package com.example

import com.example.data.model.BusinessType
import com.example.data.model.UserRole
import com.example.domain.auth.ErpPermission
import com.example.domain.auth.RolePermissionMatrix
import com.example.domain.validation.BusinessValidators
import com.example.domain.validation.ValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingAndRbacTest {

    @Test
    fun `identity step rejects short business name and accepts valid SMB identity`() {
        val invalid = BusinessValidators.validateIdentityStep("A", "Ritesh Sharma", "Kirana & FMCG")
        assertTrue(invalid is ValidationResult.Invalid)

        val valid = BusinessValidators.validateIdentityStep("Sharma Electronics", "Ritesh Sharma", "Electronics")
        assertEquals(ValidationResult.Valid, valid)
    }

    @Test
    fun `location step enforces 6-digit Indian PIN code and valid email`() {
        val badPin = BusinessValidators.validateLocationContactStep(
            address = "42 Link Road",
            stateCode = "27",
            city = "Mumbai",
            pinCode = "040001",
            contactNumber = "+919876543210",
            email = "accounts@sharma.in"
        )
        assertTrue(badPin is ValidationResult.Invalid)

        val valid = BusinessValidators.validateLocationContactStep(
            address = "42 Link Road, Andheri East",
            stateCode = "27",
            city = "Mumbai",
            pinCode = "400069",
            contactNumber = "+919876543210",
            email = "accounts@sharma.in"
        )
        assertEquals(ValidationResult.Valid, valid)
    }

    @Test
    fun `tax step validates GSTIN checksum, PAN format, and extracts PAN cleanly`() {
        val missingGstin = BusinessValidators.validateTaxStep(
            gstRegistered = true,
            gstin = "",
            pan = "AABCS1429B"
        )
        assertTrue(missingGstin is ValidationResult.Invalid)

        val validTax = BusinessValidators.validateTaxStep(
            gstRegistered = true,
            gstin = "27AABCS1429B1ZS",
            pan = "AABCS1429B"
        )
        assertEquals(ValidationResult.Valid, validTax)
        assertEquals("AABCS1429B", BusinessValidators.extractPanFromGstin("27AABCS1429B1ZS"))
    }

    @Test
    fun `rbac permission matrix enforces strict 6-role separation`() {
        assertTrue(RolePermissionMatrix.hasPermission(UserRole.OWNER, ErpPermission.DELETE_BUSINESS))
        assertFalse(RolePermissionMatrix.hasPermission(UserRole.ADMIN, ErpPermission.DELETE_BUSINESS))
        assertTrue(RolePermissionMatrix.hasPermission(UserRole.ADMIN, ErpPermission.MANAGE_TEAM_MEMBERS))

        assertTrue(RolePermissionMatrix.hasPermission(UserRole.ACCOUNTANT, ErpPermission.MANAGE_ACCOUNTING_LEDGER))
        assertFalse(RolePermissionMatrix.hasPermission(UserRole.SALESPERSON, ErpPermission.MANAGE_ACCOUNTING_LEDGER))
        assertFalse(RolePermissionMatrix.hasPermission(UserRole.SALESPERSON, ErpPermission.EDIT_BUSINESS_SETTINGS))
        assertTrue(RolePermissionMatrix.hasPermission(UserRole.SALESPERSON, ErpPermission.CREATE_SALES_INVOICE))

        assertTrue(RolePermissionMatrix.hasPermission(UserRole.INVENTORY_MANAGER, ErpPermission.MANAGE_INVENTORY))
        assertFalse(RolePermissionMatrix.hasPermission(UserRole.INVENTORY_MANAGER, ErpPermission.CREATE_SALES_INVOICE))
    }

    @Test
    fun `business type mapping preserves legacy values safely`() {
        assertEquals(BusinessType.DISTRIBUTION, BusinessType.fromRaw("DISTRIBUTOR"))
        assertEquals(BusinessType.SERVICES, BusinessType.fromRaw("SERVICE"))
        assertEquals(BusinessType.OTHER, BusinessType.fromRaw("SME"))
        assertEquals(BusinessType.MANUFACTURING, BusinessType.fromRaw("MANUFACTURING"))
    }
}
