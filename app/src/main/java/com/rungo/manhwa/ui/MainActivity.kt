package com.rungo.manhwa.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.rungo.manhwa.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val LocalNav = staticCompositionLocalOf<Navigator> { error("sem navigator") }

/** Escopos da transição entre telas, para elementos compartilhados (capa da grade → capa do Detalhe). */
val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavAnimScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Elemento compartilhado entre telas; sem escopo (ou sem chave) não faz nada. */
@Composable
fun Modifier.sharedCover(key: String?): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val anim = LocalNavAnimScope.current ?: return this
    if (key == null) return this
    return with(shared) { this@sharedCover.sharedElement(rememberSharedContentState(key), anim) }
}

/** Telas que desenham atrás da status bar com fundo escuro pedem ícones claros aqui. */
object SystemBars {
    var overDarkContent by mutableStateOf(false)
    /** A aba Feed (escura, imersiva) está aberta na Home. */
    var feedOnTop by mutableStateOf(false)
}

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // toque num widget da tela inicial (só na primeira criação: recriar não reabre a obra)
        if (savedInstanceState == null) com.rungo.manhwa.widget.Widgets.handle(intent)
        // toque numa notificação com link (app estava fechado): abre o link
        if (savedInstanceState == null) com.rungo.manhwa.data.Push.handleTap(this, intent)
        if (savedInstanceState == null) com.rungo.manhwa.data.Reminders.handleTap(intent)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    AppRoot()
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        com.rungo.manhwa.widget.Widgets.handle(intent)
        com.rungo.manhwa.data.Push.handleTap(this, intent)
        com.rungo.manhwa.data.Reminders.handleTap(intent)
    }

    override fun onResume() {
        super.onResume()
        com.rungo.manhwa.data.Reminders.foreground = true
    }

    override fun onPause() {
        super.onPause()
        com.rungo.manhwa.data.Reminders.foreground = false
    }
}

/** Toque numa notificação sem link: abre Mais → Notificações. */
@Composable
private fun ReminderTapEffect(nav: Navigator) {
    val open by com.rungo.manhwa.data.Reminders.openStats.collectAsState()
    LaunchedEffect(open) {
        if (!open) return@LaunchedEffect
        com.rungo.manhwa.data.Reminders.openStats.value = false
        if (nav.current !is Screen.Stats) nav.push(Screen.Stats())
    }
}

@Composable
private fun NoticeTapEffect(nav: Navigator) {
    val open by com.rungo.manhwa.data.Push.openInbox.collectAsState()
    LaunchedEffect(open) {
        if (!open) return@LaunchedEffect
        com.rungo.manhwa.data.Push.openInbox.value = false
        if (nav.current !is Screen.Notifications) nav.push(Screen.Notifications())
    }
}

/** Pede a permissão de notificação (Android 13+) uma vez, já dentro do app (depois das boas-vindas). */
@Composable
private fun NotificationPermissionEffect() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        if (!com.rungo.manhwa.data.Push.shouldAskPermission(ctx)) return@LaunchedEffect
        delay(1500) // deixa a Home aparecer antes do pedido
        com.rungo.manhwa.data.Push.markPermissionAsked(ctx)
        launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Abre a obra pedida por um widget assim que as extensões já baixadas estiverem carregadas. */
@Composable
private fun WidgetLinkEffect(nav: Navigator) {
    val link by com.rungo.manhwa.widget.Widgets.pending.collectAsState()
    val ready by App.instance.extensions.ready.collectAsState()
    LaunchedEffect(link, ready) {
        val l = link ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        com.rungo.manhwa.widget.Widgets.pending.value = null
        while (nav.pop()) Unit // volta para a Home: o widget abre a obra por cima dela
        nav.push(Screen.Detail(l.manga))
        l.chapterUrl?.let { nav.push(Screen.Reader(l.manga, it)) }
    }
}

@Composable
private fun AppRoot() {
    val onboarded by App.instance.settings.onboarded.collectAsState()
    // Fora do "if": reabrir as boas-vindas (Idiomas) não perde a pilha nem as abas.
    val nav = remember { Navigator() }
    val holder = rememberSaveableStateHolder()
    val preparing by App.instance.settings.preparing.collectAsState()
    val dark = appIsDark()
    val view = LocalView.current
    val current = nav.current
    // 0 = boas-vindas/idiomas, 1 = preparando fontes, 2 = app
    val stage = when {
        !onboarded -> 0
        preparing -> 1
        else -> 2
    }
    val reader = stage == 2 && current is Screen.Reader
    val overDark = stage == 2 && current is Screen.Detail && SystemBars.overDarkContent
    val feed = stage == 2 && current is Screen.Home && SystemBars.feedOnTop
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val c = WindowCompat.getInsetsController(window, view)
        c.isAppearanceLightStatusBars = !dark && !reader && !overDark && !feed
        c.isAppearanceLightNavigationBars = !dark && !reader && !feed
    }

    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = stage,
        transitionSpec = {
            (fadeIn(motion.slowEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.94f)) togetherWith
                fadeOut(motion.fastEffectsSpec())
        },
        label = "stage",
    ) { s ->
        when (s) {
            0 -> WelcomeScreen()
            1 -> PreparingScreen()
            else -> CompositionLocalProvider(LocalNav provides nav) {
                NavHost(nav, holder)
                WidgetLinkEffect(nav)
                NotificationPermissionEffect()
                NoticeTapEffect(nav)
                ReminderTapEffect(nav)
                AchievementToast()
                UpdatePrompt()
                CrashPrompt()
            }
        }
    }
}

