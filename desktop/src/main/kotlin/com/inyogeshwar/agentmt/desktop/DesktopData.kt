package com.inyogeshwar.agentmt.desktop

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.inyogeshwar.agentmt.agent.skills.BuiltinSkills
import com.inyogeshwar.agentmt.data.db.AgentDb
import com.inyogeshwar.agentmt.data.db.CredentialDao
import com.inyogeshwar.agentmt.data.db.CredentialEntity
import com.inyogeshwar.agentmt.data.db.McpDao
import com.inyogeshwar.agentmt.data.db.McpServerEntity
import com.inyogeshwar.agentmt.data.db.MessageDao
import com.inyogeshwar.agentmt.data.db.MessageEntity
import com.inyogeshwar.agentmt.data.db.PluginDao
import com.inyogeshwar.agentmt.data.db.PluginEntity
import com.inyogeshwar.agentmt.data.db.ProjectDao
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.data.db.ProviderDao
import com.inyogeshwar.agentmt.data.db.ProviderEntity
import com.inyogeshwar.agentmt.data.db.RoutingDao
import com.inyogeshwar.agentmt.data.db.RoutingProfileEntity
import com.inyogeshwar.agentmt.data.db.RuleDao
import com.inyogeshwar.agentmt.data.db.RuleEntity
import com.inyogeshwar.agentmt.data.db.RunDao
import com.inyogeshwar.agentmt.data.db.RunEntity
import com.inyogeshwar.agentmt.data.db.SessionDao
import com.inyogeshwar.agentmt.data.db.SessionEntity
import com.inyogeshwar.agentmt.data.db.TagDao
import com.inyogeshwar.agentmt.data.db.TagEntity
import com.inyogeshwar.agentmt.data.db.TagLinkEntity
import com.inyogeshwar.agentmt.data.db.UsageDao
import com.inyogeshwar.agentmt.data.db.UsageEntity
import com.inyogeshwar.agentmt.data.prefs.AppSettings
import com.inyogeshwar.agentmt.data.prefs.SettingsSource
import com.inyogeshwar.agentmt.data.prefs.mergeJson
import com.inyogeshwar.agentmt.data.prefs.toJson
import com.inyogeshwar.agentmt.data.secure.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The desktop database: the same entities and DAOs as Android, on the bundled SQLite driver. */
@Database(
    entities = [
        ProjectEntity::class, SessionEntity::class, MessageEntity::class, RunEntity::class,
        ProviderEntity::class, RuleEntity::class, McpServerEntity::class,
        CredentialEntity::class, RoutingProfileEntity::class, UsageEntity::class,
        TagEntity::class, TagLinkEntity::class, PluginEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class DesktopDatabase : RoomDatabase(), AgentDb {
    abstract override fun projects(): ProjectDao
    abstract override fun sessions(): SessionDao
    abstract override fun messages(): MessageDao
    abstract override fun runs(): RunDao
    abstract override fun providers(): ProviderDao
    abstract override fun rules(): RuleDao
    abstract override fun mcp(): McpDao
    abstract override fun credentials(): CredentialDao
    abstract override fun routing(): RoutingDao
    abstract override fun usage(): UsageDao
    abstract override fun tags(): TagDao
    abstract override fun plugins(): PluginDao

    companion object {
        fun open(file: File): DesktopDatabase =
            Room.databaseBuilder<DesktopDatabase>(name = file.absolutePath)
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()

        /** 1.1 (AgentMT 0.14): per-message token usage and model, same columns as Android's 2 → 3. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                listOf(
                    "ALTER TABLE messages ADD COLUMN inputTokens INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE messages ADD COLUMN outputTokens INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE messages ADD COLUMN cachedTokens INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE messages ADD COLUMN model TEXT",
                ).forEach { sql -> connection.prepare(sql).use { it.step() } }
            }
        }

        /** Archived chats, matching Android's 3 → 4 migration. */
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                connection.prepare("ALTER TABLE sessions ADD COLUMN archived INTEGER NOT NULL DEFAULT 0").use { it.step() }
            }
        }

        /** Security: rule environment column, matching Android's 4 → 5 migration. */
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                connection.prepare("ALTER TABLE rules ADD COLUMN env TEXT NOT NULL DEFAULT ''").use { it.step() }
            }
        }
    }
}

