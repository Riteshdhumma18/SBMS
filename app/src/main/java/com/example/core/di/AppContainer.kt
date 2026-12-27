package com.example.core.di

import android.content.Context
import android.util.Log
import com.example.R
import com.example.ai.BusinessAiService
import com.example.ai.DocumentIntelligenceService
import com.example.ai.FirebaseBusinessAiService
import com.example.ai.FirebaseDocumentIntelligenceService
import com.example.ai.FirebaseReceiptOcrService
import com.example.ai.ReceiptOcrService
import com.example.core.preferences.AppPreferencesRepository
import com.example.data.repository.BusinessRepository
import com.example.data.repository.PurchaseRepository
import com.example.data.repository.TeamBranchRepository
import com.example.data.repository.WorkspaceSnapshotRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings

interface AppContainer {
    val auth: FirebaseAuth
    val firestore: FirebaseFirestore
    val preferencesRepository: AppPreferencesRepository
    val businessRepository: BusinessRepository
    val workspaceSnapshotRepository: WorkspaceSnapshotRepository
    val purchaseRepository: PurchaseRepository
    val teamBranchRepository: TeamBranchRepository
    val aiService: BusinessAiService
    val receiptOcrService: ReceiptOcrService
    val documentIntelligenceService: DocumentIntelligenceService
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val appContext = context.applicationContext

    override val auth: FirebaseAuth by lazy { Firebase.auth }

    override val firestore: FirebaseFirestore by lazy {
        val databaseId = appContext.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(databaseId).apply {
            try {
                firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(persistentCacheSettings { })
                }
            } catch (e: IllegalStateException) {
                Log.d("AppContainer", "Firestore settings already locked on existing instance.")
            }
        }
    }

    override val preferencesRepository: AppPreferencesRepository by lazy {
        AppPreferencesRepository(appContext)
    }

    override val businessRepository: BusinessRepository by lazy {
        BusinessRepository(db = firestore, auth = auth)
    }

    override val workspaceSnapshotRepository: WorkspaceSnapshotRepository by lazy {
        WorkspaceSnapshotRepository(db = firestore, auth = auth)
    }

    override val purchaseRepository: PurchaseRepository by lazy {
        PurchaseRepository(db = firestore, auth = auth)
    }

    override val teamBranchRepository: TeamBranchRepository by lazy {
        TeamBranchRepository(db = firestore, auth = auth)
    }

    override val aiService: BusinessAiService by lazy {
        FirebaseBusinessAiService()
    }

    override val receiptOcrService: ReceiptOcrService by lazy {
        FirebaseReceiptOcrService()
    }

    override val documentIntelligenceService: DocumentIntelligenceService by lazy {
        FirebaseDocumentIntelligenceService()
    }
}
