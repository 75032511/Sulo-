package com.hualala.linyu.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hualala.linyu.ui.theme.AppColors
import com.hualala.linyu.ui.theme.LocalCumulusEnabled
import com.hualala.linyu.ui.theme.Wishdrift

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    viewModel: LoginViewModel = viewModel(),
    onLoginSuccess: (String) -> Unit
) {



    val autofillManager = LocalAutofillManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(viewModel.loginResult) {
        val result = viewModel.loginResult ?: return@LaunchedEffect
        if (result.isSuccess) {
            // 密码登录通过后，在清理输入框和离开页面之前交给系统密码管理器。
            if (!viewModel.isSmsMode) autofillManager?.commit()
            else autofillManager?.cancel()
            onLoginSuccess(viewModel.phone)
            viewModel.resetResult()
        } else if (!viewModel.isSmsMode) {
            autofillManager?.cancel()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.restorePasswordLogin()

    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(keyboardController) {
                awaitEachGesture {
                    // 保持输入焦点，让系统收起键盘时无需同时切换输入连接。
                    awaitFirstDown()
                    if (waitForUpOrCancellation() != null) keyboardController?.hide()
                }
            }
            .warmBackdrop()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 15.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Wishdrift.CardGap)) {
                WarmHero("洗澡账号登录", "趣智校园", SuliService.SHOWER, height = 151)
                WarmWaveCard {
                    Text("欢迎回来", Modifier.align(Alignment.CenterHorizontally), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
                    Text("请使用校园账号登录", fontSize = 13.sp, color = AppColors.TextSecondary,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 5.dp))

                    // 密码/验证码切换
                    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.Center) {
                        Box(
                            modifier = Modifier.heightIn(min = 48.dp)
                                .clickable(
                                    interactionSource = null,
                                    indication = null,
                                    enabled = viewModel.canEditFields,
                                    role = Role.Button
                                ) {
                                    autofillManager?.cancel()
                                    viewModel.switchMode()
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (viewModel.isSmsMode) "密码登录" else "验证码登录",
                                color = AppColors.Accent, fontSize = 13.sp)
                        }
                    }
                    // 当前模式的一句说明。放这儿是因为用户最容易卡住的两个点都在这：
                    // 没注册的人不知道能不能直接用（能，会自动注册），
                    // 没设过密码的人不知道密码该填什么（填不了，用验证码）
                    Text(
                        if (viewModel.isSmsMode) "未注册的手机号将自动创建账号"
                        else "未设置密码？请使用手机号验证码登录",
                        fontSize = 12.sp, color = AppColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp)
                    )

                    StableOutlinedTextField(
                        value = viewModel.phone,
                        onValueChange = viewModel::updatePhone,
                        label = { Text("手机号") },
                        leadingIcon = { Icon(Icons.Default.Phone, null, tint = AppColors.Accent) },
                        trailingIcon = {
                            if (viewModel.phone.isNotEmpty()) {
                                TextButton(
                                    enabled = viewModel.canEditFields,
                                    onClick = { viewModel.updatePhone("") }
                                ) { Text("✕", color = AppColors.TextSecondary) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentType = if (viewModel.isSmsMode) ContentType.PhoneNumber else ContentType.Username
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        colors = loginFieldColors()
                    )
                    Spacer(Modifier.height(14.dp))

                    if (viewModel.isSmsMode) {
                        // 验证码输入
                        VerificationCodeRow(spacing = 12.dp, field = { fieldModifier ->
                            StableOutlinedTextField(
                                value = viewModel.smsCode,
                                onValueChange = { viewModel.smsCode = it },
                                label = { Text("验证码") },
                                modifier = fieldModifier.semantics { contentType = ContentType.SmsOtpCode },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(14.dp),
                                colors = loginFieldColors()
                            )
                        }, send = { buttonModifier ->
                            // 固定宽度：文案在「发送」↔「60s」之间变化时按钮宽度不变，
                            // 否则会把左边 weight(1f) 的输入框挤窄/挤宽，看着像抖了一下
                            Button(
                                onClick = { viewModel.sendSmsCode() },
                                enabled = viewModel.canEditFields && !viewModel.isSendingCode && viewModel.countdown == 0,
                                shape = RoundedCornerShape(14.dp),
                                modifier = buttonModifier.width(84.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.Accent,
                                    contentColor = if (LocalCumulusEnabled.current && AppColors.isDark)
                                        com.hualala.linyu.ui.theme.Wishdrift.OnAction else Color.White,
                                    disabledContainerColor = AppColors.ActiveBg,
                                    disabledContentColor = AppColors.TextSecondary
                                )
                            ) {
                                Text(if (viewModel.countdown > 0) "${viewModel.countdown}s" else "发送",
                                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                                    fontSize = 13.sp, maxLines = 1)
                            }
                        })
                        Spacer(Modifier.height(4.dp))
                    } else {
                        StableOutlinedTextField(
                            value = viewModel.password,
                            onValueChange = { if (viewModel.canEditFields) viewModel.password = it },
                            label = { Text("密码") },
                            leadingIcon = { Icon(Icons.Default.Lock, null, tint = AppColors.Accent) },
                            trailingIcon = {
                                if (viewModel.password.isNotEmpty()) {
                                    TextButton(
                                        enabled = viewModel.canEditFields,
                                        onClick = { viewModel.password = "" }
                                    ) { Text("✕", color = AppColors.TextSecondary) }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = RoundedCornerShape(14.dp),
                            colors = loginFieldColors()
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val label = "记住密码"
                            Text(label, modifier = Modifier.clearAndSetSemantics {},
                                color = AppColors.TextPrimary, fontSize = 13.sp)
                            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                                Switch(
                                    checked = viewModel.rememberPassword,
                                    onCheckedChange = viewModel::setRememberedPasswordEnabled,
                                    modifier = Modifier.semantics { contentDescription = label },
                                    enabled = viewModel.canEditFields,
                                    colors = SwitchDefaults.colors(
                                        checkedTrackColor = AppColors.Accent,
                                        checkedThumbColor = Color.White,
                                        uncheckedTrackColor = AppColors.ActiveBg,
                                        uncheckedThumbColor = AppColors.TextSecondary,
                                        uncheckedBorderColor = AppColors.TextSecondary
                                    )
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(7.dp))

                    WarmAction(if (viewModel.isLoading) "正在登录…" else "登录",
                        onClick = { viewModel.login() }, enabled = viewModel.canEditFields)

                    viewModel.errorMessage?.let { msg ->
                        Spacer(Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = AppColors.ActiveBg
                        ) {
                            Text(com.hualala.linyu.utils.UserFeedback.message(msg, "登录失败，请重试"), modifier = Modifier.padding(12.dp),
                                color = AppColors.Danger, fontSize = 13.sp,
                                textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun VerificationCodeRow(
    spacing: Dp,
    field: @Composable (Modifier) -> Unit,
    send: @Composable (Modifier) -> Unit
) {
    val labelInset = outlinedLabelInset()
    val outlineHeight = outlinedBodyHeight()
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing)
    ) {
        field(Modifier.weight(1f))
        send(Modifier.padding(top = labelInset).height(outlineHeight))
    }
}

@Composable
private fun loginFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AppColors.Accent,
    unfocusedBorderColor = AppColors.TextSecondary.copy(alpha = .44f),
    focusedLabelColor = AppColors.Accent,
    unfocusedLabelColor = AppColors.TextSecondary,
    focusedTextColor = AppColors.TextPrimary,
    unfocusedTextColor = AppColors.TextPrimary,
    focusedContainerColor = AppColors.SolidSurface,
    unfocusedContainerColor = AppColors.Background,
    cursorColor = AppColors.Accent
)
