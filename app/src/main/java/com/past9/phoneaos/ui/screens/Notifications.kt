package com.past9.phoneaos.ui.screens

import com.past9.phoneaos.ui.relativeTimeL
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.past9.phoneaos.data.AutoReplyRule
import com.past9.phoneaos.data.AutoReplyRules
import com.past9.phoneaos.data.AccessibilityReplyRule
import com.past9.phoneaos.data.NotificationRow
import com.past9.phoneaos.ui.AppCard
import com.past9.phoneaos.ui.SectionHeader
import com.past9.phoneaos.ui.SubScreen
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.past9.phoneaos.R
import java.util.UUID

data class PhoneApp(val pkg: String, val label: String, val icon: ImageBitmap?)

data class NotificationsActions(
    val onBack: () -> Unit = {},
    val onToggle: (String, Boolean) -> Unit = { _, _ -> },
    val onGrantAccess: () -> Unit = {},
    val onAutoReplyEnabled: (Boolean) -> Unit = {},
    val onAutoReplyRules: (List<AutoReplyRule>) -> Unit = {},
    val onAccessibilityAutoReplyEnabled: (Boolean) -> Unit = {},
    val onAccessibilityReplyRules: (List<AccessibilityReplyRule>) -> Unit = {},
    val onOpenAccessibilitySettings: () -> Unit = {},
)

