package app.duesup.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

/**
 * Firestore access. Writes are fire-and-forget so they work offline (Firestore queues them and
 * syncs later); failures are reported through [errors].
 */
class Repo(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {

    companion object {
        val errors = MutableSharedFlow<String>(extraBufferCapacity = 8)
    }

    private val col get() = db.collection("ledgers")

    private fun fail(e: Exception) {
        errors.tryEmit(e.localizedMessage ?: "Something went wrong")
    }

    fun ledgers(uid: String): Flow<List<Ledger>?> = callbackFlow {
        val reg = col.whereArrayContains("members", uid).addSnapshotListener { snap, e ->
            if (e != null) {
                fail(e)
                trySend(emptyList())
                return@addSnapshotListener
            }
            val list = snap?.documents.orEmpty().map { it.toLedger() }.sortedByDescending { it.updatedMs }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun entries(ledgerId: String): Flow<List<Entry>?> = callbackFlow {
        val reg = col.document(ledgerId).collection("entries")
            .orderBy("date", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    fail(e)
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.documents.orEmpty().map { it.toEntry() })
            }
        awaitClose { reg.remove() }
    }

    fun createLedger(uid: String, myName: String, friendName: String, friendEmail: String?): String {
        val ref = col.document()
        val data = hashMapOf<String, Any?>(
            "a" to uid,
            "b" to null,
            "members" to listOf(uid),
            "aName" to myName,
            "bName" to friendName,
            "bEmail" to friendEmail?.trim()?.lowercase()?.ifEmpty { null },
            "currency" to "INR",
            "net" to 0L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        ref.set(data).addOnFailureListener { fail(it) }
        return ref.id
    }

    fun updateFriend(ledger: Ledger, friendName: String, friendEmail: String?) {
        col.document(ledger.id).update(
            mapOf(
                "bName" to friendName,
                "bEmail" to friendEmail?.trim()?.lowercase()?.ifEmpty { null },
            )
        ).addOnFailureListener { fail(it) }
    }

    fun saveEntry(
        ledger: Ledger, old: Entry?, uid: String,
        giver: String, amount: Long, kind: String, note: String, total: Long?, dateMs: Long,
    ) {
        val lref = col.document(ledger.id)
        val eref = if (old != null) lref.collection("entries").document(old.id) else lref.collection("entries").document()
        val delta = Balance.effect(giver, amount) - (old?.let { Balance.effect(it.giver, it.amount) } ?: 0L)
        val data = hashMapOf<String, Any?>(
            "giver" to giver,
            "amount" to amount,
            "kind" to kind,
            "note" to note.trim(),
            "total" to total,
            "date" to Timestamp(Date(dateMs)),
        )
        if (old == null) {
            data["createdBy"] = uid
            data["createdAt"] = FieldValue.serverTimestamp()
        } else {
            data["editedBy"] = uid
            data["editedAt"] = FieldValue.serverTimestamp()
        }
        db.batch().apply {
            set(eref, data, SetOptions.merge())
            update(lref, mapOf<String, Any>("net" to FieldValue.increment(delta), "updatedAt" to FieldValue.serverTimestamp()))
        }.commit().addOnFailureListener { fail(it) }
    }

    fun deleteEntry(ledger: Ledger, entry: Entry) {
        val lref = col.document(ledger.id)
        db.batch().apply {
            delete(lref.collection("entries").document(entry.id))
            update(
                lref,
                mapOf<String, Any>(
                    "net" to FieldValue.increment(-Balance.effect(entry.giver, entry.amount)),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
        }.commit().addOnFailureListener { fail(it) }
    }

    suspend fun deleteLedger(ledger: Ledger) {
        try {
            val lref = col.document(ledger.id)
            val entries = lref.collection("entries").get().await()
            entries.documents.chunked(400).forEach { chunk ->
                db.batch().apply { chunk.forEach { delete(it.reference) } }.commit().await()
            }
            lref.delete().await()
        } catch (e: Exception) {
            fail(e)
        }
    }

    /** Join any ledgers where someone added this (verified) email. */
    suspend fun claimInvites(uid: String, email: String?, name: String) {
        val em = email?.trim()?.lowercase() ?: return
        try {
            val snap = col.whereEqualTo("bEmail", em).whereEqualTo("b", null).get().await()
            for (d in snap.documents) {
                if (d.getString("a") == uid) continue
                d.reference.update(
                    mapOf<String, Any>(
                        "b" to uid,
                        "members" to FieldValue.arrayUnion(uid),
                        "bName" to name,
                    )
                ).await()
            }
        } catch (e: Exception) {
            fail(e)
        }
    }

    fun updateMyName(uid: String, name: String, ledgers: List<Ledger>) {
        if (ledgers.isEmpty()) return
        ledgers.chunked(400).forEach { chunk ->
            db.batch().apply {
                chunk.forEach { l -> update(col.document(l.id), if (l.a == uid) "aName" else "bName", name) }
            }.commit().addOnFailureListener { fail(it) }
        }
    }

    /** For account deletion: delete private ledgers, leave shared ones so the other person keeps their history. */
    suspend fun removeAccountData(uid: String, ledgers: List<Ledger>) {
        for (l in ledgers) {
            if (l.members.size <= 1) deleteLedger(l)
            else col.document(l.id).update("members", FieldValue.arrayRemove(uid)).await()
        }
    }
}

private fun DocumentSnapshot.toLedger() = Ledger(
    id = id,
    a = getString("a").orEmpty(),
    b = getString("b"),
    members = (get("members") as? List<*>)?.filterIsInstance<String>().orEmpty(),
    aName = getString("aName").orEmpty(),
    bName = getString("bName").orEmpty(),
    bEmail = getString("bEmail"),
    currency = getString("currency") ?: "INR",
    net = getLong("net") ?: 0L,
    updatedMs = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L,
)

private fun DocumentSnapshot.toEntry() = Entry(
    id = id,
    giver = getString("giver") ?: "a",
    amount = getLong("amount") ?: 0L,
    kind = getString("kind") ?: "money",
    note = getString("note").orEmpty(),
    total = getLong("total"),
    dateMs = getTimestamp("date")?.toDate()?.time ?: 0L,
    createdBy = getString("createdBy").orEmpty(),
    pending = metadata.hasPendingWrites(),
)
