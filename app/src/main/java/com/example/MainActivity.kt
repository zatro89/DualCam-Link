package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.CameraPhoneScreen
import com.example.ui.ControllerScreen
import com.example.ui.HomeScreen
import com.example.ui.theme.DualCamTheme

const val ROUTE_HOME = "home"
const val ROUTE_CAMERA_PHONE = "camera_phone"
const val ROUTE_CONTROLLER_PHONE = "controller_phone"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            DualCamTheme {
                DualCamAppNavHost()
            }
        }
    }
}

@Composable
private fun DualCamAppNavHost() {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = ROUTE_HOME
    ) {
        composable(ROUTE_HOME) {
            HomeScreen(
                onEnterCameraMode = {
                    navController.navigate(ROUTE_CAMERA_PHONE) {
                        launchSingleTop = true
                    }
                },
                onEnterControllerMode = {
                    navController.navigate(ROUTE_CONTROLLER_PHONE) {
                        launchSingleTop = true
                    }
                }
            )
        }
        composable(ROUTE_CAMERA_PHONE) {
            CameraPhoneScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable(ROUTE_CONTROLLER_PHONE) {
            ControllerScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