/** Which apps the agent may read notifications from, and what it has seen. */
@Composable
fun NotificationsScreen(
    access: Boolean,
    apps: List<PhoneApp>,
    allowed: Set<String>,
    recent: List<NotificationRow>,
    actions: NotificationsActions,
    autoReplyEnabled: Boolean = false,
    autoReplyRules: List<AutoReplyRule> = emptyList(),
    accessibilityEnabled: Boolean = false,
    accessibilityAutoReplyEnabled: Boolean = false,
    accessibilityReplyRules: List<AccessibilityReplyRule> = emptyList(),
) {
    var query by remember { mutableStateOf("") }
    var addRule by remember { mutableStateOf(false) }
    var addAccessibilityRule by remember { mutableStateOf(false) }
    val replyApps = apps.filter { AutoReplyRules.isSupportedPackage(it.pkg) }
    val allowedReplyApps = replyApps.filter { it.pkg in allowed }
    val screenReplyApps = replyApps.filter { it.pkg == "com.whatsapp" || it.pkg == "com.whatsapp.w4b" }
    SubScreen(stringResource(R.string.notif_title), pluralStringResource(R.plurals.notif_sub, allowed.size, allowed.size), actions.onBack) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(start = com.past9.phoneaos.ui.sidePad(16.dp), end = com.past9.phoneaos.ui.sidePad(16.dp), bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(stringResource(R.string.notif_intro),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp))
            }
            if (!access) item {
                AppCard(container = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text(stringResource(R.string.notif_access_off), style = com.past9.phoneaos.ui.theme.Eyebrow, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.notif_access_body), color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = actions.onGrantAccess, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.notif_open_settings)) }
                }
            }
            item {
                SectionHeader(stringResource(R.string.autoreply_title), stringResource(R.string.autoreply_sub), Modifier.padding(start = 4.dp, top = 8.dp))
            }
            item {
                AppCard(container = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.autoreply_master), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.autoreply_master_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoReplyEnabled, onCheckedChange = actions.onAutoReplyEnabled, enabled = access && allowedReplyApps.isNotEmpty() && autoReplyRules.any { it.enabled && it.packageName in allowed })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.autoreply_limits), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    if (autoReplyRules.isEmpty()) {
                        Text(stringResource(R.string.autoreply_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        autoReplyRules.forEach { rule ->
                            val app = apps.firstOrNull { it.pkg == rule.packageName }
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(app?.label ?: rule.packageName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        stringResource(if (rule.keyword.isBlank()) R.string.autoreply_any_message else R.string.autoreply_keyword, rule.keyword),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(rule.reply, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Switch(checked = rule.enabled, onCheckedChange = { enabled ->
                                    actions.onAutoReplyRules(autoReplyRules.map { if (it.id == rule.id) it.copy(enabled = enabled) else it })
                                }, enabled = rule.packageName in allowed && AutoReplyRules.isSupportedPackage(rule.packageName))
                                IconButton(onClick = { actions.onAutoReplyRules(autoReplyRules.filterNot { it.id == rule.id }) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.autoreply_delete))
                                }
                            }
                        }
                    }
                    val canAdd = access && allowedReplyApps.isNotEmpty() && autoReplyRules.size < 100
                    OutlinedButton(onClick = { addRule = true }, enabled = canAdd, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.autoreply_add_rule))
                    }
                    if (allowed.isEmpty()) Text(stringResource(R.string.autoreply_pick_apps_first), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { SectionHeader(stringResource(R.string.screenreply_title), stringResource(R.string.screenreply_sub), Modifier.padding(start = 4.dp, top = 8.dp)) }
            item {
                AppCard(container = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.screenreply_master), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.screenreply_master_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = accessibilityAutoReplyEnabled, onCheckedChange = actions.onAccessibilityAutoReplyEnabled,
                            enabled = accessibilityEnabled && accessibilityReplyRules.any { it.enabled })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.screenreply_limits), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!accessibilityEnabled) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = actions.onOpenAccessibilitySettings, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.screenreply_open_accessibility))
                        }
                    }
                    if (accessibilityReplyRules.isEmpty()) {
                        Text(stringResource(R.string.screenreply_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else accessibilityReplyRules.forEach { rule ->
                        val app = apps.firstOrNull { it.pkg == rule.packageName }
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(app?.label ?: rule.packageName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(stringResource(R.string.screenreply_keyword, rule.keyword), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(rule.reply, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Switch(checked = rule.enabled, onCheckedChange = { on -> actions.onAccessibilityReplyRules(accessibilityReplyRules.map { if (it.id == rule.id) it.copy(enabled = on) else it }) }, enabled = accessibilityEnabled)
                            IconButton(onClick = { actions.onAccessibilityReplyRules(accessibilityReplyRules.filterNot { it.id == rule.id }) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.autoreply_delete))
                            }
                        }
                    }
                    OutlinedButton(onClick = { addAccessibilityRule = true }, enabled = accessibilityEnabled && screenReplyApps.isNotEmpty() && accessibilityReplyRules.size < 50, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.screenreply_add_rule))
                    }
                }
            }
            if (recent.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.notif_lately), stringResource(R.string.notif_lately_sub), Modifier.padding(start = 4.dp, top = 6.dp)) }
                item {
                    AppCard(padding = PaddingValues(vertical = 6.dp)) {
                        recent.take(6).forEach { n ->
                            Column(Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                                Text("${n.app.uppercase()} · ${relativeTimeL(n.postedAt).uppercase()}", style = com.past9.phoneaos.ui.theme.Eyebrow, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(n.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(n.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.notif_apps), stringResource(R.string.notif_apps_sub), Modifier.padding(start = 4.dp, top = 6.dp)) }
            item {
                com.past9.phoneaos.ui.AppTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.notif_search)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge)
            }
            val shown = apps.filter { query.isBlank() || it.label.contains(query, true) }.sortedWith(compareBy({ it.pkg !in allowed }, { it.label.lowercase() }))
            items(shown, key = { it.pkg }) { a ->
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (a.icon != null) Image(a.icon, null, Modifier.size(36.dp).clip(MaterialTheme.shapes.small)) else Icon(Icons.Rounded.Apps, null, Modifier.size(36.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(a.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Switch(a.pkg in allowed, { actions.onToggle(a.pkg, it) })
                    }
                }
            }
        }
    }
    if (addRule) AutoReplyRuleDialog(allowedReplyApps, onDismiss = { addRule = false }) { pkg, keyword, reply ->
        val rule = AutoReplyRule(UUID.randomUUID().toString(), pkg, keyword, reply, enabled = false)
        actions.onAutoReplyRules((autoReplyRules + rule).take(100))
        addRule = false
    }
    if (addAccessibilityRule) AccessibilityReplyRuleDialog(screenReplyApps, onDismiss = { addAccessibilityRule = false }) { pkg, incomingId, inputId, sendId, keyword, reply ->
        val rule = AccessibilityReplyRule(UUID.randomUUID().toString(), pkg, incomingId, inputId, sendId, keyword, reply, enabled = false)
        actions.onAccessibilityReplyRules((accessibilityReplyRules + rule).take(50))
        addAccessibilityRule = false
    }
}

