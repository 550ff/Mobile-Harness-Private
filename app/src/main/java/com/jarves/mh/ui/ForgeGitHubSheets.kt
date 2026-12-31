package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarves.mh.model.Project
import com.jarves.mh.model.ProjectChat
import com.jarves.mh.network.GitHubRepository
import com.jarves.mh.runtime.ForgeGitDiff
import com.jarves.mh.runtime.ForgeGitEntry
import com.jarves.mh.runtime.ForgeGitStatus
import com.jarves.mh.runtime.ForgeProjectGit
import kotlinx.coroutines.launch

private enum class ImportSourceTab { GITHUB, URL, ZIP }

/**
 * Pure OLED black & white iOS sheet for GitHub OAuth sign-in, private/public repo cloning,
 * HTTPS Git URL cloning, and ZIP project imports into shared `/workspace/<slug>` folders.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForgeImportCloneSheet(
    state: AppUiState,
    onStartGitHubLogin: () -> Unit,
    onNewGitHubCode: () -> Unit,
    onRefreshRepos: () -> Unit,
    onDisconnectGitHub: () -> Unit,
    onCloneGitHub: (GitHubRepository) -> Unit,
    onCloneUrl: (String) -> Unit,
    onImportZip: (Uri) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var tab by rememberSaveable { mutableStateOf(ImportSourceTab.GITHUB) }
    var repoSearch by rememberSaveable { mutableStateOf("") }
    var gitUrl by rememberSaveable { mutableStateOf("") }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            onImportZip(uri)
            onDismiss()
        }
    }

    LaunchedEffect(state.githubAuthStatus) {
        if (state.githubAuthStatus == GitHubAuthStatus.CONNECTED &&
            state.githubRepositories.isEmpty() &&
            !state.githubRepositoriesLoading
        ) {
            onRefreshRepos()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141416),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Clone & Import", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = Color(0xFF8E8E93))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(Color(0xFF0A0A0C))
                    .border(1.dp, Color(0xFF242426), CircleShape)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SheetSegment("GitHub", tab == ImportSourceTab.GITHUB, Modifier.weight(1f)) { tab = ImportSourceTab.GITHUB }
                SheetSegment("URL", tab == ImportSourceTab.URL, Modifier.weight(1f)) { tab = ImportSourceTab.URL }
                SheetSegment("ZIP", tab == ImportSourceTab.ZIP, Modifier.weight(1f)) { tab = ImportSourceTab.ZIP }
            }

            when (tab) {
                ImportSourceTab.GITHUB -> when (state.githubAuthStatus) {
                    GitHubAuthStatus.DISCONNECTED, GitHubAuthStatus.ERROR -> {
                        DepthCard(cornerRadius = 20.dp, elevated = true, contentPadding = 18.dp) {
                            Text(
                                state.githubLogin?.let { "@$it" } ?: "GitHub CLI",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                state.githubMessage ?: "Clone private & public repos, push directly from Forge.",
                                fontSize = 13.5.sp,
                                color = Color(0xFF8E8E93),
                            )
                            Spacer(Modifier.height(16.dp))
                            IosPrimaryPill(
                                label = "Sign In with GitHub",
                                modifier = Modifier.fillMaxWidth(),
                                height = 52.dp,
                                onClick = onStartGitHubLogin,
                            )
                        }
                    }

                    GitHubAuthStatus.STARTING -> {
                        DepthCard(cornerRadius = 20.dp, elevated = true, contentPadding = 22.dp) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                                Text(
                                    state.githubMessage ?: "Starting GitHub login…",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }
                    }

                    GitHubAuthStatus.AWAITING_USER -> {
                        DepthCard(cornerRadius = 20.dp, elevated = true, highlighted = true, contentPadding = 20.dp) {
                            Text("One-time code", fontSize = 13.sp, color = Color(0xFF8E8E93))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                state.githubUserCode.orEmpty(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 3.sp,
                                color = Color.White,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .iosSpringClick {
                                        state.githubUserCode?.let {
                                            clipboard.setText(AnnotatedString(it))
                                            onToast("Code copied")
                                        }
                                    },
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                IosPrimaryPill(
                                    label = "Open GitHub",
                                    modifier = Modifier.weight(1f),
                                    height = 48.dp,
                                    onClick = {
                                        val url = state.githubVerificationUri ?: "https://github.com/login/device"
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    },
                                )
                                IosSecondaryPill(
                                    label = "Copy",
                                    height = 48.dp,
                                    onClick = {
                                        state.githubUserCode?.let {
                                            clipboard.setText(AnnotatedString(it))
                                            onToast("Code copied")
                                        }
                                    },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "New code",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF8E8E93),
                                modifier = Modifier.iosSpringClick(onClick = onNewGitHubCode).padding(vertical = 4.dp),
                            )
                        }
                    }

                    GitHubAuthStatus.CONNECTED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                state.githubLogin?.let { "@$it" } ?: "Connected",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Refresh",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    modifier = Modifier.iosSpringClick(enabled = !state.githubRepositoriesLoading, onClick = onRefreshRepos),
                                )
                                Text(
                                    "Sign Out",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF8E8E93),
                                    modifier = Modifier.iosSpringClick(onClick = onDisconnectGitHub),
                                )
                            }
                        }

                        OutlinedTextField(
                            value = repoSearch,
                            onValueChange = { repoSearch = it },
                            singleLine = true,
                            placeholder = { Text("Search repos") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        )

                        if (state.githubRepositoriesLoading) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                color = Color.White,
                                trackColor = Color(0xFF262629),
                            )
                        }

                        val filtered = remember(state.githubRepositories, repoSearch) {
                            val q = repoSearch.trim()
                            if (q.isEmpty()) state.githubRepositories
                            else state.githubRepositories.filter { it.fullName.contains(q, ignoreCase = true) }
                        }

                        if (filtered.isEmpty() && !state.githubRepositoriesLoading) {
                            Text("No repos found", fontSize = 14.sp, color = Color(0xFF8E8E93))
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 310.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(filtered, key = { it.fullName }) { repo ->
                                    DepthCard(
                                        cornerRadius = 18.dp,
                                        elevated = true,
                                        contentPadding = 14.dp,
                                        onClick = {
                                            onCloneGitHub(repo)
                                            onDismiss()
                                        },
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    repo.fullName,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    "${if (repo.private) "Private" else "Public"} · ${repo.defaultBranch}",
                                                    fontSize = 12.sp,
                                                    color = Color(0xFF8E8E93),
                                                )
                                            }
                                            Icon(Icons.Default.Download, "Clone", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ImportSourceTab.URL -> {
                    OutlinedTextField(
                        value = gitUrl,
                        onValueChange = { gitUrl = it },
                        singleLine = true,
                        placeholder = { Text("https://github.com/owner/repo.git") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    IosPrimaryPill(
                        label = "Clone Repository",
                        modifier = Modifier.fillMaxWidth(),
                        height = 52.dp,
                        enabled = gitUrl.isNotBlank() && !state.gitCloneRunning,
                        onClick = {
                            onCloneUrl(gitUrl.trim())
                            onDismiss()
                        },
                    )
                }

                ImportSourceTab.ZIP -> {
                    DepthCard(cornerRadius = 20.dp, elevated = true, contentPadding = 18.dp) {
                        Text("Import Archive", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Unpacks directly into a shared workspace folder.",
                            fontSize = 13.sp,
                            color = Color(0xFF8E8E93),
                        )
                        Spacer(Modifier.height(16.dp))
                        IosPrimaryPill(
                            label = "Choose ZIP",
                            modifier = Modifier.fillMaxWidth(),
                            height = 52.dp,
                            enabled = !state.projectImporting,
                            onClick = { zipPicker.launch("*/*") },
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/**
 * Full-featured minimal Git control sheet for any Forge workspace:
 * Init, Status, Unified Diff preview, Pull, Commit & Push, Link Remote, and Export ZIP.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForgeGitSheet(
    project: Project,
    onToast: (String) -> Unit,
    onGitChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf<ForgeGitStatus?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var commitMsg by rememberSaveable(project.id) { mutableStateOf("") }
    var remoteUrl by rememberSaveable(project.id) { mutableStateOf("") }
    var outputLog by remember { mutableStateOf<String?>(null) }
    var openDiff by remember { mutableStateOf<ForgeGitDiff?>(null) }
    var diffLoading by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val res = ForgeProjectGit.exportProjectZip(context, project, uri)
                busy = false
                res.onSuccess { n ->
                    val msg = "Exported $n files"
                    outputLog = msg
                    onToast(msg)
                }.onFailure { err ->
                    val msg = err.message ?: "Export failed"
                    outputLog = msg
                    onToast(msg)
                }
            }
        }
    }

    fun refreshStatus() {
        loading = true
        scope.launch {
            val res = ForgeProjectGit.status(context, project)
            res.onSuccess { status = it }.onFailure { outputLog = it.message ?: "Status failed" }
            loading = false
        }
    }

    LaunchedEffect(project.id) { refreshStatus() }

    if (openDiff != null || diffLoading) {
        Dialog(
            onDismissRequest = { if (!diffLoading) openDiff = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { openDiff = null; diffLoading = false }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close", tint = Color.White)
                    }
                    Text(
                        openDiff?.path ?: "Loading diff…",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (diffLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Color.White, trackColor = Color(0xFF262629))
                } else {
                    val diff = openDiff!!
                    val scroll = rememberScrollState()
                    val hScroll = rememberScrollState()
                    SelectionContainer {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF0A0A0C))
                                .verticalScroll(scroll)
                                .horizontalScroll(hScroll)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (diff.staged.isBlank() && diff.working.isBlank()) {
                                Text("No text diff", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color(0xFF8E8E93))
                            }
                            if (diff.staged.isNotBlank()) {
                                Text("STAGED", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8E8E93))
                                diff.staged.lines().forEach { DiffMonoLine(it) }
                                Spacer(Modifier.height(12.dp))
                            }
                            if (diff.working.isNotBlank()) {
                                Text("CHANGES", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8E8E93))
                                diff.working.lines().forEach { DiffMonoLine(it) }
                            }
                            if (diff.truncated) {
                                Text("…truncated", fontSize = 11.sp, color = Color(0xFF8E8E93))
                            }
                        }
                    }
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141416),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        status?.branch?.let { "Git · $it" } ?: "Git",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val sub = status?.shortRemote ?: project.slug
                    Text(sub, fontSize = 13.sp, color = Color(0xFF8E8E93), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { refreshStatus() }, enabled = !loading && !busy) {
                    Icon(Icons.Default.Refresh, "Refresh", tint = Color.White)
                }
            }

            if (loading || busy) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                    color = Color.White,
                    trackColor = Color(0xFF262629),
                )
            }

            val st = status
            when {
                st == null && loading -> Unit

                st != null && !st.isRepo -> {
                    DepthCard(cornerRadius = 20.dp, elevated = true, contentPadding = 16.dp) {
                        Text("Not a Git repo yet", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        IosPrimaryPill(
                            label = "Init Git",
                            modifier = Modifier.fillMaxWidth(),
                            height = 50.dp,
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = ForgeProjectGit.initRepo(context, project)
                                    busy = false
                                    res.onSuccess {
                                        outputLog = it
                                        onGitChanged()
                                        refreshStatus()
                                    }.onFailure { outputLog = it.message ?: "Init failed" }
                                }
                            },
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = remoteUrl,
                            onValueChange = { remoteUrl = it },
                            singleLine = true,
                            placeholder = { Text("https://github.com/owner/repo.git") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        IosSecondaryPill(
                            label = "Link & Push",
                            modifier = Modifier.fillMaxWidth(),
                            height = 48.dp,
                            enabled = !busy && remoteUrl.isNotBlank(),
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = ForgeProjectGit.setRemoteAndPush(context, project, remoteUrl, commitMsg)
                                    busy = false
                                    res.onSuccess {
                                        outputLog = it
                                        onToast("Pushed")
                                        onGitChanged()
                                        refreshStatus()
                                    }.onFailure { outputLog = it.message ?: "Link failed" }
                                }
                            },
                        )
                    }
                }

                st != null && st.isRepo -> {
                    if (st.remoteUrl == null) {
                        OutlinedTextField(
                            value = remoteUrl,
                            onValueChange = { remoteUrl = it },
                            singleLine = true,
                            placeholder = { Text("Origin URL (https://...)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        )
                    }

                    OutlinedTextField(
                        value = commitMsg,
                        onValueChange = { commitMsg = it },
                        singleLine = true,
                        placeholder = { Text("Commit message") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IosPrimaryPill(
                            label = if (st.remoteUrl == null && remoteUrl.isNotBlank()) "Link & Push" else "Commit & Push",
                            modifier = Modifier.weight(1f),
                            height = 50.dp,
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = if (st.remoteUrl == null && remoteUrl.isNotBlank()) {
                                        ForgeProjectGit.setRemoteAndPush(context, project, remoteUrl, commitMsg)
                                    } else {
                                        ForgeProjectGit.commitAndPush(context, project, commitMsg)
                                    }
                                    busy = false
                                    res.onSuccess {
                                        commitMsg = ""
                                        outputLog = it
                                        onToast("Pushed")
                                        onGitChanged()
                                        refreshStatus()
                                    }.onFailure {
                                        outputLog = it.message ?: "Push failed"
                                        onToast("Push failed")
                                    }
                                }
                            },
                        )
                        IosSecondaryPill(
                            label = "Pull",
                            height = 50.dp,
                            enabled = !busy && st.remoteUrl != null,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = ForgeProjectGit.pull(context, project)
                                    busy = false
                                    res.onSuccess {
                                        outputLog = it
                                        onToast("Pulled")
                                        onGitChanged()
                                        refreshStatus()
                                    }.onFailure {
                                        outputLog = it.message ?: "Pull failed"
                                        onToast("Pull failed")
                                    }
                                }
                            },
                        )
                    }

                    // Changed files list
                    if (st.entries.isNotEmpty()) {
                        Text(
                            "${st.entries.size} changed",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF8E8E93),
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(st.entries, key = { "${it.index}${it.workTree}:${it.path}" }) { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF1C1C1E))
                                        .clickable(enabled = !busy) {
                                            diffLoading = true
                                            scope.launch {
                                                val diffRes = ForgeProjectGit.diff(context, project, entry)
                                                diffLoading = false
                                                diffRes.onSuccess { openDiff = it }
                                                    .onFailure { onToast(it.message ?: "Diff failed") }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Default.Code, null, tint = Color(0xFF8E8E93), modifier = Modifier.size(15.dp))
                                        Text(
                                            entry.path,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color.White)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Text(entry.badge, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                    }
                                }
                            }
                        }
                    } else if (st.rawError == null) {
                        Text("Working tree clean", fontSize = 13.5.sp, color = Color(0xFF8E8E93))
                    } else {
                        Text(st.rawError, fontSize = 12.sp, color = Color(0xFFD1D1D6))
                    }
                }
            }

            if (!outputLog.isNullOrBlank()) {
                SelectionContainer {
                    Text(
                        outputLog.orEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 120.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0A0A0C))
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Color(0xFFD1D1D6),
                    )
                }
            }

            IosSecondaryPill(
                label = "Export ZIP",
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
                enabled = !busy,
                leading = { Icon(Icons.Default.Download, null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                onClick = { exportLauncher.launch("${project.slug.ifBlank { "project" }}.zip") },
            )
            Spacer(Modifier.height(18.dp))
        }
    }
}

/** Minimal iOS sheet listing all chats inside the shared workspace folder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ForgeProjectChatsSheet(
    projectName: String,
    chats: List<ProjectChat>,
    activeChatId: String?,
    enabled: Boolean,
    onCreate: () -> Unit,
    onSwitch: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141416),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Chats", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(projectName, fontSize = 13.sp, color = Color(0xFF8E8E93), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IosPrimaryPill(
                    label = "New",
                    height = 40.dp,
                    enabled = enabled,
                    leading = { Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(17.dp)) },
                    onClick = {
                        onCreate()
                        onDismiss()
                    },
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(chats, key = { it.id }) { chat ->
                    val selected = chat.id == activeChatId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) Color.White else Color(0xFF1C1C1E))
                            .iosSpringClick(enabled = enabled) {
                                onSwitch(chat.id)
                                onDismiss()
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            chat.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.Black else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            Icon(Icons.Default.Check, "Active", tint = Color.Black, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffMonoLine(line: String) {
    val bg = when {
        line.startsWith("+++") || line.startsWith("---") || line.startsWith("@@") -> Color.Transparent
        line.startsWith("+") -> Color(0x22FFFFFF)
        line.startsWith("-") -> Color(0x188E8E93)
        else -> Color.Transparent
    }
    val fg = when {
        line.startsWith("+++") || line.startsWith("---") || line.startsWith("@@") -> Color(0xFF8E8E93)
        line.startsWith("+") -> Color.White
        line.startsWith("-") -> Color(0xFFB0B0B8)
        else -> Color(0xFF6E6E73)
    }
    Text(
        line,
        modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 4.dp),
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        color = fg,
    )
}

@Composable
private fun SheetSegment(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .iosSpringClick(pressedScale = 0.98f, onClick = onClick)
            .clip(CircleShape)
            .background(if (selected) Color.White else Color.Transparent)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color.Black else Color(0xFF8E8E93),
            maxLines = 1,
        )
    }
}
