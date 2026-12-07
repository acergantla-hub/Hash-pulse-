package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.CoinType
import com.example.data.model.MinerPreferences
import com.example.data.model.PoolProvider
import com.example.data.model.TrackedWallet
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CloudSyncRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth?
) {

    constructor(context: Context) : this(
        db = if (GoogleAuthHelper.isFirebaseInitialized(context)) {
            try {
                FirebaseFirestore.getInstance(
                    context.applicationContext.getString(R.string.firestore_database_id)
                )
            } catch (_: Exception) {
                null
            }
        } else {
            null
        },
        auth = if (GoogleAuthHelper.isFirebaseInitialized(context)) {
            try {
                Firebase.auth
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
    )

    val isCloudEnabled: Boolean get() = db != null && auth != null

    // Local fallback state used only when APK is built outside Firebase (no google-services.json)
    private val localWallets = MutableStateFlow<List<TrackedWallet>>(emptyList())
    private val localPreferences = MutableStateFlow(MinerPreferences(userId = "local_standalone"))

    private fun requireUserId(): String {
        return auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google before syncing data.")
    }

    fun observeWallets(): Flow<List<TrackedWallet>> {
        val firestore = db
        val firebaseAuth = auth
        if (firestore == null || firebaseAuth == null) {
            return localWallets
        }
        return flow {
            val uid = requireUserId()
            val path = "users/$uid/wallets"
            emitAll(
                firestore.collection("users")
                    .document(uid)
                    .collection("wallets")
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObjects(
                            TrackedWallet::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && firebaseAuth.currentUser?.uid == uid) {
                            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                        }
                        throw error
                    }
            )
        }
    }

    fun observePreferences(): Flow<MinerPreferences> {
        val firestore = db
        val firebaseAuth = auth
        if (firestore == null || firebaseAuth == null) {
            return localPreferences
        }
        return flow {
            val uid = requireUserId()
            val path = "users/$uid/preferences/settings"
            emitAll(
                firestore.collection("users")
                    .document(uid)
                    .collection("preferences")
                    .document("settings")
                    .snapshots()
                    .map { snapshot ->
                        if (snapshot.exists()) {
                            snapshot.toObject(
                                MinerPreferences::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            ) ?: MinerPreferences(userId = uid)
                        } else {
                            MinerPreferences(userId = uid)
                        }
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && firebaseAuth.currentUser?.uid == uid) {
                            handleFirestoreError(exceptionToLog, OperationType.GET, path)
                        }
                        throw error
                    }
            )
        }
    }

    suspend fun addWallet(
        label: String,
        coin: CoinType,
        poolProvider: PoolProvider,
        walletAddress: String,
        rigPowerWatts: Long,
        customStratumHost: String? = null,
        customStratumPort: Int? = null
    ): Result<String> {
        val cleanLabel = label.trim()
        val cleanAddress = walletAddress.trim()
        val cleanHost = customStratumHost?.trim()?.takeIf { it.isNotEmpty() }

        val firestore = db
        if (firestore == null || auth == null) {
            return try {
                require(cleanLabel.length in 1..60) { "Label must be between 1 and 60 characters." }
                require(cleanAddress.length in 16..140) { "Wallet address must be 16 to 140 characters." }
                require(rigPowerWatts in 1L..50000L) { "Rig wattage must be between 1 and 50,000 W." }
                val id = UUID.randomUUID().toString()
                val wallet = TrackedWallet(
                    id = id,
                    userId = "local_standalone",
                    label = cleanLabel,
                    coin = coin.name,
                    poolProvider = poolProvider.name,
                    walletAddress = cleanAddress,
                    customStratumHost = cleanHost,
                    customStratumPort = customStratumPort,
                    rigPowerWatts = rigPowerWatts,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
                localWallets.update { listOf(wallet) + it }
                Result.success(id)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/wallets"
        return try {
            val uid = requireUserId()
            require(cleanLabel.length in 1..60) { "Label must be between 1 and 60 characters." }
            require(cleanAddress.length in 16..140) { "Wallet address must be 16 to 140 characters." }
            require(rigPowerWatts in 1L..50000L) { "Rig wattage must be between 1 and 50,000 W." }
            if (cleanHost != null) {
                require(cleanHost.length <= 160) { "Stratum host must be under 160 characters." }
            }
            if (customStratumPort != null) {
                require(customStratumPort in 1..65535) { "Stratum port must be between 1 and 65535." }
            }

            val docRef = firestore.collection("users")
                .document(uid)
                .collection("wallets")
                .document()
            docPath = docRef.path

            val payload = linkedMapOf<String, Any?>(
                "userId" to uid,
                "label" to cleanLabel,
                "coin" to coin.name,
                "poolProvider" to poolProvider.name,
                "walletAddress" to cleanAddress,
                "customStratumHost" to cleanHost,
                "customStratumPort" to customStratumPort?.toLong(),
                "rigPowerWatts" to rigPowerWatts,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteWallet(walletId: String): Result<Unit> {
        val firestore = db
        if (firestore == null || auth == null) {
            localWallets.update { list -> list.filterNot { it.id == walletId } }
            return Result.success(Unit)
        }
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/wallets/$walletId"
        return try {
            val uid = requireUserId()
            require(walletId.isNotBlank()) { "Wallet ID is required." }
            val docRef = firestore.collection("users")
                .document(uid)
                .collection("wallets")
                .document(walletId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun savePreferences(
        electricityCostPerKwh: Double,
        maxTempCelsius: Long,
        minBatteryPercent: Long,
        threadCount: Long,
        defaultCoin: CoinType
    ): Result<Unit> {
        val firestore = db
        if (firestore == null || auth == null) {
            return try {
                require(electricityCostPerKwh in 0.0..5.0) { "Electricity cost must be between $0.00 and $5.00/kWh." }
                require(maxTempCelsius in 35L..55L) { "Thermal limit must be between 35°C and 55°C." }
                require(minBatteryPercent in 5L..80L) { "Minimum battery cutoff must be between 5% and 80%." }
                require(threadCount in 1L..32L) { "Thread count must be between 1 and 32." }
                localPreferences.value = localPreferences.value.copy(
                    electricityCostPerKwh = electricityCostPerKwh,
                    maxTempCelsius = maxTempCelsius,
                    minBatteryPercent = minBatteryPercent,
                    threadCount = threadCount,
                    defaultCoin = defaultCoin.name,
                    updatedAt = Timestamp.now()
                )
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/preferences/settings"
        return try {
            val uid = requireUserId()
            require(electricityCostPerKwh in 0.0..5.0) { "Electricity cost must be between $0.00 and $5.00/kWh." }
            require(maxTempCelsius in 35L..55L) { "Thermal limit must be between 35°C and 55°C." }
            require(minBatteryPercent in 5L..80L) { "Minimum battery cutoff must be between 5% and 80%." }
            require(threadCount in 1L..32L) { "Thread count must be between 1 and 32." }

            val docRef = firestore.collection("users")
                .document(uid)
                .collection("preferences")
                .document("settings")
            docPath = docRef.path

            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = mapOf(
                    "electricityCostPerKwh" to electricityCostPerKwh,
                    "maxTempCelsius" to maxTempCelsius,
                    "minBatteryPercent" to minBatteryPercent,
                    "threadCount" to threadCount,
                    "defaultCoin" to defaultCoin.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "electricityCostPerKwh" to electricityCostPerKwh,
                    "maxTempCelsius" to maxTempCelsius,
                    "minBatteryPercent" to minBatteryPercent,
                    "threadCount" to threadCount,
                    "defaultCoin" to defaultCoin.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
