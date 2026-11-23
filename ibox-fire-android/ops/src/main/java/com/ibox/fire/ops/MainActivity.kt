package com.ibox.fire.ops

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.ibox.fire.ops.ui.OpsApp

class MainActivity : ComponentActivity() {
    private val vm: OpsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // 浅色壳：状态栏深色图标，避免白图标压在象牙底上看不清
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.light(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
            ),
        )
        super.onCreate(savedInstanceState)
        requestNotifyPermissionIfNeeded()
        handleOpenTab(intent)
        setContent {
            OpsApp(vm)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenTab(intent)
    }

    private fun handleOpenTab(intent: Intent?) {
        if (intent?.getStringExtra(OpsBotWatchService.EXTRA_OPEN_TAB) == "bot") {
            vm.setTab(0) // 账号页含机器人扫码区
        }
    }

    private fun requestNotifyPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_POST_NOTIFICATIONS,
            )
        }
    }

    companion object {
        private const val REQ_POST_NOTIFICATIONS = 1001
    }
}