/** Settings as a JSON file (same keys as Android's workspace export). */
class JsonSettings(private val file: File) : SettingsSource {
    private val _state = MutableStateFlow(load())
    override val state: StateFlow<AppSettings> = _state.asStateFlow()

    private fun load(): AppSettings = runCatching {
        if (!file.isFile) AppSettings() else AppSettings().mergeJson(JSONObject(file.readText())).copy(onboarded = JSONObject(file.readText()).optBoolean("onboarded", false))
    }.getOrDefault(AppSettings())

    @Synchronized
    override fun update(f: (AppSettings) -> AppSettings) {
        _state.update(f)
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(state.value.toJson().put("onboarded", state.value.onboarded).toString(2))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }
}

/**
 * API keys and tokens in an AES-256-GCM encrypted file. The key sits in a separate file readable only by the user
 * (0600 on macOS/Linux; the per-user profile folder on Windows). This keeps keys out of plain text and backups of the
 * secrets file alone, like Android's vault; it is not an OS keychain.
 */
class FileSecretStore(private val dir: File) : SecretStore {
    private val keyFile = File(dir, "vault.key")
    private val dataFile = File(dir, "vault.bin")
    private val rng = SecureRandom()
    private val key: SecretKey by lazy {
        if (!keyFile.isFile) {
            val bytes = ByteArray(32).also { rng.nextBytes(it) }
            keyFile.writeBytes(bytes)
            restrict(keyFile)
        }
        SecretKeySpec(keyFile.readBytes(), "AES")
    }
    private val map: MutableMap<String, String> by lazy { read() }

    private fun restrict(f: File) {
        f.setReadable(false, false); f.setReadable(true, true)
        f.setWritable(false, false); f.setWritable(true, true)
        f.setExecutable(false, false)
    }

    private fun read(): MutableMap<String, String> = runCatching {
        if (!dataFile.isFile) return@runCatching HashMap()
        val all = dataFile.readBytes()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, all, 0, 12))
        val o = JSONObject(String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8))
        val names = o.names()
        HashMap<String, String>().apply { if (names != null) for (i in 0 until names.length()) put(names.getString(i), o.getString(names.getString(i))) }
    }.getOrDefault(HashMap())

    private fun write() {
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val o = JSONObject(); map.forEach { (k, v) -> o.put(k, v) }
        val tmp = File(dir, "vault.bin.tmp")
        tmp.writeBytes(iv + c.doFinal(o.toString().toByteArray(Charsets.UTF_8)))
        restrict(tmp)
        if (!tmp.renameTo(dataFile)) { dataFile.delete(); tmp.renameTo(dataFile) }
    }

    @Synchronized override fun put(name: String, value: String) { map[name] = value; write() }
    @Synchronized override fun get(name: String): String? = map[name]
    @Synchronized override fun has(name: String): Boolean = map.containsKey(name)
    @Synchronized override fun names(): Set<String> = map.keys.toSet()
    @Synchronized override fun remove(name: String) { if (map.remove(name) != null) write() }

    @Suppress("unused")
    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
}

/** Built-in skills shipped as resources under agentmt/skills (copied from the Android assets at build time). */
object ResourceSkills : BuiltinSkills {
    private fun res(path: String) = ResourceSkills::class.java.classLoader.getResourceAsStream("agentmt/$path")
    override fun list(): List<String> = res("skills/index.txt")?.bufferedReader()?.use { it.readText() }
        ?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    override fun read(path: String): String = res(path)?.bufferedReader()?.use { it.readText() } ?: throw java.io.FileNotFoundException(path)
    fun catalog(): String = read("catalog/providers.json")
}
