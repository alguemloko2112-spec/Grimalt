package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.rules.RuleModuleFlag
import com.example.ui.GrimorioUiState
import com.example.ui.components.EmptyChronicledState
import com.example.ui.components.GrimorioCard
import com.example.ui.components.GrimorioSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatWorldTimePtBr
import com.example.ui.theme.ArcaneEmerald
import com.example.ui.theme.BurnishedGold

@Composable
fun CampanhasScreen(
    state: GrimorioUiState,
    onSelectCampaign: (String) -> Unit,
    onOpenSessionZero: () -> Unit,
    onImportRulesetClick: () -> Unit,
    onActivateRuleset: (String) -> Unit,
    onToggleRuleModule: (RuleModuleFlag) -> Unit,
    onExportCampaignJson: () -> Unit,
    onExportCampaignMarkdown: () -> Unit,
    onImportBackupJsonClick: () -> Unit,
    onCloseSessionAndBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                GrimorioSectionHeader(
                    title = "Campanhas & Backups",
                    subtitle = "Backups v1 e v2 compatíveis • Exportação em JSON ou Markdown",
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onOpenSessionZero,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("new_campaign_session_zero_btn"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Nova Campanha")
                    }
                    OutlinedButton(
                        onClick = onImportBackupJsonClick,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("import_backup_btn"),
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Importar Backup")
                    }
                }
            }

            if (state.campaigns.isEmpty()) {
                item {
                    EmptyChronicledState(
                        icon = { Icon(Icons.Filled.Book, contentDescription = null, tint = BurnishedGold) },
                        title = "Nenhuma Campanha Criada",
                        tip = "Inicie uma nova campanha via Sessão Zero ou importe um backup JSON.",
                    )
                }
            } else {
                items(state.campaigns, key = { it.id }) { camp ->
                    val isActive = camp.id == state.activeCampaign?.id
                    GrimorioCard(
                        highlighted = isActive,
                        containerColor = if (isActive) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(camp.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "${camp.genreTone} • ${camp.currentLocationName} • ${formatWorldTimePtBr(camp.worldTimeMinutes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isActive) {
                                StatusPill(text = "Ativa", contentColor = ArcaneEmerald)
                            } else {
                                OutlinedButton(onClick = { onSelectCampaign(camp.id) }) { Text("Abrir") }
                            }
                        }
                    }
                }
            }

            if (state.activeCampaign != null) {
                item {
                    GrimorioCard {
                        Text(
                            text = "Exportação & Encerramento de Sessão",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onExportCampaignJson,
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Exportar JSON")
                            }
                            OutlinedButton(
                                onClick = onExportCampaignMarkdown,
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                            ) {
                                Text("Exportar .MD")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onCloseSessionAndBackup,
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Encerrar Sessão & Gerar Backup Local")
                        }
                    }
                }

                item {
                    GrimorioCard {
                        Text(
                            text = "Pacotes de Regras & Módulos da Campanha",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(6.dp))
                        state.rulesetPacks.forEach { pack ->
                            val selected = pack.id == state.activeCampaign.rulesetPackId
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pack.name, style = MaterialTheme.typography.titleSmall)
                                    Text("v${pack.version}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (selected) {
                                    StatusPill(text = "Em uso", contentColor = ArcaneEmerald)
                                } else {
                                    OutlinedButton(onClick = { onActivateRuleset(pack.id) }) { Text("Usar") }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = onImportRulesetClick, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.import_ruleset_cta))
                        }
                        Spacer(Modifier.height(8.dp))
                        RuleModuleFlag.entries.forEach { flag ->
                            val enabled = flag.id in state.enabledModules
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(flag.labelPtBr, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Switch(checked = enabled, onCheckedChange = { onToggleRuleModule(flag) })
                            }
                        }
                    }
                }
            }
        }
    }
}
