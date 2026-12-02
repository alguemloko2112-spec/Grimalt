package com.example.di

import android.content.Context
import com.example.data.backup.CampaignBackupManager
import com.example.data.db.GrimorioDatabase
import com.example.data.prefs.AppPreferencesDataStore
import com.example.data.repository.CampaignRepository
import com.example.data.repository.ProviderKeyRepository
import com.example.data.security.AndroidKeystoreVault
import com.example.data.security.SecretVault
import com.example.domain.context.ContextBuilder
import com.example.domain.context.TokenEstimator
import com.example.domain.dice.DiceEngine
import com.example.domain.facts.FactInvariantChecker
import com.example.domain.llm.LlmTransport
import com.example.domain.llm.OkHttpLlmTransport
import com.example.domain.llm.ProviderPayloadCodec
import com.example.domain.llm.ProviderRouter
import com.example.domain.orchestrator.CoherenceAuditor
import com.example.domain.orchestrator.DeltaApplier
import com.example.domain.orchestrator.IntervalSimulator
import com.example.domain.orchestrator.MaintenanceCoordinator
import com.example.domain.orchestrator.SessionZeroManager
import com.example.domain.orchestrator.TurnOrchestrator
import com.example.domain.prompts.MasterPromptComposer
import com.example.domain.protocol.ProtocolValidator
import com.example.domain.random.RandomTableService
import com.example.domain.random.RandomTablesAndOracle
import com.example.domain.rules.RulesExplainer
import com.example.domain.rules.RulesetLoader
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val moshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }

    val database: GrimorioDatabase by lazy {
        GrimorioDatabase.create(appContext)
    }

    val preferencesDataStore: AppPreferencesDataStore by lazy {
        AppPreferencesDataStore(appContext)
    }

    val secretVault: SecretVault by lazy {
        AndroidKeystoreVault()
    }

    val diceEngine: DiceEngine by lazy { DiceEngine() }

    val rulesetLoader: RulesetLoader by lazy { RulesetLoader(moshi) }

    val rulesExplainer: RulesExplainer by lazy { RulesExplainer() }

    val randomTablesAndOracle: RandomTablesAndOracle by lazy { RandomTablesAndOracle(diceEngine) }

    val tokenEstimator: TokenEstimator by lazy { TokenEstimator() }

    val masterPromptComposer: MasterPromptComposer by lazy { MasterPromptComposer(tokenEstimator) }

    val contextBuilder: ContextBuilder by lazy { ContextBuilder(tokenEstimator, masterPromptComposer) }

    val protocolValidator: ProtocolValidator by lazy { ProtocolValidator(moshi) }

    val factInvariantChecker: FactInvariantChecker by lazy { FactInvariantChecker() }

    val campaignRepository: CampaignRepository by lazy {
        CampaignRepository(database, moshi)
    }

    val providerKeyRepository: ProviderKeyRepository by lazy {
        ProviderKeyRepository(database.providerDao(), secretVault)
    }

    val payloadCodec: ProviderPayloadCodec by lazy {
        ProviderPayloadCodec(moshi)
    }

    val llmTransport: LlmTransport by lazy {
        OkHttpLlmTransport()
    }

    val providerRouter: ProviderRouter by lazy {
        ProviderRouter(
            keyStore = providerKeyRepository,
            transport = llmTransport,
            payloadCodec = payloadCodec,
            tokenEstimator = tokenEstimator,
        )
    }

    val randomTableService: RandomTableService by lazy {
        RandomTableService(
            worldDao = database.worldDao(),
            oracleAndTables = randomTablesAndOracle,
            providerRouter = providerRouter,
            moshi = moshi,
        )
    }

    val deltaApplier: DeltaApplier by lazy {
        DeltaApplier(factInvariantChecker, moshi)
    }

    val coherenceAuditor: CoherenceAuditor by lazy {
        CoherenceAuditor(database, providerRouter, moshi)
    }

    val campaignBackupManager: CampaignBackupManager by lazy {
        CampaignBackupManager(appContext, database, moshi)
    }

    val maintenanceCoordinator: MaintenanceCoordinator by lazy {
        MaintenanceCoordinator(database, providerRouter, tokenEstimator, moshi, coherenceAuditor)
    }

    val turnOrchestrator: TurnOrchestrator by lazy {
        TurnOrchestrator(
            db = database,
            campaignRepository = campaignRepository,
            preferencesDataStore = preferencesDataStore,
            providerRouter = providerRouter,
            contextBuilder = contextBuilder,
            protocolValidator = protocolValidator,
            factInvariantChecker = factInvariantChecker,
            rulesetLoader = rulesetLoader,
            diceEngine = diceEngine,
            moshi = moshi,
            maintenanceCoordinator = maintenanceCoordinator,
        )
    }

    val intervalSimulator: IntervalSimulator by lazy {
        IntervalSimulator(
            db = database,
            campaignRepository = campaignRepository,
            providerRouter = providerRouter,
            rulesetLoader = rulesetLoader,
            diceEngine = diceEngine,
            randomTables = randomTablesAndOracle,
            deltaApplier = deltaApplier,
            randomTableService = randomTableService,
        )
    }

    val sessionZeroManager: SessionZeroManager by lazy {
        SessionZeroManager(
            db = database,
            campaignRepository = campaignRepository,
            providerRouter = providerRouter,
            moshi = moshi,
        )
    }
}