@Composable
private fun AccessibilityReplyRuleDialog(
    apps: List<PhoneApp>, onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String) -> Unit,
) {
    var selectedPackage by remember(apps) { mutableStateOf(apps.firstOrNull()?.pkg.orEmpty()) }
    var menu by remember { mutableStateOf(false) }
    var incomingId by remember { mutableStateOf("") }
    var inputId by remember { mutableStateOf("") }
    var sendId by remember { mutableStateOf("") }
    var keyword by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("") }
    val selected = apps.firstOrNull { it.pkg == selectedPackage }
    val valid = selectedPackage.isNotBlank() && incomingId.isNotBlank() && inputId.isNotBlank() && sendId.isNotBlank() &&
        setOf(incomingId.trim(), inputId.trim(), sendId.trim()).size == 3 && keyword.isNotBlank() && reply.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.screenreply_new_rule)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(stringResource(R.string.screenreply_rule_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) { Text(selected?.label ?: stringResource(R.string.autoreply_choose_app)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        apps.forEach { app -> DropdownMenuItem(text = { Text(app.label) }, onClick = { selectedPackage = app.pkg; menu = false }) }
                    }
                }
                OutlinedTextField(incomingId, { incomingId = it.take(255) }, label = { Text(stringResource(R.string.screenreply_incoming_id)) }, singleLine = true)
                OutlinedTextField(inputId, { inputId = it.take(255) }, label = { Text(stringResource(R.string.screenreply_input_id)) }, singleLine = true)
                OutlinedTextField(sendId, { sendId = it.take(255) }, label = { Text(stringResource(R.string.screenreply_send_id)) }, singleLine = true)
                OutlinedTextField(keyword, { keyword = it.take(160) }, label = { Text(stringResource(R.string.autoreply_keyword_label)) }, singleLine = true)
                OutlinedTextField(reply, { reply = it.take(500) }, label = { Text(stringResource(R.string.autoreply_reply_label)) }, minLines = 2, maxLines = 4, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(selectedPackage, incomingId.trim(), inputId.trim(), sendId.trim(), keyword.trim(), reply.trim()) }) { Text(stringResource(R.string.autoreply_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.autoreply_cancel)) } },
    )
}

@Composable
private fun AutoReplyRuleDialog(apps: List<PhoneApp>, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var selectedPackage by remember(apps) { mutableStateOf(apps.firstOrNull()?.pkg.orEmpty()) }
    var menu by remember { mutableStateOf(false) }
    var keyword by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("") }
    val selected = apps.firstOrNull { it.pkg == selectedPackage }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.autoreply_new_rule)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.autoreply_rule_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) { Text(selected?.label ?: stringResource(R.string.autoreply_choose_app)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        apps.forEach { app -> DropdownMenuItem(text = { Text(app.label) }, onClick = { selectedPackage = app.pkg; menu = false }) }
                    }
                }
                OutlinedTextField(value = keyword, onValueChange = { keyword = it.take(160) }, label = { Text(stringResource(R.string.autoreply_keyword_label)) }, supportingText = { Text(stringResource(R.string.autoreply_keyword_help)) }, singleLine = true)
                OutlinedTextField(value = reply, onValueChange = { reply = it.take(500) }, label = { Text(stringResource(R.string.autoreply_reply_label)) }, supportingText = { Text(stringResource(R.string.autoreply_reply_help)) }, minLines = 2, maxLines = 5, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            }
        },
        confirmButton = { TextButton(enabled = selectedPackage.isNotBlank() && reply.isNotBlank(), onClick = { onSave(selectedPackage, keyword.trim(), reply.trim()) }) { Text(stringResource(R.string.autoreply_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.autoreply_cancel)) } },
    )
}
