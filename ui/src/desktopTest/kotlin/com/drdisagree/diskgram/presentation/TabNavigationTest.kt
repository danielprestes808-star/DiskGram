package com.drdisagree.diskgram.presentation

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.drdisagree.diskgram.presentation.navigation.Route
import com.drdisagree.diskgram.presentation.navigation.TabSwitch
import com.drdisagree.diskgram.presentation.navigation.TopLevelDestination
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TabNavigationTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var nav: NavHostController
    private val motion = TabSwitch()

    private fun setup() {
        rule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Route.Home) {
                composable<Route.Home> {}
                composable<Route.Files> {}
                composable<Route.Gallery> {}
                composable<Route.GalleryAlbum> {}
                composable<Route.ChannelSync> {}
                composable<Route.Settings> {}
                composable<Route.Devices> {}
                composable<Route.Offline> {}
                composable<Route.Trash> {}
                composable<Route.SyncLogs> {}
            }
        }
    }

    private fun select(tab: TopLevelDestination, tabs: List<TopLevelDestination>) {
        rule.runOnIdle {
            val from = tabs.indexOfFirst { nav.currentDestination?.hasRoute(it.route::class) == true }
            navigateTopLevel(nav,motion,from,tab,tabs)
        }
        rule.runOnIdle {
            assertTrue("Expected $tab, got ${nav.currentDestination?.route}",
                nav.currentDestination?.hasRoute(tab.route::class) == true)
        }
    }

    @Test fun lastTapWinsBeforeTheFirstTransitionFinishes() {
        setup()
        val tabs = TopLevelDestination.mobileEntries
        rule.runOnIdle {
            navigateTopLevel(nav,motion,0,TopLevelDestination.GALLERY,tabs)
            navigateTopLevel(nav,motion,2,TopLevelDestination.HOME,tabs)
        }
        rule.runOnIdle { assertTrue("Last tap was Home, got ${nav.currentDestination?.route}",
            nav.currentDestination?.hasRoute(Route.Home::class) == true) }
    }

    @Test fun rapidSwitchesAndRepeatedTapsKeepOneEntry() {
        setup()
        val tabs = TopLevelDestination.mobileEntries
        rule.runOnIdle {
            for (index in listOf(2, 1, 3, 2, 4, 4)) {
                navigateTopLevel(nav,motion,0,tabs[index],tabs)
            }
        }
        rule.runOnIdle {
            assertTrue(nav.currentDestination?.hasRoute(Route.Devices::class) == true)
            assertTrue(nav.previousBackStackEntry?.destination?.hasRoute(Route.Home::class) == true)
        }
    }

    @Test fun galleryToHome() {
        setup()
        val tabs = TopLevelDestination.mobileEntries
        repeat(2) {
            select(TopLevelDestination.GALLERY,tabs)
            select(TopLevelDestination.HOME,tabs)
            rule.runOnIdle { assertTrue(nav.previousBackStackEntry == null) }
        }
    }

    @Test fun allTabsAndAlbum() {
        setup()
        for (tabs in listOf(TopLevelDestination.mobileEntries,TopLevelDestination.desktopEntries)) {
            for (tab in tabs.drop(1)) {
                select(tab,tabs)
                select(TopLevelDestination.HOME,tabs)
            }
            select(TopLevelDestination.GALLERY,tabs)
            rule.runOnIdle { nav.navigate(Route.GalleryAlbum("folder","Camera")) }
            select(TopLevelDestination.HOME,tabs)
            select(TopLevelDestination.FILES,tabs)
            select(TopLevelDestination.GALLERY,tabs)
            select(TopLevelDestination.DEVICES,tabs)
            if (TopLevelDestination.OPTIONS in tabs) select(TopLevelDestination.OPTIONS,tabs)
            select(TopLevelDestination.HOME,tabs)
        }
    }
}
