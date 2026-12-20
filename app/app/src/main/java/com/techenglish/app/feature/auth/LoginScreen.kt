package com.techenglish.app.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.TechCard

/**
 * 登录页：只保留表单信息（返回栏 + 表单卡）。
 * 默认不登录即可使用概念知识 / 试卷；登录只用于同步并查看自己的历史学习数据。
 * 登录凭据由 App 直接查本地 SQLite（app_user 表）校验，不需要在这里输入服务器地址；
 * needsSetup=true 时表单切换为「首启建号」。
 */
@Composable
fun LoginScreen(
    needsSetup: Boolean?,
    onLogin: (email: String, password: String) -> Unit,
    onRegister: (email: String, password: String, displayName: String?) -> Unit,
    onSetup: (email: String, password: String, displayName: String?) -> Unit,
    error: String?,
    busy: Boolean,
    onBack: () -> Unit,
) {
    var mode by remember { mutableStateOf(if (needsSetup == true) AuthMode.SETUP else AuthMode.LOGIN) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }

    androidx.compose.runtime.LaunchedEffect(needsSetup) {
        if (needsSetup == true) mode = AuthMode.SETUP
    }
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(Tech.colors.bg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Tech.colors.hero1)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹ 返回",
                color = Tech.colors.heroInk,
                style = TechTypography.body,
                modifier = Modifier.clickable { onBack() },
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TechCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 22.dp),
                shape = TechShapes.xl,
            ) {
                Column(Modifier.padding(26.dp)) {
                    Eyebrow(
                        when (mode) {
                            AuthMode.LOGIN -> "欢迎回来 · Welcome back"
                            AuthMode.REGISTER -> "创建账号 · Register"
                            AuthMode.SETUP -> "初始化 · First setup"
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when (mode) {
                            AuthMode.LOGIN -> "登录你的账号"
                            AuthMode.REGISTER -> "注册新账号"
                            AuthMode.SETUP -> "创建第一个账号"
                        },
                        style = TechTypography.pageTitle,
                        color = Tech.colors.ink,
                    )
                    Spacer(Modifier.height(18.dp))

                    if (mode != AuthMode.LOGIN) {
                        FieldLabel("称呼（可选）")
                        TechTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            placeholder = "怎么称呼你",
                        )
                        FieldLabel("邮箱")
                    } else {
                        FieldLabel("邮箱")
                    }
                    TechTextField(
                        value = email,
                        onValueChange = { email = it },
                        placeholder = "you@example.com",
                        keyboardType = KeyboardType.Email,
                    )
                    FieldLabel("密码")
                    TechTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "至少 8 位",
                        keyboardType = KeyboardType.Password,
                        secret = true,
                    )

                    if (error != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(error, color = Tech.colors.rose, style = TechTypography.body)
                    }

                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        text = when (mode) {
                            AuthMode.LOGIN -> "登录"
                            AuthMode.REGISTER -> "注册"
                            AuthMode.SETUP -> "创建账号并开始"
                        },
                        enabled = !busy && email.isNotBlank() && password.length >= 8,
                        busy = busy,
                    ) {
                        when (mode) {
                            AuthMode.LOGIN -> onLogin(email.trim(), password)
                            AuthMode.REGISTER -> onRegister(email.trim(), password, displayName.ifBlank { null })
                            AuthMode.SETUP -> onSetup(email.trim(), password, displayName.ifBlank { null })
                        }
                    }

                    if (mode == AuthMode.LOGIN && needsSetup == false) {
                        TextButton(
                            onClick = { mode = AuthMode.REGISTER },
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text("没有账号？注册一个", color = Tech.colors.green)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FieldLabel(text: String) {
    Text(
        text,
        style = TechTypography.body,
        color = Tech.colors.muted,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
    )
}

@Composable
internal fun TechTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = Tech.colors.faint) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = TechShapes.sm,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Tech.colors.greenLine,
            unfocusedBorderColor = Tech.colors.line,
            focusedTextColor = Tech.colors.ink,
            unfocusedTextColor = Tech.colors.ink,
            cursorColor = Tech.colors.green,
            focusedPlaceholderColor = Tech.colors.faint,
            unfocusedPlaceholderColor = Tech.colors.faint,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun PrimaryButton(
    text: String,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val c = Tech.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(
                if (enabled) c.greenSolid else c.surface3,
                TechShapes.sm,
            )
            .then(if (enabled && !busy) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (busy) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(text, color = if (enabled) Color.White else Tech.colors.muted)
        }
    }
}

private enum class AuthMode { LOGIN, REGISTER, SETUP }
