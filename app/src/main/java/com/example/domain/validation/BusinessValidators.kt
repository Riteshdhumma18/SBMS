package com.example.domain.validation

import com.example.domain.tax.GstCalculator

sealed interface ValidationResult {
    data object Valid : ValidationResult
    data class Invalid(val message: String) : ValidationResult
}

/**
 * Shared input validators aligned 1:1 with firestore.rules bounds so invalid data
 * never reaches Firestore as PERMISSION_DENIED.
 */
object BusinessValidators {
    private val PIN_REGEX = Regex("^[1-9][0-9]{5}$")
    private val PHONE_REGEX = Regex("^[0-9+\\-\\s]{7,16}$")
    private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    private val PAN_REGEX = Regex("^[A-Z]{5}[0-9]{4}[A-Z]{1}$")

    fun validateIdentityStep(
        businessName: String,
        ownerName: String,
        businessCategory: String
    ): ValidationResult {
        if (businessName.trim().length !in 2..120) {
            return ValidationResult.Invalid("Business name must be 2 to 120 characters.")
        }
        if (ownerName.trim().length !in 2..120) {
            return ValidationResult.Invalid("Owner name must be 2 to 120 characters.")
        }
        if (businessCategory.trim().isEmpty()) {
            return ValidationResult.Invalid("Please select or enter a business category.")
        }
        return ValidationResult.Valid
    }

    fun validateLocationContactStep(
        address: String,
        stateCode: String,
        city: String,
        pinCode: String,
        contactNumber: String,
        email: String
    ): ValidationResult {
        if (address.trim().length < 5 || address.trim().length > 300) {
            return ValidationResult.Invalid("Enter a complete business address (5–300 characters).")
        }
        if (stateCode.length != 2) {
            return ValidationResult.Invalid("Select a valid Indian state.")
        }
        if (city.trim().length < 2 || city.trim().length > 80) {
            return ValidationResult.Invalid("Enter a valid city name.")
        }
        if (!PIN_REGEX.matches(pinCode.trim())) {
            return ValidationResult.Invalid("Enter a valid 6-digit Indian PIN code.")
        }
        if (!PHONE_REGEX.matches(contactNumber.trim())) {
            return ValidationResult.Invalid("Enter a valid contact number (7–16 digits).")
        }
        if (!EMAIL_REGEX.matches(email.trim())) {
            return ValidationResult.Invalid("Enter a valid business email address.")
        }
        return ValidationResult.Valid
    }

    fun validateTaxStep(
        gstRegistered: Boolean,
        gstin: String,
        pan: String
    ): ValidationResult {
        if (gstRegistered) {
            if (gstin.trim().isEmpty()) {
                return ValidationResult.Invalid("GSTIN is required when GST registration is enabled.")
            }
            val gstinCheck = GstCalculator.validateGstin(gstin)
            if (!gstinCheck.isValid) {
                return ValidationResult.Invalid(gstinCheck.errorMessage ?: "Invalid GSTIN.")
            }
        }
        val normalizedPan = pan.trim().uppercase()
        if (normalizedPan.isNotEmpty() && !PAN_REGEX.matches(normalizedPan)) {
            return ValidationResult.Invalid("PAN must follow 10-character format (e.g. ABCDE1234F).")
        }
        return ValidationResult.Valid
    }

    fun validateFinancialYearStep(
        financialYearStartMonth: Long,
        invoicePrefix: String
    ): ValidationResult {
        if (financialYearStartMonth !in 1L..12L) {
            return ValidationResult.Invalid("Select a valid financial year start month.")
        }
        val trimmedPrefix = invoicePrefix.trim()
        if (trimmedPrefix.isEmpty() || trimmedPrefix.length > 12) {
            return ValidationResult.Invalid("Invoice prefix must be 1 to 12 characters.")
        }
        return ValidationResult.Valid
    }

    fun validateBusinessInput(
        name: String,
        ownerName: String,
        address: String,
        stateCode: String,
        city: String,
        pinCode: String,
        contactNumber: String,
        email: String,
        gstRegistered: Boolean,
        gstin: String,
        pan: String,
        invoicePrefix: String
    ): ValidationResult {
        val s1 = validateIdentityStep(name, ownerName, "General")
        if (s1 is ValidationResult.Invalid) return s1
        val s2 = validateLocationContactStep(address, stateCode, city, pinCode, contactNumber, email)
        if (s2 is ValidationResult.Invalid) return s2
        val s3 = validateTaxStep(gstRegistered, gstin, pan)
        if (s3 is ValidationResult.Invalid) return s3
        return validateFinancialYearStep(4L, invoicePrefix)
    }

    fun extractPanFromGstin(gstin: String): String? {
        val normalized = gstin.trim().uppercase()
        return if (normalized.length == 15) normalized.substring(2, 12) else null
    }
}
