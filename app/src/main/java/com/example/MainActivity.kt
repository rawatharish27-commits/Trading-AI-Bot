package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.NodeInspectorSheet
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.viewmodel.TradingViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                AgentTradeDashboardApp()
            }
        }
    }
}

@Composable
private fun AgentTradeDashboardApp(viewModel: TradingViewModel = viewModel()) {
    var primaryTab by remember { mutableIntStateOf(0) }
    var researchSubTab by remember { mutableIntStateOf(0) }
    var validateSubTab by remember { mutableIntStateOf(0) }
    var executeSubTab by remember { mutableIntStateOf(0) }
    var connectSubTab by remember { mutableIntStateOf(0) }

    val inspectedNode by viewModel.inspectedNode.collectAsStateWithLifecycle()

    BackHandler(enabled = primaryTab != 0) {
        primaryTab = 0
    }

    val navItems = listOf(
        "Map" to Icons.Default.Hub,
        "Research" to Icons.Default.CandlestickChart,
        "Guards" to Icons.Default.Security,
        "Execute" to Icons.Default.Speed,
        "Angel/AI" to Icons.Default.VpnKey
    )

    val navigateToPhase: (Int) -> Unit = { phaseIndex ->
        when (phaseIndex) {
            0 -> { primaryTab = 3; executeSubTab = 1 }
            1, 2 -> { primaryTab = 1; researchSubTab = 0 }
            3, 4 -> { primaryTab = 1; researchSubTab = 1 }
            5 -> { primaryTab = 2; validateSubTab = 0 }
            6 -> { primaryTab = 2; validateSubTab = 1 }
            7 -> { primaryTab = 3; executeSubTab = 0 }
            else -> primaryTab = 0
        }
    }

    val openBrokerTab: () -> Unit = {
        primaryTab = 4
        connectSubTab = 0
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(TradingBackground)) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = TradingBackground,
            contentWindowInsets = WindowInsets.systemBars,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = TradingSurface, contentColor = TradingTextPrimary) {
                        navItems.forEachIndexed { index, (label, icon) ->
                            NavigationBarItem(
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, maxLines = 1, fontSize = 10.sp, fontFamily = JetBrainsMonoFont) },
                                selected = primaryTab == index,
                                onClick = { primaryTab = index },
                                modifier = Modifier.testTag("nav_tab_$index"),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = TradingBackground,
                                    selectedTextColor = TradingGreen,
                                    indicatorColor = TradingGreen,
                                    unselectedIconColor = TradingTextSecondary,
                                    unselectedTextColor = TradingTextSecondary
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(containerColor = TradingSurface, contentColor = TradingTextPrimary) {
                        Spacer(modifier = Modifier.height(12.dp))
                        navItems.forEachIndexed { index, (label, icon) ->
                            NavigationRailItem(
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, fontSize = 10.sp, fontFamily = JetBrainsMonoFont) },
                                selected = primaryTab == index,
                                onClick = { primaryTab = index },
                                modifier = Modifier.testTag("nav_rail_$index"),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = TradingBackground,
                                    selectedTextColor = TradingGreen,
                                    indicatorColor = TradingGreen,
                                    unselectedIconColor = TradingTextSecondary,
                                    unselectedTextColor = TradingTextSecondary
                                )
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (primaryTab) {
                        0 -> OverviewScreen(
                            viewModel = viewModel,
                            onNavigateToPhase = navigateToPhase,
                            onOpenBrokerTab = openBrokerTab
                        )
                        1 -> {
                            HubSubTabBar(
                                leftTitle = "02 Data & Research",
                                rightTitle = "03 Strategy & Backtest",
                                selected = researchSubTab,
                                onSelect = { researchSubTab = it }
                            )
                            if (researchSubTab == 0) ResearchScreen(viewModel) else StrategyScreen(viewModel)
                        }
                        2 -> {
                            HubSubTabBar(
                                leftTitle = "04 Validation Funnel",
                                rightTitle = "05 12 Hard Limits",
                                selected = validateSubTab,
                                onSelect = { validateSubTab = it }
                            )
                            if (validateSubTab == 0) ValidationScreen(viewModel) else RiskScreen(viewModel)
                        }
                        3 -> {
                            HubSubTabBar(
                                leftTitle = "06 Paper / Live Lane",
                                rightTitle = "07 Watchdog Radar",
                                selected = executeSubTab,
                                onSelect = { executeSubTab = it }
                            )
                            if (executeSubTab == 0) PaperScreen(viewModel) else WatchdogScreen(viewModel)
                        }
                        4 -> {
                            HubSubTabBar(
                                leftTitle = "Angel One / NSE API",
                                rightTitle = "Gemini AI Strategist",
                                selected = connectSubTab,
                                onSelect = { connectSubTab = it }
                            )
                            if (connectSubTab == 0) BrokerConnectScreen(viewModel) else AiAssistantScreen(viewModel)
                        }
                    }
                }
            }
        }

        // Global Interactive Node Inspector Sheet when any node across any screen is tapped
        val node = inspectedNode
        if (node != null) {
            NodeInspectorSheet(
                inspection = node,
                onDismiss = { viewModel.dismissInspector() },
                onRunCycle = { viewModel.forceRunCycle() },
                onOpenPhase = navigateToPhase
            )
        }
    }
}

@Composable
private fun HubSubTabBar(
    leftTitle: String,
    rightTitle: String,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(TradingSurface)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(leftTitle, rightTitle).forEachIndexed { idx, title ->
            val isSelected = selected == idx
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelect(idx) }
                    .testTag("subtab_$idx"),
                shape = RoundedCornerShape(8.dp),
                color = if (isSelected) TradingGreenDim else TradingBackground,
                border = BorderStroke(1.dp, if (isSelected) TradingGreen else TradingCardBorder)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)) {
                    Text(
                        text = title,
                        color = if (isSelected) TradingGreen else TradingTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JetBrainsMonoFont,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
