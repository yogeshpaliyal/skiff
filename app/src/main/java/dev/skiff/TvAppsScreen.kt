package dev.skiff

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Settings → TV apps (USB debugging): every app on the TV, searchable, the TV's own apps hidden unless asked for. Tap
 * one to open it on the TV, stop it, clear its data or uninstall it (those two asked first). System apps can't be
 * uninstalled from here: removing the wrong one can break the TV.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TvAppsScreen(host: String, tvLabel: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { Telemetry.screen(context, "tv_apps") }

    var apps by remember { mutableStateOf<List<TvLink.TvApp>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(host, reload) {
        loadError = null
        try {
            apps = TvLink.installedApps(context, host)
            Telemetry.event(context, "tv_apps_list", "ok" to true)
        } catch (e: Exception) {
            loadError = context.getString(R.string.couldnt_reach_adb, tvLabel, e.message ?: e.javaClass.simpleName)
            Telemetry.event(context, "tv_apps_list", "ok" to false)
            Telemetry.error(context, "tv_apps_list", e)
        }
    }

    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<TvLink.TvApp?>(null) }
    var confirm by remember { mutableStateOf<Pair<TvLink.TvApp, TvLink.AppAction>?>(null) }
    var busy by remember { mutableStateOf<TvLink.AppAction?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }    // shown in the sheet, over which a snackbar can't be seen

    fun act(app: TvLink.TvApp, action: TvLink.AppAction) {
        if (busy != null) return
        busy = action
        actionError = null
        scope.launch {
            val log = context.getString(actionLog(action), app.name)
            try {
                TvLink.appAction(context, host, app, action)
                ActivityLog.add(context, log, "USB debugging")
                Telemetry.event(context, "tv_app_action", "action" to action.name.lowercase(), "system" to app.system, "ok" to true)
                if (action == TvLink.AppAction.UNINSTALL) apps = apps?.filter { it.pkg != app.pkg }
                picked = null
                val done = context.getString(actionDone(action), app.name, tvLabel)
                launch { snackbar.showSnackbar(done) }    // not awaited: the next action needn't wait for it to go
            } catch (e: Exception) {
                ActivityLog.add(context, log, "USB debugging", ok = false)
                Telemetry.event(context, "tv_app_action", "action" to action.name.lowercase(), "system" to app.system, "ok" to false)
                Telemetry.error(context, "tv_app_action", e)
                actionError = context.getString(R.string.app_action_failed, app.name, e.message ?: e.javaClass.simpleName)
            } finally {
                busy = null
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tv_apps), fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back_to_settings)) } },
                actions = {
                    IconButton(onClick = { apps = null; reload++ }, enabled = apps != null || loadError != null) {
                        Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_apps)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Clear, stringResource(R.string.clear)) } },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = showSystem, onClick = { showSystem = !showSystem }, label = { Text(stringResource(R.string.show_system_apps)) })
            }

            val all = apps
            when {
                loadError != null -> Message(loadError!!, error = true)
                all == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                else -> {
                    val q = query.trim().lowercase()
                    val shown = all.filter { (showSystem || !it.system) && (q.isEmpty() || q in it.name.lowercase() || q in it.pkg.lowercase()) }
                    if (shown.isEmpty()) {
                        Message(stringResource(if (q.isEmpty()) R.string.no_tv_apps else R.string.no_tv_apps_match))
                    } else {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        ) {
                            items(shown, key = { it.pkg }) { app -> AppRow(app) { actionError = null; picked = app } }
                        }
                    }
                }
            }
        }
    }

    picked?.let { app ->
        ModalBottomSheet(onDismissRequest = { if (busy == null) picked = null }) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(app.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (app.named) Text(app.pkg, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                appTags(app).takeIf { it.isNotEmpty() }?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { act(app, TvLink.AppAction.OPEN) }, enabled = busy == null && !app.disabled) { Text(stringResource(R.string.app_open)) }
                    OutlinedButton(onClick = { act(app, TvLink.AppAction.FORCE_STOP) }, enabled = busy == null) { Text(stringResource(R.string.app_force_stop)) }
                    OutlinedButton(onClick = { confirm = app to TvLink.AppAction.CLEAR_DATA }, enabled = busy == null) { Text(stringResource(R.string.app_clear_data)) }
                    if (!app.system) {
                        Button(
                            onClick = { confirm = app to TvLink.AppAction.UNINSTALL },
                            enabled = busy == null,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                        ) { Text(stringResource(R.string.app_uninstall)) }
                    }
                }
                if (busy != null) LoadingIndicator(Modifier.size(32.dp))
                actionError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                if (app.system) {
                    Text(stringResource(R.string.system_app_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    confirm?.let { (app, action) ->
        val uninstall = action == TvLink.AppAction.UNINSTALL
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(if (uninstall) R.string.confirm_uninstall else R.string.confirm_clear_data, app.name)) },
            text = {
                Text(
                    if (uninstall) stringResource(R.string.confirm_uninstall_body, tvLabel)
                    else stringResource(R.string.confirm_clear_data_body) + if (app.system) "\n\n" + stringResource(R.string.confirm_clear_system) else "",
                )
            },
            confirmButton = {
                TextButton(onClick = { confirm = null; act(app, action) }) {
                    Text(stringResource(if (uninstall) R.string.app_uninstall else R.string.app_clear_data), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun AppRow(app: TvLink.TvApp, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(app.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val sub = listOfNotNull(app.pkg.takeIf { app.named }, appTags(app).ifEmpty { null }).joinToString(" · ")
        if (sub.isNotEmpty()) {
            Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "System · Disabled · No icon", as it applies. */
@Composable
private fun appTags(app: TvLink.TvApp): String = listOfNotNull(
    if (app.system) stringResource(R.string.tag_system) else null,
    if (app.disabled) stringResource(R.string.tag_disabled) else null,
    if (app.launcher == null) stringResource(R.string.tag_no_icon) else null,
).joinToString(" · ")

@Composable
private fun Message(text: String, error: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun actionLog(action: TvLink.AppAction) = when (action) {
    TvLink.AppAction.OPEN -> R.string.log_app_open
    TvLink.AppAction.FORCE_STOP -> R.string.log_app_force_stop
    TvLink.AppAction.CLEAR_DATA -> R.string.log_app_clear_data
    TvLink.AppAction.UNINSTALL -> R.string.log_app_uninstall
}

private fun actionDone(action: TvLink.AppAction) = when (action) {
    TvLink.AppAction.OPEN -> R.string.app_opened
    TvLink.AppAction.FORCE_STOP -> R.string.app_stopped
    TvLink.AppAction.CLEAR_DATA -> R.string.app_data_cleared
    TvLink.AppAction.UNINSTALL -> R.string.app_uninstalled
}
