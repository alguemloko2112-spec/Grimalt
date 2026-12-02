package com.example.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.GrimorioUiState
import com.example.ui.MaisRoute
import com.example.ui.components.GrimorioCard
import com.example.ui.components.GrimorioSectionHeader
import com.example.ui.components.StatusPill

@Composable
fun MaisScreen(
    state: GrimorioUiState,
    onSelectRoute: (MaisRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = state.activeCampaign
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
                    title = "Mais do Grimório",
                    subtitle = active?.let { "Campanha ativa: ${it.title}" } ?: "Ferramentas, regras, tabelas e IA",
                )
            }

            item {
                MaisHubItemCard(
                    title = "Campanhas & Backups",
                    subtitle = "${state.campaigns.size} campanha(s) • Sessão Zero, exportação JSON/Markdown e restauração",
                    icon = Icons.Filled.CollectionsBookmark,
                    badge = if (active != null) "Ativa" else null,
                    testTag = "mais_route_campanhas",
                    onClick = { onSelectRoute(MaisRoute.CAMPANHAS) },
                )
            }

            item {
                MaisHubItemCard(
                    title = "Sistema & Regras",
                    subtitle = "${state.activeRuleset.name} • Tabela de CD, simulador de módulos e glossário",
                    icon = Icons.Filled.Gavel,
                    badge = "${state.enabledModules.size} módulos",
                    testTag = "mais_route_sistema",
                    onClick = { onSelectRoute(MaisRoute.SISTEMA) },
                )
            }

            item {
                MaisHubItemCard(
                    title = "Tabelas Aleatórias",
                    subtitle = "${state.randomTables.size} tabelas por bioma/cultura • Editar, importar CSV/JSON e gerar com IA",
                    icon = Icons.Filled.TableChart,
                    badge = null,
                    testTag = "mais_route_tabelas",
                    onClick = { onSelectRoute(MaisRoute.TABELAS) },
                )
            }

            item {
                MaisHubItemCard(
                    title = "Mestre & Tom",
                    subtitle = "Gênero, 6 eixos de tom, pilares, segurança, Regras da Casa e preview de prompt",
                    icon = Icons.Filled.AutoAwesome,
                    badge = active?.askLevel ?: "MODERADO",
                    testTag = "mais_route_mestre",
                    onClick = { onSelectRoute(MaisRoute.MESTRE) },
                )
            }

            item {
                MaisHubItemCard(
                    title = "Guia de Uso",
                    subtitle = "Comandos /regra, /rolar, /oraculo, dicas de custo e fluxo da mesa solo",
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    badge = null,
                    testTag = "mais_route_guia",
                    onClick = { onSelectRoute(MaisRoute.GUIA) },
                )
            }

            item {
                val activeKeys = state.providerKeys.count { it.isEnabled }
                MaisHubItemCard(
                    title = "Configurações & Chaves de IA",
                    subtitle = "$activeKeys provedor(es) ativo(s) • Rolagem automática, tema e registro de chamadas",
                    icon = Icons.Filled.Settings,
                    badge = if (activeKeys == 0) "Sem chave" else "$activeKeys ativo(s)",
                    testTag = "mais_route_config",
                    onClick = { onSelectRoute(MaisRoute.CONFIG) },
                )
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun MaisHubItemCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badge: String?,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        GrimorioCard(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!badge.isNullOrBlank()) {
                            StatusPill(
                                text = badge,
                                contentColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Abrir $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
