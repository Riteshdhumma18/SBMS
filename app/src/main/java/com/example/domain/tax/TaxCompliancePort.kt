package com.example.domain.tax

import com.example.data.model.BusinessProfile
import com.example.data.model.Invoice
import com.example.data.model.SupplyType

/**
 * Structured representation aligned with Indian e-Invoice / GSTN JSON schema fields
 * for clean future IRP / GSTN API integration.
 */
data class EinvoiceDraftPayload(
    val taxEngineVersion: String,
    val documentNumber: String,
    val documentTypeCode: String,
    val supplyTypeCode: String,
    val sellerGstin: String?,
    val sellerLegalName: String,
    val sellerStateCode: String,
    val buyerGstin: String?,
    val buyerLegalName: String,
    val placeOfSupplyStateCode: String,
    val totalAssessablePaise: Long,
    val totalCgstPaise: Long,
    val totalSgstOrUtgstPaise: Long,
    val totalIgstPaise: Long,
    val totalCessPaise: Long,
    val totalInvoiceValuePaise: Long,
    val irnStatus: String = "NOT_GENERATED_LOCAL_APP"
)

data class ComplianceReadinessReport(
    val taxEngineVersion: String,
    val isB2BEligible: Boolean,
    val irpIntegrationConfigured: Boolean,
    val readinessNote: String,
    val payload: EinvoiceDraftPayload
)

/**
 * Extensible port for future GSTN / IRP e-Invoice integrations.
 * Current implementation builds verified local payloads without claiming live portal filing or IRN generation.
 */
interface GstComplianceGateway {
    fun buildEinvoiceDraft(business: BusinessProfile, invoice: Invoice): ComplianceReadinessReport
}

object ManualGstComplianceGateway : GstComplianceGateway {
    override fun buildEinvoiceDraft(business: BusinessProfile, invoice: Invoice): ComplianceReadinessReport {
        val hasSellerGstin = !business.gstin.isNullOrBlank()
        val hasBuyerGstin = !invoice.customerGstin.isNullOrBlank()
        val payload = EinvoiceDraftPayload(
            taxEngineVersion = invoice.taxEngineVersion.ifBlank { GstRuleConfig.CURRENT_VERSION },
            documentNumber = invoice.invoiceNumber,
            documentTypeCode = when (invoice.parsedType) {
                com.example.data.model.InvoiceType.CREDIT_NOTE -> "CRN"
                com.example.data.model.InvoiceType.DEBIT_NOTE -> "DBN"
                else -> "INV"
            },
            supplyTypeCode = when (invoice.parsedSupplyType) {
                SupplyType.INTER_STATE -> "INTER"
                SupplyType.INTRA_UT -> "INTRA_UT"
                SupplyType.EXEMPT_ZERO -> "EXEMPT_ZERO"
                SupplyType.INTRA_STATE -> "INTRA"
            },
            sellerGstin = business.gstin,
            sellerLegalName = business.legalName?.takeIf { it.isNotBlank() } ?: business.name,
            sellerStateCode = business.stateCode,
            buyerGstin = invoice.customerGstin,
            buyerLegalName = invoice.partyName,
            placeOfSupplyStateCode = invoice.placeOfSupplyStateCode,
            totalAssessablePaise = invoice.taxableTotalPaise,
            totalCgstPaise = invoice.cgstTotalPaise,
            totalSgstOrUtgstPaise = invoice.sgstTotalPaise + invoice.utgstTotalPaise,
            totalIgstPaise = invoice.igstTotalPaise,
            totalCessPaise = invoice.cessTotalPaise,
            totalInvoiceValuePaise = invoice.grandTotalPaise
        )
        return ComplianceReadinessReport(
            taxEngineVersion = payload.taxEngineVersion,
            isB2BEligible = hasSellerGstin && hasBuyerGstin,
            irpIntegrationConfigured = false,
            readinessNote = "Deterministic local GST summary ready for manual GSTN filing or future IRP API integration. VyaparOS does not automatically submit returns or generate live IRNs.",
            payload = payload
        )
    }
}
