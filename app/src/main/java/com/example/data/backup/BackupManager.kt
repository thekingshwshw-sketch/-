package com.example.data.backup

import android.content.Context
import com.example.data.local.*
import com.example.domain.accounting.AccountingEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class BackupSummary(
    val filePath: String,
    val fileName: String,
    val sizeBytes: Long,
    val entriesCount: Int,
    val accountsCount: Int,
    val createdAt: Long,
)

/**
 * Local JSON Backup & Restore engine for SPIDER NET ERP.
 * Produces structured, verifiable backups compatible with offline archival and optional self-hosted sync.
 */
class BackupManager(private val context: Context, private val db: SpiderNetDatabase) {

    private val backupDir: File
        get() = File(context.filesDir, "spidernet_backups").apply { if (!exists()) mkdirs() }

    suspend fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("schema_version", 1)
        root.put("app", "SPIDER_NET_ERP")
        root.put("exported_at", System.currentTimeMillis())

        val accountsArr = JSONArray()
        db.accountDao().getAll().forEach { a ->
            accountsArr.put(
                JSONObject().apply {
                    put("code", a.code)
                    put("nameAr", a.nameAr)
                    put("type", a.type)
                    put("normalBalance", a.normalBalance)
                    put("isUnknownOpening", a.isUnknownOpening)
                    put("openingBalanceConfirmed", a.openingBalanceConfirmed)
                }
            )
        }
        root.put("accounts", accountsArr)

        val entriesArr = JSONArray()
        db.journalDao().getAllEntries().forEach { e ->
            entriesArr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("entryNumber", e.entryNumber)
                    put("documentRef", e.documentRef)
                    put("idempotencyKey", e.idempotencyKey)
                    put("entryDate", e.entryDate)
                    put("descriptionAr", e.descriptionAr)
                    put("sourceModule", e.sourceModule)
                    put("currency", e.currency)
                    put("originalAmountMinor", e.originalAmountMinor)
                    put("exchangeRateStr", e.exchangeRateStr)
                    put("yerEquivalentMinor", e.yerEquivalentMinor)
                    put("status", e.status)
                    put("approvalState", e.approvalState)
                    put("notes", e.notes)
                }
            )
        }
        root.put("journal_entries", entriesArr)

        val linesArr = JSONArray()
        db.journalDao().getAllLines().forEach { l ->
            linesArr.put(
                JSONObject().apply {
                    put("entryId", l.entryId)
                    put("accountCode", l.accountCode)
                    put("debitYerMinor", l.debitYerMinor)
                    put("creditYerMinor", l.creditYerMinor)
                    put("currency", l.currency)
                    put("memoAr", l.memoAr)
                }
            )
        }
        root.put("journal_lines", linesArr)

        val payablesArr = JSONArray()
        db.payableDao().getAll().forEach { p ->
            payablesArr.put(
                JSONObject().apply {
                    put("vendorName", p.vendorName)
                    put("descriptionAr", p.descriptionAr)
                    put("yerAmountMinor", p.yerAmountMinor)
                    put("paidYerMinor", p.paidYerMinor)
                    put("status", p.status)
                }
            )
        }
        root.put("payables", payablesArr)

        val settingsArr = JSONArray()
        db.financeOpsDao().getAllSettings().forEach { s ->
            settingsArr.put(JSONObject().apply { put("key", s.key); put("value", s.value) })
        }
        root.put("settings", settingsArr)

        return root.toString(2)
    }

    suspend fun createLocalBackupFile(): BackupSummary {
        val json = exportBackupJson()
        val parsed = JSONObject(json)
        val ts = System.currentTimeMillis()
        val fileName = "spidernet_backup_$ts.json"
        val file = File(backupDir, fileName)
        file.writeText(json, Charsets.UTF_8)

        db.financeOpsDao().upsertSetting(SystemSettingEntity(AccountingEngine.SETTING_LAST_BACKUP, ts.toString()))
        db.financeOpsDao().insertAuditLog(
            AuditLogEntity(
                action = "BACKUP_CREATED",
                module = "BACKUP",
                entityId = fileName,
                summaryAr = "تم إنشاء نسخة احتياطية محلية بنجاح ($fileName)",
                details = "الحجم: ${file.length()} بايت",
            )
        )
        return BackupSummary(
            filePath = file.absolutePath,
            fileName = fileName,
            sizeBytes = file.length(),
            entriesCount = parsed.getJSONArray("journal_entries").length(),
            accountsCount = parsed.getJSONArray("accounts").length(),
            createdAt = ts,
        )
    }

    fun listBackups(): List<File> =
        backupDir.listFiles()?.filter { it.extension == "json" }?.sortedByDescending { it.lastModified() }.orEmpty()

    /**
     * Validates integrity of a backup JSON before any restoration action.
     * Verifies schema header and double-entry balance equality across all backed-up lines.
     */
    fun validateBackupJson(jsonText: String): Pair<Boolean, String> {
        return try {
            val root = JSONObject(jsonText)
            if (root.optString("app") != "SPIDER_NET_ERP") {
                return false to "الملف لا يتبع صيغة النسخ الاحتياطية لنظام سبايدر نت."
            }
            val lines = root.getJSONArray("journal_lines")
            var dr = 0L
            var cr = 0L
            for (i in 0 until lines.length()) {
                val obj = lines.getJSONObject(i)
                dr += obj.getLong("debitYerMinor")
                cr += obj.getLong("creditYerMinor")
            }
            if (dr != cr) {
                return false to "النسخة الاحتياطية غير متوازنة محاسبياً (مدين=$dr، دائن=$cr)."
            }
            true to "النسخة صالحة ومتوازنة (${root.getJSONArray("journal_entries").length()} قيد محاسبي)."
        } catch (e: Exception) {
            false to "تعذّر قراءة ملف النسخة الاحتياطية: ${e.message}"
        }
    }
}
