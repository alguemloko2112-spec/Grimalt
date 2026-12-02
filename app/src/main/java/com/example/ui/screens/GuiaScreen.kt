package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.components.GrimorioCard
import com.example.ui.components.GrimorioSectionHeader

@Composable
fun GuiaContent(modifier: Modifier = Modifier) {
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
                    title = "Guia Rápido do Grimório IA",
                    subtitle = "Tudo é local, transparente e editável em tempo real",
                )
            }

            item {
                GuideBlock(
                    title = "1. Cinco Abas Principais",
                    body = "• Mesa: sua cena atual, ações livres, oráculo rápido e acesso à bolsa ('O que carrego').\n" +
                        "• Ficha: PV, Estresse, atributos e perícias clicáveis para rolar, mais histórico explicável de rolagens.\n" +
                        "• Mochila: moedas PO/PP/PC, containers (Mochila, Cinto, Montaria, Baú), dividir pilhas, vender e busca FTS.\n" +
                        "• Mundo: Diário PLAYER_KNOWN, NPCs/Locais fixáveis, Relógios, Notas e aba Decisões.\n" +
                        "• Mais: hub para Campanhas, Sistema & Regras, Tabelas Aleatórias, Mestre & Tom e Configurações.",
                )
            }

            item {
                GuideBlock(
                    title = "2. Comandos de Barra na Mesa (0 tokens para /regra)",
                    body = "• /regra <termo> — consulta instantânea das fórmulas do sistema e Regras da Casa sem chamar a IA.\n" +
                        "• /rolar 1d20+3 — abre a bandeja e rola imediatamente em SecureRandom.\n" +
                        "• /oraculo <pergunta> — consulta o Oráculo Sim/Não de 1d100.",
                )
            }

            item {
                GuideBlock(
                    title = "3. Tabelas Aleatórias & Transparência",
                    body = "Em Mais -> Tabelas Aleatórias você personaliza qualquer tabela por cultura ou bioma, controla o modo anti-repetição (Últimos N, Esgotar tudo ou Desligada), importa/exporta CSV e JSON e gera novas entradas com revisão.\n\n" +
                        "Em Mais -> Sistema & Regras você acompanha a tabela CD 5–30, testa rolagens no laboratório e simula o impacto de cada módulo antes de alterná-lo.",
                )
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun GuideBlock(title: String, body: String) {
    GrimorioCard {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