@Composable
private fun NavHost(nav: Navigator, holder: SaveableStateHolder) {
    val scope = rememberCoroutineScope()
    // Voltar preditivo: a tela atual encolhe/arredonda acompanhando o gesto.
    val backProgress = remember { Animatable(0f) }
    var backScreenId by remember { mutableLongStateOf(-1L) }
    var backEdge by remember { mutableStateOf(0) }
    PredictiveBackHandler(enabled = nav.stack.size > 1) { progress ->
        backScreenId = nav.current.id
        try {
            progress.collect { e ->
                backEdge = e.swipeEdge
                backProgress.snapTo(e.progress)
            }
            nav.pop()
        } catch (e: CancellationException) {
            scope.launch { backProgress.animateTo(0f) }
            throw e
        }
    }
    // descarta o estado salvo das telas que saíram (depois da animação)
    LaunchedEffect(nav.stack.size, nav.current.id) {
        delay(900)
        if (nav.stack.none { it.id == backScreenId }) {
            backProgress.snapTo(0f)
            backScreenId = -1L
        }
        nav.removed.forEach { holder.removeState(it) }
        nav.removed.clear()
    }

    val motion = MaterialTheme.motionScheme
    SharedTransitionLayout {
        AnimatedContent(
            targetState = nav.current,
            contentKey = { it.id },
            transitionSpec = {
                val pop = nav.lastWasPop
                val spatial = motion.defaultSpatialSpec<IntOffset>()
                val fx = motion.defaultEffectsSpec<Float>()
                val toReader = targetState is Screen.Reader || initialState is Screen.Reader
                val spec = if (toReader) {
                    (fadeIn(fx) + scaleIn(motion.defaultSpatialSpec(), initialScale = if (pop) 1.04f else 0.96f)) togetherWith
                        (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.defaultSpatialSpec(), targetScale = if (pop) 0.96f else 1.04f))
                } else if (!pop && targetState is Screen.Search) {
                    // a busca desce do topo, saindo da barra de busca do Início
                    (slideInVertically(spatial) { -it / 6 } + fadeIn(fx)) togetherWith fadeOut(motion.fastEffectsSpec())
                } else if (pop && initialState is Screen.Search) {
                    // fechar a busca: ela sobe e some
                    fadeIn(fx) togetherWith (slideOutVertically(spatial) { -it / 6 } + fadeOut(motion.fastEffectsSpec()))
                } else if (!pop) {
                    (slideInHorizontally(spatial) { it / 4 } + fadeIn(fx)) togetherWith
                        (slideOutHorizontally(spatial) { -it / 10 } + fadeOut(fx))
                } else {
                    (slideInHorizontally(spatial) { -it / 10 } + fadeIn(fx)) togetherWith
                        (slideOutHorizontally(spatial) { it / 4 } + fadeOut(fx))
                }
                spec.apply { targetContentZIndex = if (pop) -1f else 1f }
            },
            label = "nav",
        ) { screen ->
            CompositionLocalProvider(
                LocalSharedScope provides this@SharedTransitionLayout,
                LocalNavAnimScope provides this,
            ) {
                val predictive = screen.id == backScreenId
                val p = if (predictive) backProgress.value else 0f
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (p > 0f) {
                                val s = 1f - 0.1f * p
                                scaleX = s
                                scaleY = s
                                // desliza para o lado oposto à borda do gesto
                                translationX = (if (backEdge == 0) 1 else -1) * 32.dp.toPx() * p
                            }
                        }
                        .clip(RoundedCornerShape((32 * p).dp))
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    holder.SaveableStateProvider(screen.id) {
                        when (screen) {
                            is Screen.Home -> HomeScreen()
                            is Screen.Browse -> BrowseScreen(screen.state)
                            is Screen.GlobalSearch -> GlobalSearchScreen(screen.state)
                            is Screen.Search -> SearchScreen()
                            is Screen.Genre -> GenreScreen(screen.genre)
                            is Screen.Detail -> DetailScreen(screen.state, screen.coverKey)
                            is Screen.Migrate -> MigrateScreen(screen.state)
                            is Screen.Reader -> ReaderTheme { ReaderScreen(screen.manga, screen.chapterUrl) }
                            is Screen.Web -> WebScreen(screen.url, screen.sourceId)
                            is Screen.Extensions -> ExtensionsScreen()
                            is Screen.About -> AboutScreen()
                            is Screen.Downloads -> DownloadsScreen()
                            is Screen.VipPlans -> VipScreen()
                            is Screen.Settings -> SettingsSectionScreen(screen.section)
                            is Screen.Notifications -> NotificationsScreen()
                            is Screen.Stats -> StatsScreen()
                            is Screen.Genres -> GenresScreen()
                        }
                    }
                }
            }
        }
    }
}
