package com.example

import com.example.data.model.Invoice
import com.example.data.model.InvoiceStatus
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.Product
import com.example.data.model.UserRole
import com.example.data.repository.WorkspaceSnapshot
import com.example.domain.voice.VoiceCommandEngine
import com.example.domain.voice.VoiceQuickActionTarget
import com.example.domain.voice.VoiceSafetyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandEngineTest {

    private val now = System.currentTimeMillis()

    private fun sampleSnapshot(): WorkspaceSnapshot = WorkspaceSnapshot(
        products = listOf(
            Product(id = "p1", name = "USB Cable", sku = "USB-1", stockQuantityMillis = 2_000L, reorderLevelMillis = 10_000L, unit = "PCS"),
            Product(id = "p2", name = "HDMI Adapter", sku = "HDM-1", stockQuantityMillis = 0L, reorderLevelMillis = 5_000L, unit = "PCS")
        ),
        parties = listOf(
            Party(id = "c1", name = "Acme Traders", currentBalancePaise = 450_000L)
        ),
        invoices = listOf(
            Invoice(
                id = "i1",
                invoiceNumber = "INV-1",
                invoiceType = InvoiceType.TAX_INVOICE.name,
                status = InvoiceStatus.PARTIALLY_PAID.name,
                partyId = "c1",
                partyName = "Acme Traders",
                taxableTotalPaise = 1_000_000L,
                cgstTotalPaise = 90_000L,
                sgstTotalPaise = 90_000L,
                grandTotalPaise = 1_180_000L,
                paidAmountPaise = 730_000L,
                invoiceDateMillis = now
            )
        )
    )

    @Test
    fun showTodaysSales_returnsDeterministicFigures() {
        val resp = VoiceCommandEngine.processCommand(
            rawQuery = "Show today's sales.",
            snapshot = sampleSnapshot(),
            userRole = UserRole.OWNER,
            businessName = "Shree Traders",
            nowMillis = now
        )
        assertEquals(VoiceSafetyStatus.SAFE_READ_ONLY, resp.safetyStatus)
        assertEquals(VoiceQuickActionTarget.OPEN_SALES, resp.quickAction)
        assertTrue(resp.spokenText.contains("10,000"))
    }

    @Test
    fun lowStockQuery_listsLowAndOutOfStockProducts() {
        val resp = VoiceCommandEngine.processCommand(
            rawQuery = "Which products are low in stock?",
            snapshot = sampleSnapshot(),
            userRole = UserRole.INVENTORY_MANAGER,
            nowMillis = now
        )
        assertEquals(VoiceSafetyStatus.SAFE_READ_ONLY, resp.safetyStatus)
        assertEquals(VoiceQuickActionTarget.OPEN_LOW_STOCK, resp.quickAction)
        assertTrue(resp.bulletPoints.any { it.contains("USB Cable") })
        assertTrue(resp.bulletPoints.any { it.contains("HDMI Adapter") })
    }

    @Test
    fun customerReceivables_checksRoleAuthorization() {
        val ownerResp = VoiceCommandEngine.processCommand(
            rawQuery = "How much money do customers owe me?",
            snapshot = sampleSnapshot(),
            userRole = UserRole.OWNER,
            nowMillis = now
        )
        assertEquals(VoiceSafetyStatus.SAFE_READ_ONLY, ownerResp.safetyStatus)
        assertTrue(ownerResp.spokenText.contains("4,500"))

        val invMgrResp = VoiceCommandEngine.processCommand(
            rawQuery = "How much money do customers owe me?",
            snapshot = sampleSnapshot(),
            userRole = UserRole.INVENTORY_MANAGER,
            nowMillis = now
        )
        assertEquals(VoiceSafetyStatus.ACCESS_DENIED, invMgrResp.safetyStatus)
    }

    @Test
    fun generateMonthlySalesReport_allowedForOwner_deniedForSalesperson() {
        val ownerResp = VoiceCommandEngine.processCommand(
            rawQuery = "Generate this month's sales report.",
            snapshot = sampleSnapshot(),
            userRole = UserRole.OWNER,
            nowMillis = now
        )
        assertEquals(VoiceSafetyStatus.SAFE_READ_ONLY, ownerResp.safetyStatus)
        assertEquals(VoiceQuickActionTarget.OPEN_REPORTS, ownerResp.quickAction)
        assertTrue(ownerResp.summaryText.contains("10,000"))

        val salesResp = VoiceCommandEngine.processCommand(
            rawQuery = "Generate this month's sales report.",
            snapshot = sampleSnapshot(),
            userRole = UserRole.SALESPERSON,
            nowMillis = now
        )
        assertEquals(VoiceSafetyStatus.ACCESS_DENIED, salesResp.safetyStatus)
    }

    @Test
    fun mutatingCommands_areStrictlyBlockedByVoiceSafetyGuard() {
        val blockedQueries = listOf(
            "Create an invoice for Acme Traders for 5000 rupees",
            "Delete the last expense",
            "Pay supplier 10000 rupees now",
            "Cancel invoice INV-1",
            "Adjust stock for USB Cable to 50"
        )
        blockedQueries.forEach { q ->
            val resp = VoiceCommandEngine.processCommand(q, sampleSnapshot(), UserRole.OWNER, nowMillis = now)
            assertEquals("Expected blocked for: $q", VoiceSafetyStatus.BLOCKED_TRANSACTION, resp.safetyStatus)
            assertFalse(resp.shouldDelegateToAiAnalyst)
        }
    }
}
