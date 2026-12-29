package com.inyogeshwar.agentmt.feature.settings

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

private data class GitHubProfile(
    val id: Long,
    val login: String,
    val name: String,
    val email: String,
    val bio: String,
    val company: String,
    val location: String,
    val blog: String,
    val avatarUrl: String,
    val publicRepos: Int,
    val followers: Int,
    val following: Int,
    val createdAt: String,
    val htmlUrl: String,
    val scopes: String,
)

private data class GitHubRepo(
    val fullName: String,
    val name: String,
    val description: String,
    val isPrivate: Boolean,
    val language: String,
    val updatedAt: String,
    val cloneUrl: String,
    val htmlUrl: String,
)

private object GitHubCache {
    var token: String = ""
    var profile: GitHubProfile? = null
    var repos: List<GitHubRepo> = emptyList()
    var avatar: ImageBitmap? = null
}

private suspend fun fetchGitHubData(token: String): Pair<GitHubProfile, List<GitHubRepo>> = coroutineScope {
    val userDeferred = async(Dispatchers.IO) {
        val userReq = Request.Builder()
            .url("https://api.github.com/user")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AgentMT")
            .build()
        Http.client.newCall(userReq).execute().use { r ->
            if (!r.isSuccessful) error("GitHub returned HTTP ${r.code}")
            val sc = r.header("X-OAuth-Scopes").orEmpty().ifBlank { "fine-grained" }
            val o = JSONObject(r.body?.string().orEmpty())
            GitHubProfile(
                id = o.optLong("id"),
                login = o.optString("login"),
                name = o.optString("name"),
                email = o.optString("email"),
                bio = o.optString("bio"),
                company = o.optString("company"),
                location = o.optString("location"),
                blog = o.optString("blog"),
                avatarUrl = o.optString("avatar_url"),
                publicRepos = o.optInt("public_repos"),
                followers = o.optInt("followers"),
                following = o.optInt("following"),
                createdAt = o.optString("created_at").take(10),
                htmlUrl = o.optString("html_url"),
                scopes = sc,
            )
        }
    }
    val reposDeferred = async(Dispatchers.IO) {
        runCatching {
            val rr = Request.Builder()
                .url("https://api.github.com/user/repos?sort=updated&per_page=100&affiliation=owner,collaborator")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AgentMT")
                .build()
            Http.client.newCall(rr).execute().use { r ->
                if (!r.isSuccessful) return@use emptyList()
                val arr = JSONArray(r.body?.string().orEmpty())
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    GitHubRepo(
                        fullName = o.optString("full_name"),
                        name = o.optString("name"),
                        description = o.optString("description"),
                        isPrivate = o.optBoolean("private"),
                        language = o.optString("language"),
                        updatedAt = o.optString("updated_at").take(10),
                        cloneUrl = o.optString("clone_url"),
                        htmlUrl = o.optString("html_url"),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
    userDeferred.await() to reposDeferred.await()
}

/**
 * Full AntiGem-style GitHub screen:
 * - Avatar + name + @handle + refresh
 * - Account card (SIGNED IN badge, bio, username/name/email/company/location/website/repos/followers/member since/scopes, Open profile, Sign out)
 * - Git commit identity (user.name + user.email, saved to git config)
 * - Searchable Repositories list (public + private, one-tap Clone into AgentMT projects)
 */
@Composable
fun GitHubScreen(c: AppContainer, onBack: () -> Unit, onProjectCloned: ((String) -> Unit)? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    val extra = LocalExtra.current
    var saved by remember { mutableStateOf(c.vault.has("github")) }
    var tokenInput by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var profile by remember { mutableStateOf<GitHubProfile?>(null) }
    var repos by remember { mutableStateOf<List<GitHubRepo>>(emptyList()) }
    var avatarBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var repoQuery by remember { mutableStateOf("") }
    var gitName by remember { mutableStateOf("") }
    var gitEmail by remember { mutableStateOf("") }
    var gitSavedMsg by remember { mutableStateOf<String?>(null) }
    var cloningRepo by remember { mutableStateOf<String?>(null) }
    var cloneMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(saved, tick) {
        if (!saved) {
            profile = null; repos = emptyList(); avatarBmp = null; errorMsg = null
            GitHubCache.token = ""; GitHubCache.profile = null; GitHubCache.repos = emptyList(); GitHubCache.avatar = null
            return@LaunchedEffect
        }
        val tok = c.vault.get("github") ?: return@LaunchedEffect
        if (GitHubCache.token == tok && GitHubCache.profile != null) {
            profile = GitHubCache.profile
            repos = GitHubCache.repos
            avatarBmp = GitHubCache.avatar
            if (tick == 0) { loading = false; return@LaunchedEffect }
        }
        loading = profile == null; errorMsg = null
        val res = runCatching { fetchGitHubData(tok) }
        res.onSuccess { (p, rs) ->
            profile = p
            repos = rs
            GitHubCache.token = tok
            GitHubCache.profile = p
            GitHubCache.repos = rs
            val prefs = ctx.getSharedPreferences("ui_state", android.content.Context.MODE_PRIVATE)
            val defaultEmail = if (p.email.isNotBlank()) p.email else "${p.id}+${p.login}@users.noreply.github.com"
            gitName = prefs.getString("git_user_name", null)?.ifBlank { null } ?: p.name.ifBlank { p.login }
            gitEmail = prefs.getString("git_user_email", null)?.ifBlank { null } ?: defaultEmail
            if (c.settings.state.value.userName.isBlank() && (p.name.isNotBlank() || p.login.isNotBlank())) {
                c.settings.update { it.copy(userName = p.name.ifBlank { p.login }) }
            }
            if (p.avatarUrl.isNotBlank()) {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching {
                        val req = Request.Builder().url(p.avatarUrl).build()
                        Http.client.newCall(req).execute().use { r ->
                            val bytes = r.body?.bytes() ?: return@use null
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }
                    }.getOrNull()
                }
                avatarBmp = bmp
                GitHubCache.avatar = bmp
            }
        }.onFailure { e ->
            errorMsg = e.message ?: "Failed to load GitHub profile"
        }
        loading = false
    }

    val filteredRepos = remember(repos, repoQuery) {
        val q = repoQuery.trim()
        if (q.isEmpty()) repos
        else repos.filter {
            it.name.contains(q, true) || it.description.contains(q, true) || it.language.contains(q, true)
        }
    }

    AppScaffold("GitHub", onBack, actions = {
        if (saved) IconButton(onClick = { tick++ }) { Icon(Icons.Outlined.Refresh, "Refresh") }
    }) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!saved) {
                item { SectionLabel("Connection status") }
                item {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Sign in to GitHub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Connect your GitHub account to view your profile, private & public repositories, clone repos in one tap, and push commits.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val ghCmd = "gh auth login --hostname github.com --git-protocol https --scopes repo,read:org,gist,workflow --web"
                                var syncingGh by remember { mutableStateOf(false) }
                                Button(
                                    enabled = !syncingGh,
                                    onClick = {
                                        syncingGh = true
                                        errorMsg = null
                                        scope.launch {
                                            val tok = withContext(Dispatchers.IO) {
                                                val native = com.inyogeshwar.agentmt.core.linux.NativeEnv
                                                val linux = com.inyogeshwar.agentmt.core.linux.LinuxEnv
                                                val pb = when {
                                                    native.ready -> native.process(native.home.takeIf { it.isDirectory } ?: ctx.filesDir, "gh auth token 2>/dev/null")
                                                    linux.ready -> linux.process(java.io.File(linux.hostPath("/root").path.let { if (java.io.File(it).isDirectory) it else "/" }), "gh auth token 2>/dev/null")
                                                    else -> null
                                                } ?: return@withContext null
                                                runCatching {
                                                    val p = pb.start()
                                                    val out = p.inputStream.bufferedReader().use { it.readText() }.trim()
                                                    val code = p.waitFor()
                                                    if (code == 0 && out.isNotBlank() && !out.contains(' ')) out else null
                                                }.getOrNull()
                                            }
                                            syncingGh = false
                                            if (tok != null) {
                                                c.vault.put("github", tok)
                                                saved = true
                                                tick++
                                            } else {
                                                clip.setText(AnnotatedString(ghCmd))
                                                errorMsg = "Not logged in via gh CLI yet. Run the copied command in Terminal, then tap Import from gh CLI again."
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (syncingGh) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text("Import from gh CLI (OAuth)", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        clip.setText(AnnotatedString(ghCmd))
                                        android.widget.Toast.makeText(ctx, "Copied gh Device Flow command", android.widget.Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Copy gh auth login (--web)", maxLines = 1) }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            ctx.startActivity(
                                                Intent(
                                                    Intent.ACTION_VIEW,
                                                    Uri.parse("https://github.com/settings/tokens/new?scopes=repo,read:org,gist,workflow&description=AgentMT"),
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Create PAT in Chrome", maxLines = 1) }
                                Text(
                                    "Scopes: repo · read:org · gist · workflow\nDomains: api.github.com · github.com · release-assets.githubusercontent.com",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedTextField(
                                value = tokenInput,
                                onValueChange = { tokenInput = it; errorMsg = null },
                                label = { Text("Paste GitHub token") },
                                placeholder = { Text("ghp_... or github_pat_...") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                enabled = tokenInput.isNotBlank(),
                                onClick = {
                                    c.vault.put("github", tokenInput.trim())
                                    tokenInput = ""
                                    saved = true
                                    tick++
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Connect GitHub") }
                            errorMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extra.danger) }
                        }
                    }
                }
            } else {
                if (loading && profile == null) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                errorMsg?.let { msg ->
                    item {
                        Card {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(msg, style = MaterialTheme.typography.bodyMedium, color = extra.danger)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { tick++ }) { Text("Retry") }
                                    TextButton(onClick = {
                                        c.vault.remove("github")
                                        saved = false
                                    }) { Text("Sign out", color = extra.danger) }
                                }
                            }
                        }
                    }
                }
                profile?.let { p ->
                    // Top avatar header card
                    item {
                        Card {
                            Row(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val bmp = avatarBmp
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = p.login,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(56.dp).clip(CircleShape),
                                    )
                                } else {
                                    Box(
                                        Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            (p.name.ifBlank { p.login }).firstOrNull()?.uppercase() ?: "G",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.name.ifBlank { p.login }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("@${p.login}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { tick++ }) {
                                    if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    else Icon(Icons.Outlined.Refresh, "Refresh profile")
                                }
                            }
                        }
                    }

                    // Account detail card
                    item {
                        Card {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    Pill("SIGNED IN", extra.success)
                                }
                                if (p.bio.isNotBlank()) {
                                    Text(p.bio, style = MaterialTheme.typography.bodyMedium)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                KvRow("Username", p.login, mono = true)
                                if (p.name.isNotBlank()) KvRow("Name", p.name)
                                KvRow("Email", p.email.ifBlank { "Private" })
                                if (p.company.isNotBlank()) KvRow("Company", p.company)
                                if (p.location.isNotBlank()) KvRow("Location", p.location)
                                if (p.blog.isNotBlank()) KvRow("Website", p.blog)
                                KvRow("Repositories", "${p.publicRepos} public" + if (repos.isNotEmpty()) " (${repos.size} total)" else "")
                                KvRow("Followers", "${p.followers} followers · ${p.following} following")
                                if (p.createdAt.isNotBlank()) KvRow("Member since", p.createdAt)
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                KvRow("Token scopes", p.scopes, mono = true)
                                KvRow("Git protocol", "https", mono = true)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(onClick = {
                                        if (p.htmlUrl.isNotBlank()) runCatching {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.htmlUrl)))
                                        }
                                    }) { Text("Open profile") }
                                    OutlinedButton(onClick = {
                                        c.vault.remove("github")
                                        saved = false
                                    }) { Text("Sign out", color = extra.danger) }
                                }
                            }
                        }
                    }

                    // Git identity card
                    item {
                        Card {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Git", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = extra.success)
                                    Spacer(Modifier.width(8.dp))
                                    Text("git uses your GitHub login", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text("On", style = MaterialTheme.typography.labelLarge, color = extra.success)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Text("Commit identity", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(gitName, { gitName = it; gitSavedMsg = null }, label = { Text("user.name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(gitEmail, { gitEmail = it; gitSavedMsg = null }, label = { Text("user.email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Button(onClick = {
                                        ctx.getSharedPreferences("ui_state", android.content.Context.MODE_PRIVATE).edit()
                                            .putString("git_user_name", gitName.trim())
                                            .putString("git_user_email", gitEmail.trim())
                                            .apply()
                                        gitSavedMsg = "Commit identity saved."
                                    }) { Text("Save identity") }
                                    gitSavedMsg?.let {
                                        Spacer(Modifier.width(10.dp))
                                        Text(it, style = MaterialTheme.typography.labelSmall, color = extra.success)
                                    }
                                }
                            }
                        }
                    }

                    // Repositories card
                    item {
                        Card {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Repositories (${repos.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { tick++ }) { Icon(Icons.Outlined.Refresh, "Refresh repos") }
                                }
                                OutlinedTextField(
                                    value = repoQuery,
                                    onValueChange = { repoQuery = it },
                                    placeholder = { Text("Search repositories") },
                                    leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                cloneMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                                filteredRepos.forEachIndexed { idx, repo ->
                                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                    Column(
                                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                if (repo.isPrivate) Icons.Outlined.Lock else Icons.Outlined.Book,
                                                null,
                                                Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                repo.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (repo.isPrivate) {
                                                Spacer(Modifier.width(8.dp))
                                                Pill("Private", extra.warning)
                                            }
                                            Spacer(Modifier.weight(1f))
                                            if (cloningRepo == repo.fullName) {
                                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                            } else {
                                                IconButton(
                                                    onClick = {
                                                        cloningRepo = repo.fullName
                                                        cloneMsg = "Cloning ${repo.name}…"
                                                        scope.launch {
                                                            runCatching { c.cloneRepo(repo.cloneUrl) { cloneMsg = it } }
                                                                .onSuccess { proj ->
                                                                    cloneMsg = "Cloned to ${proj.path.replace("/storage/emulated/0", "Internal storage")}"
                                                                    onProjectCloned?.invoke(proj.id)
                                                                }
                                                                .onFailure { err -> cloneMsg = "Clone failed: ${err.message}" }
                                                            cloningRepo = null
                                                        }
                                                    },
                                                    modifier = Modifier.size(34.dp),
                                                ) { Icon(Icons.Outlined.CloudDownload, "Clone ${repo.name}", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) }
                                            }
                                        }
                                        if (repo.description.isNotBlank()) {
                                            Text(
                                                repo.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            listOfNotNull(
                                                repo.language.takeIf { it.isNotBlank() },
                                                repo.updatedAt.takeIf { it.isNotBlank() }?.let { "Updated $it" },
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (filteredRepos.isEmpty()) {
                                    Text("No repositories match.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KvRow(label: String, value: String, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(116.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) Mono else null,
            fontSize = if (mono) 12.5.sp else 14.sp,
            modifier = Modifier.weight(1f),
        )
    }
}
