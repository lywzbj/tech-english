package com.techenglish.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.techenglish.app.core.theme.TechTheme
import com.techenglish.app.ui.TechEnglishApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // E2E 通道：adb shell am start 传 extra 直接驱动登录（仅 debug 手工测试用）。
        val e2e = intent?.takeIf { it.getBooleanExtra("e2e", false) }
        setContent {
            TechTheme {
                TechEnglishApp(
                    e2eEmail = e2e?.getStringExtra("email"),
                    e2ePassword = e2e?.getStringExtra("password"),
                    e2eBaseUrl = e2e?.getStringExtra("baseUrl"),
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}
