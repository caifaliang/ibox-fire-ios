package com.ibox.fire.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import com.ibox.fire.ui.shell.BindPressHaptic
import com.ibox.fire.ui.shell.FireHaptic
import com.ibox.fire.ui.shell.fireHapticType
import com.ibox.fire.ui.shell.performFireHaptic
import com.ibox.fire.ui.shell.rememberPressScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.ibox.fire.AppViewModel
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.saveable.rememberSaveable
import com.ibox.fire.ui.shell.FeatureWorkbench
import com.ibox.fire.ui.shell.FireBottomBar
import com.ibox.fire.ui.shell.LiveJobDock
import com.ibox.fire.ui.shell.OfficialH5ParkPage
import com.ibox.fire.ui.shell.RunningJobsPage
import com.ibox.fire.ui.shell.ShellTab
import com.ibox.fire.ui.shell.TechHubPage
import com.ibox.fire.ui.shell.collectRunningJobs
import com.ibox.fire.ui.shell.primaryRunningLabel
import com.ibox.fire.ui.shell.primaryRunningMode
import com.ibox.fire.UiState
import com.ibox.fire.api.PresaleItem
import com.ibox.fire.api.QuotaInfo
import com.ibox.fire.api.SynthActivity
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

private val LOG_URL_RE = Regex("""https?://[^\s\u3000]+""")

private fun extractHttpUrl(line: String): String? {
    val m = LOG_URL_RE.find(line) ?: return null
    return m.value.trimEnd(')', ']', ',', '.', '。', '、', '"', '\'', '>', '》')
}

private fun openHttpUrl(ctx: Context, raw: String) {
    val url = raw.trim()
    if (url.isBlank()) return
    runCatching {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure {
        Toast.makeText(ctx, "无法打开链接", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun ClickableLogLine(line: String, color: Color) {
    val ctx = LocalContext.current
    val url = remember(line) { extractHttpUrl(line) }
    val style = MaterialTheme.typography.labelSmall.merge(
        TextStyle(
            fontFamily = FontFamily.Monospace,
            lineHeight = 16.sp,
            color = color,
        ),
    )
    if (url == null) {
        Text(line, style = style)
        return
    }
    val start = line.indexOf(url)
    val annotated = remember(line, url, color) {
        buildAnnotatedString {
            if (start > 0) append(line.substring(0, start))
            pushStringAnnotation(tag = "URL", annotation = url)
            withStyle(
                SpanStyle(
                    color = Color(0xFF2563EB),
                    textDecoration = TextDecoration.Underline,
                ),
            ) {
                append(url)
            }
            pop()
            val end = start + url.length
            if (end < line.length) append(line.substring(end))
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ClickableText(
            text = annotated,
            style = style,
            onClick = { offset ->
                annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let {
                    openHttpUrl(ctx, it.item)
                }
            },
        )
        if (line.contains("支付直达") || url.contains("hfpay")) {
            TextButton(
                onClick = { openHttpUrl(ctx, url) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, null, Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("打开支付", fontSize = 11.sp)
            }
        }
    }
}

private typealias TechTab = com.ibox.fire.ui.shell.TechTab
private typealias FeatureCat = com.ibox.fire.ui.shell.FeatureCat

private val TECH_FEATURES get() = com.ibox.fire.ui.shell.FeatureCatalog.TECH_FEATURES
private val QUERY_FEATURES get() = com.ibox.fire.ui.shell.FeatureCatalog.QUERY_FEATURES
private val PUSH_FEATURES get() = com.ibox.fire.ui.shell.FeatureCatalog.PUSH_FEATURES
private val IBOX_CATS get() = com.ibox.fire.ui.shell.FeatureCatalog.IBOX_CATS
private val NB_TABS get() = com.ibox.fire.ui.shell.FeatureCatalog.NB_TABS
private val IB_TABS get() = com.ibox.fire.ui.shell.FeatureCatalog.IB_TABS
private val ALL_TECH_TABS get() = com.ibox.fire.ui.shell.FeatureCatalog.ALL_TECH_TABS

private fun categoryOfMode(mode: String): String =
    com.ibox.fire.ui.shell.FeatureCatalog.categoryOfMode(mode)

private fun tabsForPlatform(platform: String): List<TechTab> =
    com.ibox.fire.ui.shell.FeatureCatalog.tabsForPlatform(platform)

/** @deprecated 兼容旧引用 */
private val TECH_TABS get() = ALL_TECH_TABS
private val IBOX_TABS get() = TECH_FEATURES + QUERY_FEATURES + PUSH_FEATURES

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    BindPressHaptic(interaction, enabled = enabled, haptic = FireHaptic.Primary)
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier
            .fillMaxWidth()
            .height(FireDesign.BtnH)
            .graphicsLayer { scaleX = scale; scaleY = scale },
        shape = FireDesign.BtnShape,
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 2.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            disabledContainerColor = FireDesign.Border,
        ),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    BindPressHaptic(interaction, enabled = true, haptic = FireHaptic.Danger)
    Button(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier
            .fillMaxWidth()
            .height(FireDesign.BtnH)
            .graphicsLayer { scaleX = scale; scaleY = scale },
        shape = FireDesign.BtnShape,
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 2.dp),
        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val cardModifier = if (onClick != null) modifier.fillMaxWidth().clickable(onClick = onClick) else modifier.fillMaxWidth()
    Card(
        cardModifier,
        shape = FireDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, FireDesign.BorderSubtle),
    ) {
        Column(Modifier.padding(FireDesign.CardPad), verticalArrangement = Arrangement.spacedBy(FireDesign.CardGap)) {
            content()
        }
    }
}

private fun copyIboxToken(ctx: Context, token: String) {
    if (token.isBlank()) {
        Toast.makeText(ctx, "无 Token", Toast.LENGTH_SHORT).show()
        return
    }
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("ibox-token", token))
    Toast.makeText(ctx, "Token 已复制", Toast.LENGTH_SHORT).show()
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val state by vm.state.collectAsState()
    val ctx = LocalContext.current
    IboxFireTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (!state.siteLoggedIn) SiteLoginScreen(vm, state)
            else MainShell(vm, state)
            val upd = state.updateAvailable
            if (state.updateDialogVisible && upd != null) {
                Dialog(
                    onDismissRequest = {
                        if (!upd.force) vm.dismissUpdateDialog()
                    },
                    properties = DialogProperties(
                        dismissOnBackPress = !upd.force,
                        dismissOnClickOutside = !upd.force,
                        usePlatformDefaultWidth = false,
                    ),
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp),
                        shape = FireDesign.CardShape,
                        colors = CardDefaults.cardColors(containerColor = FireDesign.Surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    ) {
                        Column(
                            Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                "发现新版本",
                                style = MaterialTheme.typography.titleLarge,
                                color = FireDesign.Ink,
                            )
                            Text(
                                "${vm.localVersionName()} → ${upd.versionName}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = FireDesign.Accent,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "当前 ${vm.localVersionCode()} · 线上 ${upd.versionCode}",
                                style = MaterialTheme.typography.bodySmall,
                                color = FireDesign.InkMuted,
                            )
                            if (upd.notes.isNotBlank()) {
                                Text(
                                    upd.notes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = FireDesign.InkSecondary,
                                )
                            }
                            Text(
                                "将打开浏览器下载 APK，安装后即可。",
                                style = MaterialTheme.typography.bodySmall,
                                color = FireDesign.InkMuted,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (!upd.force) {
                                    OutlinedButton(
                                        onClick = { vm.dismissUpdateDialog() },
                                        modifier = Modifier.weight(1f).height(FireDesign.BtnH),
                                        shape = FireDesign.BtnShape,
                                    ) { Text("稍后", fontSize = 14.sp, color = FireDesign.Ink) }
                                }
                                Button(
                                    onClick = {
                                        runCatching {
                                            ctx.startActivity(
                                                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(upd.apkUrl))
                                            )
                                        }
                                        if (!upd.force) vm.dismissUpdateDialog()
                                    },
                                    modifier = Modifier.weight(1f).height(FireDesign.BtnH),
                                    shape = FireDesign.BtnShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FireDesign.Brand,
                                        contentColor = FireDesign.OnBrand,
                                    ),
                                ) { Text("去更新", fontSize = 14.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SiteLoginScreen(vm: AppViewModel, s: UiState) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = FireDesign.Surface.copy(alpha = 0.9f),
        unfocusedContainerColor = FireDesign.Surface.copy(alpha = 0.55f),
        focusedBorderColor = FireDesign.Border,
        unfocusedBorderColor = FireDesign.BorderSubtle,
        cursorColor = FireDesign.Ink,
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(FireDesign.Bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = FireDesign.ScreenH)
                .padding(vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("iBox科技", style = MaterialTheme.typography.headlineMedium, color = FireDesign.Ink)
            Text(
                "登录网站会员 · 额度与网页共用",
                style = MaterialTheme.typography.labelSmall,
                color = FireDesign.InkMuted,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(FireDesign.TileShape)
                    .background(FireDesign.Surface)
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("网站会员", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = FireDesign.Ink)
                Text(
                    "开火在本机发起，登录仅同步会员与额度",
                    style = MaterialTheme.typography.labelSmall,
                    color = FireDesign.InkMuted,
                )
                OutlinedTextField(
                    s.siteUserInput, { v -> vm.update { siteUserInput = v } },
                    label = { Text("网站用户名") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = FireDesign.FieldShape,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    colors = fieldColors,
                )
                OutlinedTextField(
                    s.sitePassInput, { v -> vm.update { sitePassInput = v } },
                    label = { Text("密码") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = FireDesign.FieldShape,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    colors = fieldColors,
                )
                if (s.siteLoginErr.isNotEmpty()) {
                    Text(s.siteLoginErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (s.siteLoginLoading) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = FireDesign.Ink)
                        Spacer(Modifier.width(8.dp))
                        Text("正在登录…", style = MaterialTheme.typography.labelSmall, color = FireDesign.InkMuted)
                    }
                }
                PrimaryButton(
                    text = if (s.siteLoginLoading) "登录中…" else "登录网站会员",
                    onClick = { vm.siteLogin() },
                    enabled = !s.siteLoginLoading,
                )
            }
        }
    }
}

@Composable
fun MainShell(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    val mode = s.techMode
    val inProfile = mode == "profile"
    var shellTab by rememberSaveable { mutableStateOf(ShellTab.Tech.name) }
    var showHub by rememberSaveable { mutableStateOf(true) }
    val tab = ShellTab.entries.find { it.name == shellTab } ?: ShellTab.Tech
    val runningJobs = remember(s) { collectRunningJobs(s) }
    val dockLabel = primaryRunningLabel(s)
    val dockMode = primaryRunningMode(s)

    fun idLine(): String {
        val base = when (s.appPlatform) {
            "newbee" -> {
                val who = s.nbMobile.ifBlank { s.nbNickname }.ifBlank { if (s.nbUid > 0) "uid ${s.nbUid}" else "未登录NB" }
                "NB $who · ${s.siteUser} · ${if (s.isVip || s.isAdmin) "VIP" else "非VIP"}"
            }
            "ibpro" -> {
                val who = s.ibNickname.ifBlank { if (s.ibUid > 0) "uid ${s.ibUid}" else "未登录ibPro" }
                "ibPro $who · ${s.siteUser} · ${if (s.isVip || s.isAdmin) "VIP" else "非VIP"}"
            }
            else -> "UID ${s.uid} · ${s.siteUser} · ${if (s.isVip || s.isAdmin) "VIP" else "非VIP"}"
        }
        return base + when {
            s.isYearVip || s.isAdmin -> " · 年卡"
            s.isMonthVip -> " · 月卡"
            else -> ""
        }
    }

    BackHandler(
        enabled = !showHub || inProfile || tab != ShellTab.Tech ||
            (mode == "synth" && s.selected != null) ||
            (mode == "presale" && s.presaleSelected != null) ||
            (mode == "nb_presale" && s.nbPresaleSelected != null) ||
            (mode == "nb_synth" && s.nbSynthSelected != null) ||
            (mode == "nb_snipe" && s.nbSnipePid > 0) ||
            (mode == "ib_presale" && s.ibPresaleSelected != null) ||
            (mode == "ib_snipe" && s.ibSnipeGid > 0) ||
            (mode == "ib_batch" && s.ibSnipeGid > 0) ||
            (mode == "ib_sell" && s.ibSnipeGid > 0) ||
            (mode == "ib_query" && s.ibSnipeGid > 0),
    ) {
        when {
            tab == ShellTab.Me || inProfile -> {
                shellTab = ShellTab.Tech.name
                showHub = true
                vm.setTechMode(
                    when (s.appPlatform) {
                        "newbee" -> "nb_presale"
                        "ibpro" -> "ib_presale"
                        else -> "seg_snipe"
                    },
                )
            }
            !showHub && tab == ShellTab.Tech -> showHub = true
            mode == "presale" && s.presaleRunning -> Toast.makeText(ctx, "抢购进行中，请先停止", Toast.LENGTH_SHORT).show()
            mode == "nb_presale" && s.nbPresaleRunning -> Toast.makeText(ctx, "NB抢购进行中，请先停止", Toast.LENGTH_SHORT).show()
            mode == "nb_synth" && s.nbSynthRunning -> Toast.makeText(ctx, "NB抢合进行中，请先停止", Toast.LENGTH_SHORT).show()
            mode == "nb_snipe" && s.nbSnipeRunning -> Toast.makeText(ctx, "NB捡漏进行中，请先停止", Toast.LENGTH_SHORT).show()
            mode == "ib_presale" && s.ibPresaleRunning -> Toast.makeText(ctx, "ibPro抢购进行中，请先停止", Toast.LENGTH_SHORT).show()
            mode == "ib_snipe" && s.ibSnipeRunning -> Toast.makeText(ctx, "ibPro捡漏进行中，请先停止", Toast.LENGTH_SHORT).show()
            mode == "ib_sell" && s.ibSellRunning -> Toast.makeText(ctx, "ibPro卖求购进行中，请先停止", Toast.LENGTH_SHORT).show()
            mode == "ib_query" && s.ibQueryRunning -> Toast.makeText(ctx, "ibPro查挂单进行中，请先停止", Toast.LENGTH_SHORT).show()
            mode == "synth" && s.synthRunning -> Toast.makeText(ctx, "抢合进行中，请先停止", Toast.LENGTH_SHORT).show()
            mode == "presale" -> vm.clearPresaleSelection()
            mode == "nb_presale" -> vm.clearNbPresaleSelection()
            mode == "nb_synth" -> vm.clearNbSynthSelection()
            mode == "nb_snipe" -> vm.clearNbSnipeSelection()
            mode == "ib_presale" -> vm.clearIbPresaleSelection()
            mode == "ib_snipe" || mode == "ib_batch" || mode == "ib_sell" || mode == "ib_query" ->
                vm.clearIbSnipeSelection()
            mode == "synth" -> vm.clearSynthSelection()
            else -> showHub = true
        }
    }

    LaunchedEffect(s.siteLoggedIn, s.backgroundEnabled, s.bgPromptDismissed) {
        if (s.siteLoggedIn && !s.backgroundEnabled && !s.bgPromptDismissed) {
            vm.refreshSegSnipeBatteryOk()
        }
    }

    if (s.siteLoggedIn && !s.backgroundEnabled && !s.bgPromptDismissed && tab != ShellTab.Me) {
        AlertDialog(
            onDismissRequest = { vm.dismissBgPrompt() },
            title = { Text("开启后台模式") },
            text = {
                Text("公告锁定、捡漏、板块盯盘、上下架等本地任务都需要后台保活。可在「我的」里随时开关。开启后状态栏常驻「iBox科技正在运行」，建议同时忽略电池优化。")
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setBackgroundEnabled(ctx, true)
                    vm.dismissBgPrompt()
                }) { Text("开启后台") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissBgPrompt() }) { Text("稍后") }
            },
        )
    }

    val workTitle = when {
        mode == "synth" && s.selected != null -> s.selected?.name ?: "抢合"
        mode == "presale" && s.presaleSelected != null -> s.presaleSelected?.name ?: "抢购"
        mode == "nb_presale" && s.nbPresaleSelected != null -> s.nbPresaleSelected?.name ?: "NB抢购"
        mode == "nb_snipe" && s.nbSnipePid > 0 -> s.nbSnipeName.ifBlank { "NB捡漏" }
        mode == "ib_presale" && s.ibPresaleSelected != null -> s.ibPresaleSelected?.name ?: "ibPro抢购"
        mode == "ib_snipe" && s.ibSnipeGid > 0 -> s.ibSnipeName.ifBlank { "ibPro捡漏" }
        mode == "ib_batch" && s.ibSnipeGid > 0 -> s.ibSnipeName.ifBlank { "批量购买" }
        mode == "ib_sell" && s.ibSnipeGid > 0 -> s.ibSnipeName.ifBlank { "卖求购" }
        mode == "ib_query" && s.ibSnipeGid > 0 -> s.ibSnipeName.ifBlank { "查挂单" }
        else -> tabsForPlatform(s.appPlatform).find { it.key == mode }?.label
            ?: ALL_TECH_TABS.find { it.key == mode }?.label
            ?: "科技"
    }

    Scaffold(
        containerColor = FireDesign.Bg,
        bottomBar = {
            FireBottomBar(
                selected = tab,
                onSelect = { t ->
                    when (t) {
                        ShellTab.Pacang -> shellTab = t.name
                        ShellTab.Tech -> {
                            shellTab = t.name
                            showHub = true
                        }
                        ShellTab.Running -> shellTab = t.name
                        ShellTab.OfficialH5 -> {
                            shellTab = t.name
                            when {
                                s.nbLoggedIn && s.nbToken.isNotBlank() && !s.iboxLoggedIn -> {
                                    OfficialNbH5Activity.open(
                                        ctx,
                                        token = s.nbToken,
                                        uid = s.nbUid.takeIf { it > 0 }?.toString().orEmpty(),
                                    )
                                }
                                s.iboxLoggedIn && s.token.isNotBlank() && !s.nbLoggedIn -> {
                                    OfficialH5Activity.open(
                                        ctx,
                                        token = s.token,
                                        deviceId = vm.currentLoginDeviceId(),
                                        uid = s.uid,
                                    )
                                }
                                // 双登或都未登：停在驻留页选平台
                            }
                        }
                        ShellTab.Me -> {
                            shellTab = t.name
                            vm.setTechMode("profile")
                        }
                    }
                },
            )
        },
    ) { pad ->
        // Scaffold paddingValues 已含 statusBars；勿再叠 statusBarsPadding，否则整体偏下
        Box(
            Modifier
                .fillMaxSize()
                .padding(pad),
        ) {
            when (tab) {
                ShellTab.Pacang -> {
                    key("pacang_host") {
                        com.ibox.fire.ui.pacang.PacangHost(
                            vm = vm,
                            s = s,
                            onOpenTech = { mode, gid, name ->
                                vm.openTechFromExternal(mode, gid, name)
                                shellTab = ShellTab.Tech.name
                                showHub = false
                            },
                        )
                    }
                }
                ShellTab.Running -> key("running") {
                    RunningJobsPage(
                        jobs = runningJobs,
                        logsByMode = s.modeLogs,
                        onOpen = { m ->
                            shellTab = ShellTab.Tech.name
                            showHub = false
                            vm.setTechMode(m)
                        },
                        onStop = { m -> vm.stopFire(ctx, m) },
                        onClear = { key -> vm.clearLogs(key) },
                        onCopy = { key ->
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("logs", vm.logsText(key)))
                            Toast.makeText(ctx, "已复制", Toast.LENGTH_SHORT).show()
                        },
                        onGoTech = {
                            shellTab = ShellTab.Tech.name
                            showHub = true
                        },
                    )
                }
                ShellTab.Me -> key("profile") { ProfilePane(vm, s) }
                ShellTab.OfficialH5 -> key("h5_park") {
                    OfficialH5ParkPage(
                        onBringFrontIbox = if (s.iboxLoggedIn && s.token.isNotBlank()) {
                            {
                                OfficialH5Activity.open(
                                    ctx,
                                    token = s.token,
                                    deviceId = vm.currentLoginDeviceId(),
                                    uid = s.uid,
                                )
                            }
                        } else {
                            null
                        },
                        onBringFrontNewbee = if (s.nbLoggedIn && s.nbToken.isNotBlank()) {
                            {
                                OfficialNbH5Activity.open(
                                    ctx,
                                    token = s.nbToken,
                                    uid = s.nbUid.takeIf { it > 0 }?.toString().orEmpty(),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
                ShellTab.Tech -> {
                    AnimatedContent(
                        targetState = showHub,
                        transitionSpec = {
                            // 位移加大，避免「几乎看不见过渡」
                            val enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 6 }
                            val exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it / 8 }
                            enter togetherWith exit
                        },
                        label = "hubWorkbench",
                        modifier = Modifier.fillMaxSize(),
                    ) { hub ->
                    if (hub) {
                        key("hub") {
                            TechHubPage(
                                platform = s.appPlatform,
                                subtitle = idLine(),
                                recentMode = mode.takeIf { it != "profile" },
                                onPlatformSelect = { vm.setAppPlatform(it) },
                                onFeatureSelect = { t ->
                                    showHub = false
                                    vm.setTechMode(t.key)
                                },
                                bottomContentPadding = PaddingValues(
                                    bottom = if (dockLabel.isNotBlank()) 80.dp else 12.dp,
                                ),
                            )
                        }
                    } else {
                        FeatureWorkbench(
                            title = workTitle,
                            subtitle = idLine(),
                            onBack = { showHub = true },
                            // 后台条只放「我的」，功能页不再顶置
                            topExtra = null,
                        ) {
                            when {
                                mode == "nb_presale" -> key(mode) {
                                    ModeWithLog(vm, s, ctx, "nb_presale", "NB抢购日志", s.nbPresaleRunning) {
                                        NbPresalePane(vm, s)
                                    }
                                }
                                mode == "nb_synth" -> key(mode) {
                                    ModeWithLog(vm, s, ctx, "nb_synth", "NB抢合日志", s.nbSynthRunning) {
                                        NbSynthPane(vm, s)
                                    }
                                }
                                mode == "nb_snipe" -> key(mode) {
                                    ModeWithLog(vm, s, ctx, "nb_snipe", "NB捡漏日志", s.nbSnipeRunning) {
                                        NbSnipePane(vm, s)
                                    }
                                }
                                mode == "ib_presale" -> key(mode) {
                                    ModeWithLog(vm, s, ctx, "ib_presale", "ibPro抢购日志", s.ibPresaleRunning) {
                                        IbPresalePane(vm, s)
                                    }
                                }
                                mode == "ib_snipe" || mode == "ib_batch" -> key("ib_snipe") {
                                    ModeWithLog(vm, s, ctx, "ib_snipe", "ibPro捡漏日志", s.ibSnipeRunning) {
                                        IbSnipePane(vm, s)
                                    }
                                }
                                mode == "ib_sell" -> key(mode) {
                                    ModeWithLog(vm, s, ctx, "ib_sell", "ibPro卖求购日志", s.ibSellRunning) {
                                        IbSellPane(vm, s)
                                    }
                                }
                                mode == "ib_query" -> key(mode) {
                                    ModeWithLog(vm, s, ctx, "ib_query", "ibPro查挂单日志", s.ibQueryRunning) {
                                        IbQueryPane(vm, s)
                                    }
                                }
                                !s.iboxLoggedIn && s.appPlatform == "ibox" -> key("ibox_login") {
                                    IboxLoginScreen(vm, s)
                                }
                                else -> key(mode) {
                                    val hideLog = mode == "holdings"
                                    val logMode = when (mode) {
                                        "market_push", "price_alert", "push_watch" -> "push_watch"
                                        "announce_push" -> "announce_push"
                                        "discover_push" -> "discover_push"
                                        "query_purchase", "query_consignment" -> "query"
                                        else -> mode
                                    }
                                    Column(Modifier.fillMaxSize().imePadding()) {
                                        Box(Modifier.weight(1f).fillMaxWidth()) {
                                            ModePage(mode, vm, s)
                                        }
                                        if (!hideLog) {
                                            Spacer(Modifier.height(6.dp))
                                            ModeLogPanel(
                                                modeKey = logMode,
                                                modifier = Modifier.fillMaxWidth(),
                                                title = "${ALL_TECH_TABS.find { it.key == mode }?.label ?: ""}日志",
                                                logs = s.modeLogs[logMode] ?: emptyList(),
                                                live = when (mode) {
                                                    "announce" -> s.announceRunning
                                                    "synth" -> s.synthRunning
                                                    "presale" -> s.presaleRunning
                                                    "nb_presale" -> s.nbPresaleRunning
                                                    "nb_synth" -> s.nbSynthRunning
                                                    "nb_snipe" -> s.nbSnipeRunning
                                                    "buy" -> s.buyRunning
                                                    "seg_snipe" -> s.segSnipeRunning
                                                    "recommend_lock" -> s.recommendLockRunning
                                                    "push_watch", "market_push", "price_alert",
                                                    "announce_push", "discover_push",
                                                    -> s.pushWatchRunning
                                                    "sell" -> s.sellRunning
                                                    "batch" -> s.batchRunning
                                                    "sweep" -> s.sweepRunning
                                                    "query", "query_purchase", "query_consignment" -> s.queryRunning
                                                    else -> false
                                                },
                                                onClear = { vm.clearLogs(logMode) },
                                                onCopy = {
                                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    cm.setPrimaryClip(ClipData.newPlainText("logs", vm.logsText(logMode)))
                                                    Toast.makeText(ctx, "已复制", Toast.LENGTH_SHORT).show()
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    } // AnimatedContent hub↔workbench
                }
            }

            if (dockLabel.isNotBlank() && tab != ShellTab.Me) {
                LiveJobDock(
                    label = dockLabel,
                    onOpen = {
                        val m = dockMode ?: return@LiveJobDock
                        shellTab = ShellTab.Tech.name
                        showHub = false
                        vm.setTechMode(m)
                    },
                    onStop = {
                        val m = dockMode ?: return@LiveJobDock
                        vm.stopFire(ctx, m)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = FireDesign.ScreenH, vertical = 8.dp),
                )
            }

            if (s.iboxLoggedIn && tab == ShellTab.Tech && !showHub) {
                DraggableFabBox(
                    storageKey = "official_h5",
                    defaultAlign = Alignment.BottomEnd,
                    bottomReserveDp = 148f,
                ) {
                    OfficialH5Fab(
                        onClick = {
                            OfficialH5Activity.open(
                                ctx,
                                token = s.token,
                                deviceId = vm.currentLoginDeviceId(),
                                uid = s.uid,
                            )
                        },
                    )
                }
            }
            if (s.nbLoggedIn && s.nbToken.isNotBlank() && tab == ShellTab.Tech && !showHub) {
                DraggableFabBox(
                    storageKey = "official_nb_h5",
                    defaultAlign = Alignment.BottomStart,
                    bottomReserveDp = 148f,
                ) {
                    OfficialH5Fab(
                        label = "NbH5",
                        onClick = {
                            OfficialNbH5Activity.open(
                                ctx,
                                token = s.nbToken,
                                uid = s.nbUid.takeIf { it > 0 }?.toString().orEmpty(),
                            )
                        },
                    )
                }
            }
            if (tab == ShellTab.Tech && !showHub) {
                DraggableFabBox(
                    storageKey = "site_browse",
                    defaultAlign = Alignment.BottomEnd,
                    bottomReserveDp = 88f,
                ) {
                    SiteBrowseFab(onClick = { SiteBrowse.open(ctx, s) })
                }
            }
        }
    }
}


@Composable
private fun ModeWithLog(
    vm: AppViewModel,
    s: UiState,
    ctx: Context,
    modeKey: String,
    title: String,
    live: Boolean,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        if (!s.isVip && !s.isAdmin) {
            Text(
                "预览模式 · 开通 VIP 后才能操作",
                Modifier.fillMaxWidth().background(FireDesign.WarningSoft, FireDesign.ChipShape).padding(horizontal = 10.dp, vertical = 6.dp),
                color = FireDesign.Warning,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(6.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        Spacer(Modifier.height(6.dp))
        ModeLogPanel(
            modeKey = modeKey,
            modifier = Modifier.fillMaxWidth(),
            title = title,
            logs = s.modeLogs[modeKey] ?: emptyList(),
            live = live,
            onClear = { vm.clearLogs(modeKey) },
            onCopy = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("logs", vm.logsText(modeKey)))
                Toast.makeText(ctx, "已复制", Toast.LENGTH_SHORT).show()
            },
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ModePage(key: String, vm: AppViewModel, s: UiState) {
    when (key) {
        "synth" -> SynthPane(vm, s)
        "presale" -> PresalePane(vm, s)
        "nb_presale" -> NbPresalePane(vm, s)
        "nb_snipe" -> NbSnipePane(vm, s)
        "ib_presale" -> IbPresalePane(vm, s)
        "ib_snipe", "ib_batch" -> IbSnipePane(vm, s)
        "ib_sell" -> IbSellPane(vm, s)
        "ib_query" -> IbQueryPane(vm, s)
        "announce" -> AnnouncePane(vm, s)
        "buy" -> BuyPane(vm, s)
        "seg_snipe" -> SegmentSnipePane(vm, s)
        "recommend_lock" -> RecommendLockPane(vm, s)
        "push_watch", "market_push" -> MarketPushPane(vm, s)
        "price_alert" -> PriceAlertPane(vm, s)
        "announce_push" -> AnnouncePushPane(vm, s)
        "discover_push" -> DiscoverPushPane(vm, s)
        "sell" -> SellPane(vm, s)
        "precision" -> PrecisionPane(vm, s)
        "batch" -> BatchPane(vm, s)
        "sweep" -> SweepPane(vm, s)
        "holdings" -> HoldingsPane(vm, s)
        "query", "query_purchase", "query_consignment" -> QueryPane(vm, s)
        else -> AnnouncePane(vm, s)
    }
}

@Composable
private fun CategoryTabStrip(
    cats: List<FeatureCat>,
    selectedCat: String,
    onSelectCat: (String) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        cats.forEach { c ->
            val sel = selectedCat == c.key
            val textColor by animateColorAsState(
                targetValue = if (sel) Color.White else Color.White.copy(alpha = 0.55f),
                animationSpec = tween(160),
                label = "cat",
            )
            Column(
                Modifier
                    .weight(1f)
                    .clickable { onSelectCat(c.key) }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    c.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                    color = textColor,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .width(28.dp)
                        .height(2.dp)
                        .background(if (sel) Color.White else Color.Transparent, RoundedCornerShape(1.dp)),
                )
            }
        }
    }
}

@Composable
private fun FeatureChipStrip(
    tabs: List<TechTab>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val scroll = rememberScrollState()
    val selectedIndex = tabs.indexOfFirst { it.key == selected }.coerceAtLeast(0)
    LaunchedEffect(selectedIndex, tabs) {
        val target = (selectedIndex * 88).coerceIn(0, scroll.maxValue.coerceAtLeast(0))
        if (abs(scroll.value - target) > 48) scroll.scrollTo(target)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { t ->
            val sel = selected == t.key
            Text(
                t.label,
                Modifier
                    .clip(FireDesign.ChipShape)
                    .background(if (sel) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                    .clickable { onSelect(t.key) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                color = if (sel) Color.White else Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}

/** 主流顶栏 Tab：点一下内容立刻换；仅文字/下划线做短动画 */
@Composable
private fun PlatformSwitcher(platform: String, onSelect: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("ibox" to "iBox", "newbee" to "NewBee", "ibpro" to "ibPro").forEach { (key, label) ->
            val sel = platform == key
            Text(
                label,
                Modifier
                    .weight(1f)
                    .clip(FireDesign.ChipShape)
                    .background(if (sel) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { onSelect(key) }
                    .padding(vertical = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                color = if (sel) Color.White else Color.White.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun ModeTabStrip(tabs: List<TechTab>, selected: String, onSelect: (String) -> Unit) {
    val scroll = rememberScrollState()
    val selectedIndex = tabs.indexOfFirst { it.key == selected }.coerceAtLeast(0)
    LaunchedEffect(selectedIndex, tabs) {
        val target = (selectedIndex * 70).coerceIn(0, scroll.maxValue.coerceAtLeast(0))
        if (abs(scroll.value - target) > 48) scroll.scrollTo(target)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)
            .padding(start = 6.dp, end = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        tabs.forEach { t ->
            val sel = selected == t.key
            val textColor by animateColorAsState(
                targetValue = if (sel) Color.White else Color.White.copy(alpha = 0.55f),
                animationSpec = tween(160),
                label = "tab",
            )
            Column(
                Modifier
                    .clickable { onSelect(t.key) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        t.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                        color = textColor,
                    )
                    if (t.isNew) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "新",
                            Modifier.background(FireDesign.Danger, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .width(22.dp)
                        .height(2.dp)
                        .background(if (sel) Color.White else Color.Transparent, RoundedCornerShape(1.dp)),
                )
            }
        }
    }
}

@Composable
private fun PaneCaption(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ModeLogPanel(
    modeKey: String,
    modifier: Modifier = Modifier,
    title: String,
    logs: List<String>,
    onClear: () -> Unit,
    onCopy: () -> Unit,
    live: Boolean = false,
) {
    var expanded by remember(modeKey) { mutableStateOf(false) }
    val latest = logs.firstOrNull().orEmpty()
    val scroll = rememberScrollState()
    // 运行中默认展开；用户仍可手动收起
    LaunchedEffect(modeKey, live) {
        if (live) expanded = true
    }
    LaunchedEffect(modeKey, expanded, logs.firstOrNull()) {
        if (expanded && logs.isNotEmpty()) scroll.scrollTo(0)
    }
    Card(
        modifier
            .fillMaxWidth()
            .then(if (expanded) Modifier.shadow(6.dp, FireDesign.CardShape) else Modifier),
        shape = FireDesign.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(if (expanded) 4.dp else 0.dp),
        border = BorderStroke(1.dp, FireDesign.BorderSubtle),
    ) {
        Column(Modifier.padding(horizontal = FireDesign.CardPad, vertical = 8.dp).fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title.ifBlank { "日志" }, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(8.dp))
                Text("${logs.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (live) {
                    Spacer(Modifier.width(6.dp))
                    Text("LIVE", style = MaterialTheme.typography.labelSmall, color = FireDesign.Danger, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
                if (expanded) {
                    IconButton(onClick = onCopy, enabled = logs.isNotEmpty(), modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Share, "复制", Modifier.size(18.dp))
                    }
                    IconButton(onClick = onClear, enabled = logs.isNotEmpty(), modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Delete, "清除", Modifier.size(18.dp))
                    }
                }
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (!expanded) {
                Text(
                    if (latest.isBlank()) "暂无日志 · 点此展开" else latest,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (latest.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else FireDesign.LogText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clickable { expanded = true },
                )
            } else {
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = FireDesign.BorderSubtle)
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 160.dp)
                        .background(FireDesign.SurfaceMuted, FireDesign.FieldShape)
                        .padding(8.dp),
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            "暂无日志",
                            Modifier.align(Alignment.Center),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else SelectionContainer {
                        Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                            logs.forEach { line ->
                                val color = when {
                                    line.contains("失败") || line.contains("错误") || line.contains("放弃") -> FireDesign.LogErr
                                    line.contains("成功") || line.contains("锁定成功") || line.contains("扣次成功") -> FireDesign.LogOk
                                    line.contains("支付直达") || line.contains("查挂单结果") || line.contains("价位分布") -> Color(0xFF2563EB)
                                    else -> FireDesign.LogText
                                }
                                ClickableLogLine(line, color)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IboxLoginScreen(vm: AppViewModel, s: UiState) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("登录 iBox", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("使用手机号 + 验证码登录开火账号", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!s.isVip && !s.isAdmin) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)), shape = FireDesign.BtnShape) {
                Text("预览模式 · 可浏览界面，开通 VIP 后才能登录操作", Modifier.padding(10.dp), color = Color(0xFF92400E), fontSize = 11.sp)
            }
        }
        IboxLoginCard(vm, s)
        TextButton(onClick = { vm.setTechMode("profile") }) { Text("去「我的」改代理 / 退出网站", fontSize = 12.sp) }
    }
}

@Composable
private fun QuotaBanner(q: QuotaInfo, label: String) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = FireDesign.WarningSoft),
        shape = FireDesign.FieldShape,
        border = BorderStroke(1.dp, FireDesign.Warning.copy(alpha = 0.2f)),
        elevation = CardDefaults.cardElevation(0.dp),
    ) {
        Text(
            if (q.unlimited) "不限次 · $label" else "今日${label}剩余 ${q.remaining} / ${q.limit} 次（每次启动计1次）",
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = FireDesign.Warning,
        )
    }
}

@Composable
private fun PickedBar(
    title: String,
    subtitle: String,
    running: Boolean,
    onExpand: () -> Unit,
    onClear: () -> Unit,
) {
    val ctx = LocalContext.current
    Card(
        Modifier.fillMaxWidth(),
        shape = FireDesign.FieldShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp),
        border = BorderStroke(1.dp, FireDesign.BorderSubtle),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).clickable(onClick = onExpand)) {
                Text("已选 · 点此更换", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 13.sp)
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp)
                }
            }
            IconButton(onClick = onExpand, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "展开列表", modifier = Modifier.size(18.dp))
            }
            TextButton(onClick = {
                if (running) Toast.makeText(ctx, "进行中请先停止", Toast.LENGTH_SHORT).show()
                else onClear()
            }) { Text("清除", fontSize = 12.sp) }
        }
    }
}

/** 抢合/抢购共用：紧凑列表容器 */
@Composable
private fun CompactPickList(
    modifier: Modifier = Modifier,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Card(
        modifier.fillMaxWidth(),
        shape = FireDesign.FieldShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp),
        border = BorderStroke(1.dp, FireDesign.BorderSubtle),
    ) {
        LazyColumn(modifier = Modifier.fillMaxSize(), content = content)
    }
}

@Composable
private fun CompactListRow(
    title: String,
    meta: String,
    onClick: () -> Unit,
    trailing: String? = null,
    showDivider: Boolean = true,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        meta,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 14.sp,
                    )
                }
            }
            if (!trailing.isNullOrBlank()) {
                Text(
                    trailing,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Icon(
                Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp).padding(start = 4.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                Modifier.padding(start = 12.dp),
                thickness = 0.5.dp,
                color = FireDesign.BorderSubtle,
            )
        }
    }
}

@Composable
private fun SynthPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    val selected = s.selected
    var listExpanded by remember { mutableStateOf(selected == null) }
    LaunchedEffect(selected?.id) {
        listExpanded = selected == null
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        QuotaBanner(s.synthQuota, "抢合")
        Text("对齐网站 3.0.13 · submit→task→confirm · 纯本地 / 本机+易代理(抽20全活上)", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return }

        if (selected != null && !listExpanded) {
            PickedBar(
                title = selected.name,
                subtitle = "#${selected.id}" + if (selected.startTime.isNotBlank()) " · ${selected.startTime}" else "",
                running = s.synthRunning,
                onExpand = { listExpanded = true },
                onClear = { vm.clearSynthSelection() },
            )
        } else {
            OutlinedTextField(
                s.search, { v -> vm.update { search = v } },
                label = { Text("搜索活动") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
                textStyle = TextStyle(fontSize = 13.sp),
                trailingIcon = { IconButton(onClick = { vm.refreshActivities(s.search) }) { Icon(Icons.Filled.Refresh, "刷新") } },
            )
            Text(
                if (selected == null) "选择活动后列表自动收起 · ${s.activities.size} 条" else "点选更换 · ${s.activities.size} 条",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CompactPickList(
                modifier = if (selected == null) Modifier.weight(1f) else Modifier.heightIn(max = 200.dp),
            ) {
                items(s.activities.size, key = { s.activities[it].id }) { i ->
                    val a = s.activities[i]
                    CompactListRow(
                        title = a.name,
                        meta = "#${a.id}" + if (a.startTime.isNotBlank()) " · ${a.startTime}" else "",
                        onClick = { vm.selectActivity(a) },
                        showDivider = i < s.activities.lastIndex,
                    )
                }
            }
            if (selected != null) {
                TextButton(onClick = { listExpanded = false }, modifier = Modifier.align(Alignment.End)) {
                    Text("收起列表", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (selected != null) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (s.busyMsg.isNotEmpty()) Text(s.busyMsg, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                if (s.channels.isNotEmpty()) {
                    SectionCard("通道") {
                        s.channels.forEach { ch -> SelectableRow(ch.name.ifEmpty { "通道 ${ch.id}" }, s.channelId == ch.id) { vm.selectChannel(ch.id) } }
                    }
                }
                if (s.materials.isNotEmpty()) {
                    SectionCard("材料") {
                        s.materials.forEach { m ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = m.albumId in s.checkedAlbums, onCheckedChange = { checked ->
                                    vm.update {
                                        val set = checkedAlbums.toMutableSet()
                                        if (checked) set.add(m.albumId) else set.remove(m.albumId)
                                        checkedAlbums = set
                                    }
                                })
                                Text("${m.name} (${m.albumId})", fontSize = 12.sp)
                            }
                        }
                    }
                }
                SectionCard("开火时间") {
                    TimeWheelPicker(s.fireH, s.fireM, s.fireS, { h -> vm.update { fireH = h } }, { m -> vm.update { fireM = m } }, { sec -> vm.update { fireS = sec } })
                }
                SectionCard("模式") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = s.synthRoute == "direct",
                            onClick = { vm.update { synthRoute = "direct" }; vm.persist() },
                            label = { Text("纯本地") },
                        )
                        FilterChip(
                            selected = s.synthRoute == "proxy",
                            onClick = { vm.update { synthRoute = "proxy" }; vm.persist() },
                            label = { Text("本地+易代理") },
                        )
                    }
                    if (s.synthRoute == "proxy") {
                        Text(
                            "先抽${com.ibox.fire.proxy.ProxyPool.SYNTH_EXTRACT_N}条易代理，存活全上+本机并发；到点只开火不抽",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        FilterChip(
                            selected = s.synthBatchChunk == 0 && s.synthAllowBatch,
                            onClick = { vm.update { synthAllowBatch = true; synthBatchChunk = 0 }; vm.persist() },
                            label = { Text("可批量") },
                        )
                        FilterChip(
                            selected = s.synthBatchChunk == 10,
                            onClick = { vm.update { synthAllowBatch = true; synthBatchChunk = 10 }; vm.persist() },
                            label = { Text("每次10") },
                        )
                        FilterChip(
                            selected = s.synthBatchChunk == 1 || (s.synthBatchChunk == 0 && !s.synthAllowBatch),
                            onClick = { vm.update { synthAllowBatch = false; synthBatchChunk = 1 }; vm.persist() },
                            label = { Text("每次1次") },
                        )
                    }
                }
                SectionCard("参数") {
                    OutlinedTextField(s.qty, { v -> vm.update { qty = v } }, label = { Text("数量") }, modifier = Modifier.width(120.dp), singleLine = true, shape = FireDesign.FieldShape)
                    Text(
                        if (s.synthRoute == "proxy") "提前 0.8s · 不限时 · 本机+易代理11路0间隔"
                        else "提前 0.8s · 不限时 · 本机直连0间隔",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // VIP/次数够即可开火；本机与易代理都可点（扣额规则相同）
                val canFire = (s.isVip || s.isAdmin) && (s.synthQuota.unlimited || s.synthQuota.remaining > 0)
                if (s.synthRunning) {
                    Button(onClick = { vm.stopFire(ctx, "synth") }, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger)) { Text("停止抢合", fontSize = 13.sp) }
                } else {
                    Button(onClick = { vm.startFire(ctx) }, enabled = canFire, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                        val batch = when {
                            s.synthBatchChunk == 10 -> "每次10"
                            s.synthAllowBatch && s.synthBatchChunk == 0 -> "批量"
                            else -> "每次1"
                        }
                        val route = if (s.synthRoute == "proxy") "本机+易代理" else "纯本地"
                        Text("开始抢合（$route · 数量${s.qty} · $batch）", fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun IboxLoginCard(vm: AppViewModel, s: UiState) {
    var showToken by remember { mutableStateOf(false) }
    val gt4Launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        Geetest4Activity.Companion.Contract(),
    ) { outcome ->
        when (outcome) {
            is Geetest4Activity.Companion.Outcome.Ok -> vm.sendSmsAfterGeetest(outcome.ticket)
            is Geetest4Activity.Companion.Outcome.Cancelled -> vm.sendSmsAfterGeetest(null)
            is Geetest4Activity.Companion.Outcome.Err -> {
                vm.update { loginErr = outcome.message; smsLoading = false }
            }
        }
    }
    AppCard {
        Text("登录 iBox（开火账号）", style = MaterialTheme.typography.titleSmall)
        Text(
            "先选验证方式再获取短信；请用本页发出的验证码登录。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val localSelected = s.smsCaptchaMode != "auto"
            OutlinedButton(
                onClick = { vm.setSmsCaptchaMode("local") },
                modifier = Modifier.weight(1f).height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
                border = BorderStroke(
                    1.dp,
                    if (localSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Text(
                    "本地验证",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (localSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            OutlinedButton(
                onClick = { vm.setSmsCaptchaMode("auto") },
                modifier = Modifier.weight(1f).height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
                border = BorderStroke(
                    1.dp,
                    if (!localSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Text(
                    "自动发送验证",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (!localSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Text(
            if (s.smsCaptchaMode == "auto") {
                "收不到短信时用：服务端自动过验证后发码"
            } else {
                "本机弹出极验，通过后再发短信"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(s.phone, { v -> vm.update { phone = v } }, label = { Text("手机号") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(s.code, { v -> vm.update { code = v } }, label = { Text("验证码") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = {
                val phone = s.phone.filter { !it.isWhitespace() }
                if (phone.length < 11) {
                    vm.update { loginErr = "请输入手机号" }
                    return@OutlinedButton
                }
                if (vm.sendSms()) {
                    gt4Launcher.launch(Unit)
                }
            },
            enabled = !s.smsLoading,
            modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
            shape = FireDesign.BtnShape,
        ) {
            Text(
                when {
                    !s.smsLoading -> "获取验证码"
                    s.smsCaptchaMode == "auto" -> "自动发送中…"
                    else -> "请完成本地验证…"
                },
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (s.smsSent) Text("验证码已发送", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
        if (s.loginErr.isNotEmpty()) Text(s.loginErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        PrimaryButton(text = if (s.loginLoading) "登录中…" else "登录 iBox", onClick = { vm.loginSms() }, enabled = !s.loginLoading)
        TextButton(onClick = { showToken = !showToken }) { Text(if (showToken) "收起 Token" else "Token 登录", style = MaterialTheme.typography.labelMedium) }
        if (showToken) {
            OutlinedTextField(s.tokenInput, { v -> vm.update { tokenInput = v } }, label = { Text("JWT") }, modifier = Modifier.fillMaxWidth(), shape = FireDesign.FieldShape, textStyle = MaterialTheme.typography.bodySmall)
            FilledTonalButton(onClick = { vm.loginToken() }, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape) {
                Text("验证 Token", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun PresalePane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    val item = s.presaleSelected
    var listExpanded by remember { mutableStateOf(item == null) }
    LaunchedEffect(item?.saleId) {
        listExpanded = item == null
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        QuotaBanner(s.presaleQuota, "抢购")
        Text(
            "本地开火 · 网站解极验${if (s.presaleAutoPay) " · 自动支付" else ""}",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return }

        if (item != null && !listExpanded) {
            PickedBar(
                title = item.name,
                subtitle = "¥${item.price} · #${item.saleId}" + formatPresaleTime(item.startTime).let { if (it.isBlank()) "" else " · $it" },
                running = s.presaleRunning,
                onExpand = { listExpanded = true },
                onClear = { vm.clearPresaleSelection() },
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (item == null) "选择发售后列表自动收起 · ${s.presaleItems.size} 条" else "点选更换 · ${s.presaleItems.size} 条",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.refreshPresaleList() }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                }
            }
            CompactPickList(
                modifier = if (item == null) Modifier.weight(1f) else Modifier.heightIn(max = 200.dp),
            ) {
                items(s.presaleItems.size, key = { s.presaleItems[it].saleId }) { i ->
                    val p = s.presaleItems[i]
                    val tip = formatPresaleTime(p.startTime)
                    CompactListRow(
                        title = p.name,
                        meta = "#${p.saleId}" + if (tip.isNotBlank()) " · $tip" else "",
                        trailing = "¥${p.price}",
                        onClick = { vm.selectPresale(p) },
                        showDivider = i < s.presaleItems.lastIndex,
                    )
                }
            }
            if (item != null) {
                TextButton(onClick = { listExpanded = false }, modifier = Modifier.align(Alignment.End)) {
                    Text("收起列表", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (item != null) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionCard("开火时间") {
                    TimeWheelPicker(s.fireH, s.fireM, s.fireS, { h -> vm.update { fireH = h } }, { m -> vm.update { fireM = m } }, { sec -> vm.update { fireS = sec } })
                }
                SectionCard("支付") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = s.presaleAutoPay, onCheckedChange = { checked -> vm.update { presaleAutoPay = checked } })
                        Text("自动支付（汇付钱包）", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (s.presaleAutoPay) {
                        OutlinedTextField(
                            s.consignPwd,
                            { v -> vm.update { consignPwd = v } },
                            label = { Text("支付密码") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = FireDesign.FieldShape,
                            textStyle = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                val can = (s.isVip || s.isAdmin) && (s.presaleQuota.unlimited || s.presaleQuota.remaining > 0)
                if (s.presaleRunning) {
                    Button(onClick = { vm.stopFire(ctx, "presale") }, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger)) { Text("停止抢购", fontSize = 13.sp) }
                } else {
                    Button(onClick = { vm.startPresaleLocal(ctx) }, enabled = can, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text("开始抢购（本地）", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun NbLoginCard(vm: AppViewModel, s: UiState) {
    var showToken by remember { mutableStateOf(false) }
    AppCard {
        Text("登录 NewBee", style = MaterialTheme.typography.titleSmall)
        Text("密码登录走网站 OCR；也可用 Token", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            s.nbMobileInput, { v -> vm.update { nbMobileInput = v } },
            label = { Text("手机号") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            shape = FireDesign.FieldShape, textStyle = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            s.nbPassInput, { v -> vm.update { nbPassInput = v } },
            label = { Text("密码") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            shape = FireDesign.FieldShape, textStyle = MaterialTheme.typography.bodyMedium,
        )
        if (s.nbLoginErr.isNotEmpty()) {
            Text(s.nbLoginErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        PrimaryButton(
            text = if (s.nbLoginLoading) "登录中…" else "登录 NewBee",
            onClick = { vm.nbLoginByPassword() },
            enabled = !s.nbLoginLoading,
        )
        TextButton(onClick = { showToken = !showToken }) {
            Text(if (showToken) "收起 Token" else "Token 登录", style = MaterialTheme.typography.labelMedium)
        }
        if (showToken) {
            OutlinedTextField(
                s.nbTokenInput, { v -> vm.update { nbTokenInput = v } },
                label = { Text("NewBee Token") }, modifier = Modifier.fillMaxWidth(),
                shape = FireDesign.FieldShape, textStyle = MaterialTheme.typography.bodySmall,
            )
            FilledTonalButton(
                onClick = { vm.nbLoginByToken() },
                modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
            ) { Text("保存 Token", style = MaterialTheme.typography.labelMedium) }
        }
    }
}


@Composable
private fun NbSynthPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    val item = s.nbSynthSelected
    var listExpanded by remember { mutableStateOf(item == null) }
    LaunchedEffect(item?.id) { listExpanded = item == null }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "提前0.8s · 本机+易代理抽10=11路并发0间隔 · 材料自动选取",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.nbLoggedIn) {
            NbLoginCard(vm, s)
            return
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ModeChip(Modifier.weight(1f), "限时", s.nbSynthBfType == 0) {
                vm.update { nbSynthBfType = 0 }
                vm.refreshNbSynthList()
            }
            ModeChip(Modifier.weight(1f), "常驻", s.nbSynthBfType == 1) {
                vm.update { nbSynthBfType = 1 }
                vm.refreshNbSynthList()
            }
        }

        if (item != null && !listExpanded) {
            PickedBar(
                title = item.name,
                subtitle = "ID ${item.id}" +
                    (if (item.code.isNotBlank()) " · ${item.code}" else "") +
                    (if (item.startTime.isNotBlank()) " · ${item.startTime}" else ""),
                running = s.nbSynthRunning,
                onExpand = { listExpanded = true },
                onClear = { vm.clearNbSynthSelection() },
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    s.nbSynthSearch,
                    { v -> vm.update { nbSynthSearch = v } },
                    label = { Text("搜索") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = FireDesign.FieldShape,
                    textStyle = MaterialTheme.typography.bodySmall,
                )
                IconButton(onClick = { vm.refreshNbSynthList() }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                }
            }
            Text(
                if (item == null) "选择活动 · ${s.nbSynthItems.size} 条" else "点选更换 · ${s.nbSynthItems.size} 条",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CompactPickList(
                modifier = if (item == null) Modifier.weight(1f) else Modifier.heightIn(max = 200.dp),
            ) {
                items(s.nbSynthItems.size, key = { s.nbSynthItems[it].id }) { i ->
                    val p = s.nbSynthItems[i]
                    CompactListRow(
                        title = p.name,
                        meta = "ID ${p.id}" + if (p.startTime.isNotBlank()) " · ${p.startTime}" else "",
                        trailing = if (p.code.isNotBlank()) p.code.take(8) else null,
                        onClick = { vm.selectNbSynth(p) },
                        showDivider = i < s.nbSynthItems.lastIndex,
                    )
                }
            }
            if (item != null) {
                TextButton(onClick = { listExpanded = false }, modifier = Modifier.align(Alignment.End)) {
                    Text("收起列表", fontSize = 11.sp)
                }
            }
        }

        if (item != null) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (s.nbSynthMaterials.isNotEmpty()) {
                    SectionCard("材料（开火时自动选取）") {
                        s.nbSynthMaterials.forEach { m ->
                            Text(
                                "${m.name} · 需${m.need} · 持有${m.owned}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                SectionCard("开火时间") {
                    TimeWheelPicker(
                        s.fireH, s.fireM, s.fireS,
                        { h -> vm.update { fireH = h } },
                        { m -> vm.update { fireM = m } },
                        { sec -> vm.update { fireS = sec } },
                    )
                }
                SectionCard("参数") {
                    OutlinedTextField(
                        s.qty, { v -> vm.update { qty = v } },
                        label = { Text("数量") }, modifier = Modifier.width(88.dp),
                        singleLine = true, shape = FireDesign.FieldShape,
                    )
                    Text(
                        "本机+易代理抽${com.ibox.fire.proxy.ProxyPool.SYNTH_EXTRACT_N} · 提前0.8s · 不限时手动停",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val can = s.isVip || s.isAdmin
                if (s.nbSynthRunning) {
                    Button(
                        onClick = { vm.stopFire(ctx, "nb_synth") },
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                    ) { Text("停止 NB 抢合", fontSize = 13.sp) }
                } else {
                    Button(
                        onClick = { vm.startNbSynthLocal(ctx, immediate = false) },
                        enabled = can,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) {
                        Text("定时抢合（提前0.8s · 本机+易代理）", fontSize = 13.sp)
                    }
                    FilledTonalButton(
                        onClick = { vm.startNbSynthLocal(ctx, immediate = true) },
                        enabled = can,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                    ) { Text("立即开火", style = MaterialTheme.typography.labelMedium) }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun NbPresalePane(vm: AppViewModel, s: UiState) {

    val ctx = LocalContext.current
    val item = s.nbPresaleSelected
    var listExpanded by remember { mutableStateOf(item == null) }
    LaunchedEffect(item?.pid) { listExpanded = item == null }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "高峰1分钟高并发 → 单线程300ms拖尾 → 代理耗尽补抽 → 最长20分钟${if (s.nbPresaleAutoPay) " · 自动支付" else ""}",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.nbLoggedIn) {
            NbLoginCard(vm, s)
            return
        }

        if (item != null && !listExpanded) {
            PickedBar(
                title = item.name,
                subtitle = "¥${item.price} · pid ${item.pid}" +
                    formatPresaleTime(item.startTime).let { if (it.isBlank()) "" else " · $it" },
                running = s.nbPresaleRunning,
                onExpand = { listExpanded = true },
                onClear = { vm.clearNbPresaleSelection() },
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (item == null) "选择首发 · ${s.nbPresaleItems.size} 条" else "点选更换 · ${s.nbPresaleItems.size} 条",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.refreshNbPresaleList() }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                }
            }
            CompactPickList(
                modifier = if (item == null) Modifier.weight(1f) else Modifier.heightIn(max = 200.dp),
            ) {
                items(s.nbPresaleItems.size, key = { s.nbPresaleItems[it].pid }) { i ->
                    val p = s.nbPresaleItems[i]
                    val tip = formatPresaleTime(p.startTime)
                    CompactListRow(
                        title = p.name,
                        meta = "pid ${p.pid}" + if (tip.isNotBlank()) " · $tip" else "",
                        trailing = "¥${p.price}",
                        onClick = { vm.selectNbPresale(p) },
                        showDivider = i < s.nbPresaleItems.lastIndex,
                    )
                }
            }
            if (item != null) {
                TextButton(onClick = { listExpanded = false }, modifier = Modifier.align(Alignment.End)) {
                    Text("收起列表", fontSize = 11.sp)
                }
            }
        }

        if (item != null) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionCard("开火时间") {
                    TimeWheelPicker(
                        s.fireH, s.fireM, s.fireS,
                        { h -> vm.update { fireH = h } },
                        { m -> vm.update { fireM = m } },
                        { sec -> vm.update { fireS = sec } },
                    )
                }
                SectionCard("参数") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            s.qty, { v -> vm.update { qty = v } },
                            label = { Text("数量") }, modifier = Modifier.width(88.dp),
                            singleLine = true, shape = FireDesign.FieldShape,
                        )
                        WorkerPicker(s.workers) { w ->
                            vm.update { workers = w }
                            vm.persist()
                        }
                    }
                    Text(
                        "限购 ${item.limit ?: "-"} · 提前3s · 高峰${s.workers}线程0间隔60s · 其后单线程300ms · 最长20min",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SectionCard("支付") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = s.nbPresaleAutoPay,
                            onCheckedChange = { checked -> vm.update { nbPresaleAutoPay = checked } },
                        )
                        Text("自动支付（汇付）", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (s.nbPresaleAutoPay) {
                        OutlinedTextField(
                            s.nbPresalePayPwd,
                            { v -> vm.update { nbPresalePayPwd = v } },
                            label = { Text("支付密码") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = FireDesign.FieldShape,
                            textStyle = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                val can = s.isVip || s.isAdmin
                if (s.nbPresaleRunning) {
                    Button(
                        onClick = { vm.stopFire(ctx, "nb_presale") },
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                    ) { Text("停止 NB 抢购", fontSize = 13.sp) }
                } else {
                    Button(
                        onClick = { vm.startNbPresaleLocal(ctx) },
                        enabled = can,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) {
                        Text("开始 NB 抢购（高峰${s.workers}线程×1min → 单线程拖尾）", fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun NbSnipePane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "本地开火 · 对齐网页：盯盘地板 → fast/batch/cross · 间隔1–2s${if (s.nbSnipeAutoPay) " · 自动支付" else ""}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            !s.nbLoggedIn -> NbLoginCard(vm, s)
            s.nbSnipePid <= 0 -> NbProductSearchBox(
                modifier = Modifier.weight(1f),
                query = s.nbSnipeSearch,
                hits = s.nbSnipeHits,
                onQuery = { vm.searchNbSnipe(it) },
                onPick = { vm.pickNbSnipe(it) },
            )
            else -> Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.nbSnipeName, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("PID ${s.nbSnipePid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.clearNbSnipeSelection() }) { Text("重选", fontSize = 12.sp) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ModeChip(Modifier.weight(1f), "快捷", s.nbSnipeMode == "fast") {
                        vm.update { nbSnipeMode = "fast" }
                    }
                    ModeChip(Modifier.weight(1f), "批量", s.nbSnipeMode == "batch") {
                        vm.update { nbSnipeMode = "batch" }
                    }
                    ModeChip(Modifier.weight(1f), "交叉", s.nbSnipeMode == "cross") {
                        vm.update { nbSnipeMode = "cross" }
                    }
                }
                Text(
                    when (s.nbSnipeMode) {
                        "fast" -> "快捷：地板达标后 fastBuy，间隔 1s"
                        "batch" -> "批量：batchBuy（汇付140），间隔 2s"
                        else -> "交叉：批量→快捷→快捷→批量…，间隔 1s"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        s.nbSnipePrice,
                        { v -> vm.update { nbSnipePrice = v } },
                        label = { Text("目标价 ≤¥") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                    OutlinedTextField(
                        s.nbSnipeQty,
                        { v -> vm.update { nbSnipeQty = v } },
                        label = { Text("数量") },
                        modifier = Modifier.width(88.dp),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = s.nbSnipeAutoPay,
                        onCheckedChange = { checked -> vm.update { nbSnipeAutoPay = checked } },
                    )
                    Text("自动支付（汇付）", style = MaterialTheme.typography.bodyMedium)
                }
                if (s.nbSnipeAutoPay) {
                    OutlinedTextField(
                        s.nbSnipePayPwd,
                        { v -> vm.update { nbSnipePayPwd = v } },
                        label = { Text("支付密码") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                }
                val can = s.isVip || s.isAdmin
                if (s.nbSnipeRunning) {
                    Button(
                        onClick = { vm.stopFire(ctx, "nb_snipe") },
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                    ) { Text("停止 NB 捡漏", fontSize = 13.sp) }
                } else {
                    Button(
                        onClick = { vm.startNbSnipeLocal(ctx) },
                        enabled = can,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) { Text("开始捡漏（本地）", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun IbLoginCard(vm: AppViewModel, s: UiState) {
    var showToken by remember { mutableStateOf(false) }
    AppCard {
        Text("登录 ibPro", style = MaterialTheme.typography.titleSmall)
        Text("账号密码直连 api.iboxart.cn；也可用 Token", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            s.ibAccountInput, { v -> vm.update { ibAccountInput = v } },
            label = { Text("账号/手机号") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            shape = FireDesign.FieldShape, textStyle = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            s.ibPassInput, { v -> vm.update { ibPassInput = v } },
            label = { Text("密码") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            shape = FireDesign.FieldShape, textStyle = MaterialTheme.typography.bodyMedium,
        )
        if (s.ibLoginErr.isNotEmpty()) {
            Text(s.ibLoginErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        PrimaryButton(
            text = if (s.ibLoginLoading) "登录中…" else "登录 ibPro",
            onClick = { vm.ibLoginByPassword() },
            enabled = !s.ibLoginLoading,
        )
        TextButton(onClick = { showToken = !showToken }) {
            Text(if (showToken) "收起 Token" else "Token 登录", style = MaterialTheme.typography.labelMedium)
        }
        if (showToken) {
            OutlinedTextField(
                s.ibTokenInput, { v -> vm.update { ibTokenInput = v } },
                label = { Text("ibPro Token") }, modifier = Modifier.fillMaxWidth(),
                shape = FireDesign.FieldShape, textStyle = MaterialTheme.typography.bodySmall,
            )
            FilledTonalButton(
                onClick = { vm.ibLoginByToken() },
                modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
            ) { Text("保存 Token", style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun IbRouteRow(vm: AppViewModel, s: UiState) {
    SectionCard("线路") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = s.ibRoute == "direct",
                onClick = { vm.update { ibRoute = "direct" }; vm.persist() },
                label = { Text("纯本机") },
            )
            FilterChip(
                selected = s.ibRoute == "proxy",
                onClick = { vm.update { ibRoute = "proxy" }; vm.persist() },
                label = { Text("本机+易代理") },
            )
        }
        Text(
            if (s.ibRoute == "proxy") "到点抽易代理，本机+存活代理并发下单"
            else "仅本机直连 api.iboxart.cn",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun IbPresalePane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    val item = s.ibPresaleSelected
    var listExpanded by remember { mutableStateOf(item == null) }
    LaunchedEffect(item?.id) { listExpanded = item == null }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "提前0.8s · CreateOrder 多路并发 · ${if (s.ibRoute == "proxy") "本机+易代理" else "纯本机"}${if (s.ibPresaleAutoPay) " · 自动支付" else ""}",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.ibLoggedIn) {
            IbLoginCard(vm, s)
        } else {
        if (item != null && !listExpanded) {
            PickedBar(
                title = item.name,
                subtitle = "¥${item.price} · id ${item.id}" +
                    (if (item.batchId > 0) " · batch ${item.batchId}" else " · 无batch") +
                    formatPresaleTime(item.startTime).let { if (it.isBlank()) "" else " · $it" },
                running = s.ibPresaleRunning,
                onExpand = { listExpanded = true },
                onClear = { vm.clearIbPresaleSelection() },
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (item == null) "选择发售 · ${s.ibPresaleItems.size} 条" else "点选更换 · ${s.ibPresaleItems.size} 条",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.refreshIbPresaleList() }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                }
            }
            CompactPickList(
                modifier = if (item == null) Modifier.weight(1f) else Modifier.heightIn(max = 200.dp),
            ) {
                items(s.ibPresaleItems.size, key = { s.ibPresaleItems[it].id }) { i ->
                    val p = s.ibPresaleItems[i]
                    val tip = formatPresaleTime(p.startTime)
                    CompactListRow(
                        title = p.name,
                        meta = "id ${p.id}" +
                            (if (p.batchId > 0) " · b${p.batchId}" else " · 无batch") +
                            if (tip.isNotBlank()) " · $tip" else "",
                        trailing = "¥${p.price}",
                        onClick = { vm.selectIbPresale(p) },
                        showDivider = i < s.ibPresaleItems.lastIndex,
                    )
                }
            }
            if (item != null) {
                TextButton(onClick = { listExpanded = false }, modifier = Modifier.align(Alignment.End)) {
                    Text("收起列表", fontSize = 11.sp)
                }
            }
        }

        if (item != null) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IbRouteRow(vm, s)
                SectionCard("开火时间") {
                    TimeWheelPicker(
                        s.fireH, s.fireM, s.fireS,
                        { h -> vm.update { fireH = h } },
                        { m -> vm.update { fireM = m } },
                        { sec -> vm.update { fireS = sec } },
                    )
                }
                SectionCard("参数") {
                    OutlinedTextField(
                        s.qty, { v -> vm.update { qty = v } },
                        label = { Text("数量") }, modifier = Modifier.width(88.dp),
                        singleLine = true, shape = FireDesign.FieldShape,
                    )
                    Text("提前 0.8s · 不限时(手动停)", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SectionCard("支付") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = s.ibPresaleAutoPay,
                            onCheckedChange = { checked -> vm.update { ibPresaleAutoPay = checked } },
                        )
                        Text("自动支付（汇付）", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (s.ibPresaleAutoPay) {
                        OutlinedTextField(
                            s.ibPresalePayPwd,
                            { v -> vm.update { ibPresalePayPwd = v } },
                            label = { Text("支付密码") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = FireDesign.FieldShape,
                            textStyle = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                val can = s.isVip || s.isAdmin
                if (s.ibPresaleRunning) {
                    Button(
                        onClick = { vm.stopFire(ctx, "ib_presale") },
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                    ) { Text("停止 ibPro 抢购", fontSize = 13.sp) }
                } else {
                    Button(
                        onClick = { vm.startIbPresaleLocal(ctx) },
                        enabled = can,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) {
                        Text(
                            if (s.ibRoute == "proxy") "开始抢购（本机+易代理）" else "开始抢购（纯本机）",
                            fontSize = 13.sp,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        } // ibLoggedIn
    }
}

@Composable
private fun IbBatchPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "官方 batchBuy 直打 · 跳过盯盘 · 默认间隔 250ms · ${if (s.ibRoute == "proxy") "本机+易代理" else "纯本机"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            !s.ibLoggedIn -> IbLoginCard(vm, s)
            s.ibSnipeGid <= 0 -> IbProductSearchBox(
                modifier = Modifier.weight(1f),
                query = s.ibSnipeSearch,
                hits = s.ibSnipeHits,
                onQuery = { vm.searchIbSnipe(it) },
                onPick = { vm.pickIbSnipe(it) },
            )
            else -> Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.ibSnipeName, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("ID ${s.ibSnipeGid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.clearIbSnipeSelection() }) { Text("重选", fontSize = 12.sp) }
                }
                IbRouteRow(vm, s)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        s.ibBatchPrice.ifBlank { s.ibSnipePrice },
                        { v -> vm.update { ibBatchPrice = v } },
                        label = { Text("最高价 ≤¥") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                    OutlinedTextField(
                        s.ibBatchQty,
                        { v -> vm.update { ibBatchQty = v } },
                        label = { Text("数量") },
                        modifier = Modifier.width(88.dp),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                }
                OutlinedTextField(
                    s.ibBatchIntervalMs,
                    { v -> vm.update { ibBatchIntervalMs = v } },
                    label = { Text("间隔 ms（建议 200–400）") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = FireDesign.FieldShape,
                    textStyle = TextStyle(fontSize = 13.sp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = s.ibBatchAutoPay,
                        onCheckedChange = { checked -> vm.update { ibBatchAutoPay = checked } },
                    )
                    Text("自动支付（汇付）", style = MaterialTheme.typography.bodyMedium)
                }
                if (s.ibBatchAutoPay) {
                    OutlinedTextField(
                        s.ibBatchPayPwd,
                        { v -> vm.update { ibBatchPayPwd = v } },
                        label = { Text("支付密码") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                }
                val can = s.isVip || s.isAdmin
                if (s.ibBatchRunning) {
                    Button(
                        onClick = { vm.stopFire(ctx, "ib_batch") },
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                    ) { Text("停止批量购买", fontSize = 13.sp) }
                } else {
                    Button(
                        onClick = { vm.startIbBatchLocal(ctx) },
                        enabled = can,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) {
                        Text(
                            if (s.ibRoute == "proxy") "开始极速批量（本机+易代理）" else "开始极速批量（纯本机）",
                            fontSize = 13.sp,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun IbSellPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "求购列表 → 锁仓 getSellCollectionInfo → sell · 对齐官方「以求购价售出」",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            !s.ibLoggedIn -> IbLoginCard(vm, s)
            s.ibSnipeGid <= 0 -> IbProductSearchBox(
                modifier = Modifier.weight(1f),
                query = s.ibSnipeSearch,
                hits = s.ibSnipeHits,
                onQuery = { vm.searchIbSnipe(it) },
                onPick = { vm.pickIbSnipe(it) },
            )
            else -> Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.ibSnipeName, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("ID ${s.ibSnipeGid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.clearIbSnipeSelection() }) { Text("重选", fontSize = 12.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        s.ibSellPrice,
                        { v -> vm.update { ibSellPrice = v } },
                        label = { Text("最低卖价 ≥¥") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                    OutlinedTextField(
                        s.ibSellQty,
                        { v -> vm.update { ibSellQty = v } },
                        label = { Text("数量") },
                        modifier = Modifier.width(88.dp),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                }
                OutlinedTextField(
                    s.ibSellPayPwd,
                    { v -> vm.update { ibSellPayPwd = v } },
                    label = { Text("支付密码（必填）") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = FireDesign.FieldShape,
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = s.ibSellTimed,
                        onCheckedChange = { checked -> vm.update { ibSellTimed = checked } },
                    )
                    Text("定时卖求购", style = MaterialTheme.typography.bodyMedium)
                }
                if (s.ibSellTimed) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            "%02d".format(s.ibSellFireH),
                            { v -> vm.update { ibSellFireH = v.toIntOrNull()?.coerceIn(0, 23) ?: 0 } },
                            label = { Text("时") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = FireDesign.FieldShape,
                            textStyle = TextStyle(fontSize = 13.sp),
                        )
                        OutlinedTextField(
                            "%02d".format(s.ibSellFireM),
                            { v -> vm.update { ibSellFireM = v.toIntOrNull()?.coerceIn(0, 59) ?: 0 } },
                            label = { Text("分") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = FireDesign.FieldShape,
                            textStyle = TextStyle(fontSize = 13.sp),
                        )
                        OutlinedTextField(
                            "%02d".format(s.ibSellFireS),
                            { v -> vm.update { ibSellFireS = v.toIntOrNull()?.coerceIn(0, 59) ?: 0 } },
                            label = { Text("秒") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = FireDesign.FieldShape,
                            textStyle = TextStyle(fontSize = 13.sp),
                        )
                    }
                }
                val can = s.isVip || s.isAdmin
                if (s.ibSellRunning) {
                    Button(
                        onClick = { vm.stopFire(ctx, "ib_sell") },
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                    ) { Text("停止卖求购", fontSize = 13.sp) }
                } else {
                    Button(
                        onClick = { vm.startIbSellLocal(ctx) },
                        enabled = can,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) { Text("开始卖求购（本地）", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun IbQueryPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "翻页 getMarketGoodsListByGoodsId · 汇总价位分布",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            !s.ibLoggedIn -> IbLoginCard(vm, s)
            s.ibSnipeGid <= 0 -> IbProductSearchBox(
                modifier = Modifier.weight(1f),
                query = s.ibSnipeSearch,
                hits = s.ibSnipeHits,
                onQuery = { vm.searchIbSnipe(it) },
                onPick = { vm.pickIbSnipe(it) },
            )
            else -> Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.ibSnipeName, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("ID ${s.ibSnipeGid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.clearIbSnipeSelection() }) { Text("重选", fontSize = 12.sp) }
                }
                OutlinedTextField(
                    s.ibQueryDepth,
                    { v -> vm.update { ibQueryDepth = v } },
                    label = { Text("扫描深度（条）") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = FireDesign.FieldShape,
                    textStyle = TextStyle(fontSize = 13.sp),
                )
                val can = s.isVip || s.isAdmin
                if (s.ibQueryRunning) {
                    Button(
                        onClick = { vm.stopFire(ctx, "ib_query") },
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                    ) { Text("停止查挂单", fontSize = 13.sp) }
                } else {
                    Button(
                        onClick = { vm.startIbQueryLocal(ctx) },
                        enabled = can,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) { Text("开始查挂单", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun IbSnipePane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "批量购买 · 本机直打 batchBuy · 跳过盯盘" +
                if (s.ibSnipeAutoPay) " · 自动支付" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            !s.ibLoggedIn -> IbLoginCard(vm, s)
            s.ibSnipeGid <= 0 -> IbProductSearchBox(
                modifier = Modifier.weight(1f),
                query = s.ibSnipeSearch,
                hits = s.ibSnipeHits,
                onQuery = { vm.searchIbSnipe(it) },
                onPick = { vm.pickIbSnipe(it) },
            )
            else -> Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.ibSnipeName, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("ID ${s.ibSnipeGid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.clearIbSnipeSelection() }) { Text("重选", fontSize = 12.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        s.ibSnipePrice,
                        { v -> vm.update { ibSnipePrice = v } },
                        label = { Text("最高价 ≤¥") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                    OutlinedTextField(
                        s.ibSnipeQty,
                        { v -> vm.update { ibSnipeQty = v } },
                        label = { Text("数量") },
                        modifier = Modifier.width(88.dp),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                }
                SegSliderRow(
                    label = "间隔",
                    valueLabel = "${s.ibSnipeIntervalMs} ms",
                    value = s.ibSnipeIntervalMs.toFloat(),
                    valueRange = 120f..2000f,
                    steps = 37, // 约 50ms 一档
                    enabled = !s.ibSnipeRunning,
                    onValueChange = { v ->
                        vm.update { ibSnipeIntervalMs = ((v / 50f).toInt() * 50).coerceIn(120, 2000) }
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = s.ibSnipeAutoPay,
                        onCheckedChange = { checked -> vm.update { ibSnipeAutoPay = checked } },
                    )
                    Text("自动支付（汇付）", style = MaterialTheme.typography.bodyMedium)
                }
                if (s.ibSnipeAutoPay) {
                    OutlinedTextField(
                        s.ibSnipePayPwd,
                        { v -> vm.update { ibSnipePayPwd = v } },
                        label = { Text("支付密码") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                }
                val can = s.isVip || s.isAdmin
                if (s.ibSnipeRunning) {
                    Button(
                        onClick = { vm.stopFire(ctx, "ib_snipe") },
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                    ) { Text("停止批量购买", fontSize = 13.sp) }
                } else {
                    Button(
                        onClick = { vm.startIbSnipeLocal(ctx) },
                        enabled = can,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) { Text("开始批量购买（本机）", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun IbProductSearchBox(
    modifier: Modifier = Modifier,
    query: String,
    hits: List<com.ibox.fire.ibpro.IbMarketItem>,
    onQuery: (String) -> Unit,
    onPick: (com.ibox.fire.ibpro.IbMarketItem) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            query,
            onQuery,
            label = { Text("搜藏品名 / 商品ID") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = FireDesign.FieldShape,
            textStyle = MaterialTheme.typography.bodyMedium,
        )
        CompactPickList(modifier = Modifier.weight(1f)) {
            items(hits.size, key = { hits[it].id }) { i ->
                val h = hits[i]
                CompactListRow(
                    title = h.name,
                    meta = "id ${h.id}",
                    trailing = if (h.floor.isNotBlank()) "¥${h.floor}" else "",
                    onClick = { onPick(h) },
                    showDivider = i < hits.lastIndex,
                )
            }
        }
    }
}

@Composable
private fun NbProductSearchBox(
    query: String,
    hits: List<com.ibox.fire.api.NbMarketHit>,
    onQuery: (String) -> Unit,
    onPick: (com.ibox.fire.api.NbMarketHit) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            query,
            onQuery,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("搜索藏品 / 填 PID") },
            shape = FireDesign.FieldShape,
            textStyle = TextStyle(fontSize = 13.sp),
        )
        Text("本机直连官方搜索；也可直接填商品 ID", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            items(hits.size, key = { hits[it].id }) { i ->
                val h = hits[i]
                CompactListRow(
                    title = h.name,
                    meta = "PID ${h.id}" + if (h.floor.isNotBlank() && h.floor != "null") " · 地板 ${h.floor}" else "",
                    trailing = "",
                    onClick = { onPick(h) },
                    showDivider = i < hits.lastIndex,
                )
            }
        }
    }
}

/** 列表展示用：毫秒/秒戳 → 北京时间字符串 */
private fun formatPresaleTime(raw: String): String {
    val s = raw.trim()
    if (s.isBlank() || s == "null" || s == "0") return ""
    if (s.contains(":")) {
        return Regex("""\d{1,2}:\d{2}:\d{2}""").find(s)?.value
            ?: s.take(19)
    }
    val digits = s.filter { it.isDigit() }
    val n = digits.toLongOrNull() ?: return ""
    if (n <= 0) return ""
    val ms = if (n > 10_000_000_000L) n else n * 1000
    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Shanghai")).apply {
        timeInMillis = ms
    }
    return "%02d:%02d:%02d".format(
        cal.get(java.util.Calendar.HOUR_OF_DAY),
        cal.get(java.util.Calendar.MINUTE),
        cal.get(java.util.Calendar.SECOND),
    )
}

@Composable
private fun AnnouncePane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), shape = FireDesign.BtnShape) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    when {
                        s.isYearVip || s.isAdmin -> "年卡 · 公告锁不限次 · 本机直连 · 成功后输出支付直达链接"
                        s.isMonthVip -> "月卡 · 公告锁每日 3 次 · 本机直连 · 成功后输出支付直达链接"
                        else -> "月卡/年卡可用 · 本机直连 · 成功后输出支付直达链接"
                    },
                    fontSize = 12.sp,
                )
                Text(
                    when {
                        s.isYearVip || s.isAdmin -> "全天可用 · 本地轮询约 300ms · 公告锁不限次"
                        else -> "全天可用 · 月卡每天 3 次 / 年卡不限"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!s.isVip && !s.isAdmin) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB))) {
                Text("需要 VIP。月卡每日 3 次，年卡不限。", Modifier.padding(10.dp), color = Color(0xFF92400E), fontSize = 12.sp)
            }
            return
        }
        if (!s.isYearVip && !s.isMonthVip && !s.isAdmin) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB))) {
                Text("未识别为月卡/年卡时，启动仍会请求服务端校验；若被拒绝请重新登录网站账号刷新档位。", Modifier.padding(10.dp), color = Color(0xFF92400E), fontSize = 12.sp)
            }
        }
        Text(
            "本机直连发现 · P1/P2/P3解析 · 批量锁单对齐网站（batch-purchase API）",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        QuotaBanner(s.announceQuota, "公告锁定")
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ModeChip(Modifier.weight(1f), "普通下单", s.announceOrderMode == "single") { vm.update { announceOrderMode = "single" } }
            ModeChip(Modifier.weight(1f), "批量下单", s.announceOrderMode == "batch") { vm.update { announceOrderMode = "batch" } }
        }
        if (s.announceOrderMode == "batch") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(s.announceMaxPrice, { v -> vm.update { announceMaxPrice = v } }, label = { Text("钱包余额 ¥") }, modifier = Modifier.weight(1f), singleLine = true, shape = FireDesign.FieldShape)
                OutlinedTextField(s.announceMaxCount, { v -> vm.update { announceMaxCount = v } }, label = { Text("数量") }, modifier = Modifier.weight(1f), singleLine = true, shape = FireDesign.FieldShape)
            }
        }
        val can = s.announceQuota.unlimited || s.announceQuota.remaining > 0
        if (s.announceRunning) {
            Button(onClick = { vm.stopFire(ctx, "announce") }, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger)) { Text("停止公告锁定", fontSize = 13.sp) }
        } else {
            Button(onClick = { vm.startAnnounceLocal(ctx) }, enabled = can, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text("开始公告锁定（本地）", fontSize = 13.sp) }
        }
    }
}

@Composable
private fun CollSearchBox(
    query: String,
    hits: List<com.ibox.fire.api.CollHit>,
    label: String,
    modifier: Modifier = Modifier,
    onQuery: (String) -> Unit,
    onPick: (com.ibox.fire.api.CollHit) -> Unit,
    onFetchRecent: (() -> Unit)? = null,
    onLoadMoreRecent: (() -> Unit)? = null,
    recentLoading: Boolean = false,
    recentHasMore: Boolean = false,
    searchMode: String = "query",
) {
    val ctx = LocalContext.current
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                query,
                onQuery,
                label = { Text(label, fontSize = 11.sp) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = FireDesign.FieldShape,
                textStyle = TextStyle(fontSize = 13.sp),
            )
            if (onFetchRecent != null) {
                OutlinedButton(
                    onClick = onFetchRecent,
                    enabled = !recentLoading,
                    modifier = Modifier.height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Text(if (recentLoading) "获取中…" else "获取藏品", fontSize = 11.sp)
                }
            }
        }
        when {
            hits.isNotEmpty() -> {
                Card(Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp), shape = FireDesign.BtnShape, elevation = CardDefaults.cardElevation(3.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(hits.take(40), key = { it.id }) { h ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onPick(h) }.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (h.coverUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(ctx).data(h.coverUrl).crossfade(true).build(),
                                        contentDescription = null,
                                        modifier = Modifier.size(36.dp),
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Box(
                                        Modifier.size(36.dp).background(Color(0xFFF1F5F9), FireDesign.BtnShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("无图", fontSize = 9.sp, color = Color(0xFF94A3B8))
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(h.name, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        buildString {
                                            append("GID ${h.id}")
                                            if (h.floorPrice > 0) append(" · 地板 ¥${h.floorPrice.toInt()}")
                                            if (h.consignmentStatus == 1) append(" · 已开寄售")
                                        },
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            HorizontalDivider(color = Color(0xFFF1F5F9), thickness = 0.5.dp)
                        }
                        if (searchMode == "recent" && recentHasMore && onLoadMoreRecent != null) {
                            item {
                                TextButton(
                                    onClick = onLoadMoreRecent,
                                    enabled = !recentLoading,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(if (recentLoading) "加载中…" else "再加载", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
            else -> Text(
                when {
                    recentLoading -> "加载中…"
                    query.length >= 2 -> "无匹配 · 换个关键词"
                    else -> "输入藏品名称，或点「获取藏品」"
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun SegSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(valueLabel, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 顶栏下方轻量条：全 App 可见，不占板块盯盘配置区 */
@Composable
private fun GlobalBackgroundBar(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.refreshSegSnipeBatteryOk() }
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (s.backgroundEnabled) Color(0xFFECFDF5) else FireDesign.WarningSoft)
            .padding(horizontal = FireDesign.ScreenH, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (s.backgroundEnabled) "后台已开 · 锁屏可跑" else "后台未开 · 切后台可能被杀",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (s.backgroundEnabled) Color(0xFF059669) else FireDesign.Warning,
            )
            Text(
                if (s.segSnipeBatteryOk) "电池优化已忽略" else "建议忽略电池优化",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!s.segSnipeBatteryOk) {
            TextButton(onClick = {
                com.ibox.fire.util.BatteryOpt.requestIgnore(ctx)
                vm.refreshSegSnipeBatteryOk()
            }) {
                Text("电池优化", fontSize = 11.sp, color = FireDesign.Warning)
            }
        }
        Switch(
            checked = s.backgroundEnabled,
            onCheckedChange = { on -> vm.setBackgroundEnabled(ctx, on) },
        )
    }
}

@Composable
private fun BackgroundMasterCard(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    AppCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (s.backgroundEnabled) "已启用后台" else "未启用后台",
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                )
                Text(
                    "总开关 · 公告锁/捡漏/盯盘/上下架等共用 · 锁屏可跑",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = s.backgroundEnabled,
                onCheckedChange = { on -> vm.setBackgroundEnabled(ctx, on) },
            )
        }
        Text(
            if (s.segSnipeBatteryOk) "✓ 已忽略电池优化" else "⚠ 未忽略电池优化 · 锁屏可能被杀",
            fontSize = 12.sp,
            color = if (s.segSnipeBatteryOk) Color(0xFF059669) else Color(0xFFD97706),
        )
        OutlinedButton(
            onClick = {
                com.ibox.fire.util.BatteryOpt.requestIgnore(ctx)
                vm.refreshSegSnipeBatteryOk()
            },
            modifier = Modifier.fillMaxWidth(),
            shape = FireDesign.BtnShape,
        ) { Text("忽略电池优化", fontSize = 12.sp) }
    }
}

@Composable
internal fun SegmentSnipePane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    LaunchedEffect(s.iboxLoggedIn) {
        if (s.iboxLoggedIn && s.segSnipeSegments.isEmpty() && !s.segSnipeSegmentsLoading) {
            vm.loadSegmentSnipeSegments(silent = true)
        }
        vm.refreshSegSnipeBatteryOk()
    }
    val interval = (s.segSnipeIntervalSec.toFloatOrNull() ?: 3f).coerceIn(1f, 30f)
    val drop = (s.segSnipeDropPct.toFloatOrNull() ?: 10f).coerceIn(1f, 100f)
    val qty = (s.segSnipeQty.toFloatOrNull() ?: 1f).coerceIn(1f, 10f)
    val maxOk = (s.segSnipeMaxSuccess.toFloatOrNull() ?: 1f).coerceIn(1f, 10f)
    val running = s.segSnipeRunning

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "扫板块地板 · 相对启动基线跌幅达标后下单 · 成功自动停 · 支付链接可点",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return@Column }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("选择板块", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                TextButton(
                    onClick = { vm.loadSegmentSnipeSegments(silent = false) },
                    enabled = !s.segSnipeSegmentsLoading && !running,
                ) {
                    Text(if (s.segSnipeSegmentsLoading) "加载中…" else "刷新板块", fontSize = 12.sp)
                }
            }
            if (s.segSnipeSegments.isEmpty() && !s.segSnipeSegmentsLoading) {
                Text("暂无板块，点「刷新板块」重试", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val rows = s.segSnipeSegments.chunked(3)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    rows.forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { seg ->
                                ModeChip(
                                    Modifier.weight(1f),
                                    seg.name,
                                    s.segSnipeSegmentId == seg.id,
                                ) {
                                    if (!running) vm.selectSegmentSnipe(seg.id, seg.name)
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (s.segSnipeSegmentName.isNotBlank()) {
                Text("当前：${s.segSnipeSegmentName}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SegSliderRow(
                label = "快照间隔",
                valueLabel = "${interval.roundToInt()} 秒",
                value = interval,
                valueRange = 1f..30f,
                steps = 28,
                enabled = !running,
            ) { v -> vm.update { segSnipeIntervalSec = v.roundToInt().toString() } }

            SegSliderRow(
                label = "跌幅阈值",
                valueLabel = "${drop.roundToInt()}%",
                value = drop,
                valueRange = 1f..100f,
                steps = 98,
                enabled = !running,
            ) { v -> vm.update { segSnipeDropPct = v.roundToInt().toString() } }

            SegSliderRow(
                label = "单次买入数量",
                valueLabel = "${qty.roundToInt()} 件",
                value = qty,
                valueRange = 1f..10f,
                steps = 8,
                enabled = !running,
            ) { v -> vm.update { segSnipeQty = v.roundToInt().toString() } }

            SegSliderRow(
                label = "成功上限",
                valueLabel = "${maxOk.roundToInt()} 次（达上限自动停）",
                value = maxOk,
                valueRange = 1f..10f,
                steps = 8,
                enabled = !running,
            ) { v -> vm.update { segSnipeMaxSuccess = v.roundToInt().toString() } }

            OutlinedTextField(
                s.segSnipeMaxPrice,
                { v -> vm.update { segSnipeMaxPrice = v } },
                label = { Text("最高买入价（可选，空=不限）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !running,
                shape = FireDesign.FieldShape,
                textStyle = TextStyle(fontSize = 13.sp),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = s.segSnipeAutoPay,
                    onCheckedChange = { checked -> vm.update { segSnipeAutoPay = checked } },
                    enabled = !running,
                )
                Text("自动支付（汇付钱包）", style = MaterialTheme.typography.bodyMedium)
            }
            if (s.segSnipeAutoPay) {
                OutlinedTextField(
                    s.segSnipePayPwd,
                    { v -> vm.update { segSnipePayPwd = v } },
                    label = { Text("支付密码") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !running,
                    shape = FireDesign.FieldShape,
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
            }

            if (running) {
                Button(
                    onClick = { vm.stopFire(ctx, "seg_snipe") },
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                ) { Text("停止全盘捡漏", fontSize = 13.sp) }
            } else {
                Button(
                    onClick = { vm.startSegSnipeLocal(ctx) },
                    enabled = (s.isVip || s.isAdmin) && s.segSnipeSegmentId >= 0,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) { Text("开始全盘捡漏", fontSize = 13.sp) }
            }
            // 给底部悬浮日志留空，避免按钮被挡住
            Spacer(Modifier.height(88.dp))
        }
    }
}

/**
 * @param kind market|price|announce|discover — 开关相互独立
 */
@Composable
private fun PushWatchSharedHeader(vm: AppViewModel, s: UiState, subtitle: String, kind: String) {
    val ctx = LocalContext.current
    val enabled = when (kind) {
        "price" -> s.pushPriceAlertEnabled
        "announce" -> s.pushAnnounceEnabled
        "discover" -> s.pushDiscoverEnabled
        else -> s.pushMarketWatchEnabled
    }
    val stopMode = when (kind) {
        "price" -> "price_alert"
        "announce" -> "announce_push"
        "discover" -> "discover_push"
        else -> "market_push"
    }
    val titleOn = when (kind) {
        "price" -> "单图预警监视中"
        "announce" -> "公告推送中"
        "discover" -> "发现趋势推送中"
        else -> "全图异动监视中"
    }
    val titleOff = when (kind) {
        "price" -> "单图预警未开"
        "announce" -> "公告推送未开"
        "discover" -> "发现趋势推送未开"
        else -> "全图异动未开"
    }
    AppCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (enabled && s.pushWatchRunning) titleOn
                    else if (enabled) "$titleOn（待后台）"
                    else titleOff,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                )
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = enabled,
                onCheckedChange = { on -> vm.setPushWatchEnabled(ctx, on, kind) },
                enabled = s.isVip || s.isAdmin,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { vm.refreshPushWatchConfig(silent = false) },
                enabled = !s.pushWatchLoading,
                modifier = Modifier.weight(1f),
                shape = FireDesign.BtnShape,
            ) { Text(if (s.pushWatchLoading) "同步中…" else "同步网站配置", fontSize = 12.sp) }
            if (enabled && s.pushWatchRunning) {
                Button(
                    onClick = { vm.stopFire(ctx, stopMode) },
                    modifier = Modifier.weight(1f),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                ) { Text("停止本路", fontSize = 12.sp) }
            }
        }
    }
    AppCard {
        Text("微信推送（WxPusher UID）", fontWeight = FontWeight.Medium, fontSize = 13.sp)
        OutlinedTextField(
            s.pushWatchWxUid,
            { v -> vm.update { pushWatchWxUid = v } },
            label = { Text("UID（网站绑定过可自动同步）") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = FireDesign.FieldShape,
            textStyle = TextStyle(fontSize = 13.sp),
        )
        OutlinedButton(
            onClick = { vm.bindPushWatchWx(s.pushWatchWxUid) },
            modifier = Modifier.fillMaxWidth(),
            shape = FireDesign.BtnShape,
        ) { Text("绑定微信 UID", fontSize = 12.sp) }
    }
}

/** 全图异动：关注列表 + 成交/1h 涨跌推送 */
@Composable
private fun MarketPushPane(vm: AppViewModel, s: UiState) {
    LaunchedEffect(s.siteLoggedIn) {
        if (s.siteLoggedIn) vm.refreshPushWatchConfig(silent = true)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "本机 30s 扫行情 · 关注藏品成交≥5 / 1h±15% · 系统通知 + 微信",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.siteLoggedIn) {
            Text("请先登录网站会员以同步关注配置", fontSize = 12.sp, color = FireDesign.Warning)
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PushWatchSharedHeader(vm, s, "仅控制全图异动 · 与单图预警开关独立 · 需开后台+登录 iBox", kind = "market")
            AppCard {
                Text("关注列表 · ${s.pushWatchFollows.size}", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                OutlinedTextField(
                    s.pushFollowSearch,
                    { v ->
                        vm.update { pushFollowSearch = v }
                        vm.searchColl(v)
                    },
                    label = { Text("搜索藏品并关注") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = FireDesign.FieldShape,
                    textStyle = TextStyle(fontSize = 13.sp),
                )
                if (s.collHits.isNotEmpty() && s.pushFollowSearch.isNotBlank()) {
                    s.collHits.take(8).forEach { hit ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { vm.togglePushFollow(hit) }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(hit.name, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("关注/取消", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                s.pushWatchFollows.take(40).forEach { f ->
                    val blocked = s.pushWatchBlocks.any { it.groupId == f.groupId }
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(f.groupName, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("GID ${f.groupId}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { vm.togglePushBlock(f.groupId, f.groupName) }) {
                            Text(if (blocked) "取消屏蔽" else "屏蔽", fontSize = 11.sp)
                        }
                        TextButton(onClick = {
                            vm.togglePushFollow(com.ibox.fire.api.CollHit(f.groupId, f.groupName))
                        }) { Text("取消", fontSize = 11.sp, color = FireDesign.Danger) }
                    }
                }
                if (s.pushWatchFollows.isEmpty()) {
                    Text("暂无关注 · 与网站 /follow 同步", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(88.dp))
        }
    }
}

/** 单图价格预警：选图后直接进入该图预警编辑页 */
@Composable
private fun PriceAlertPane(vm: AppViewModel, s: UiState) {
    LaunchedEffect(s.siteLoggedIn) {
        if (s.siteLoggedIn) vm.refreshPushWatchConfig(silent = true)
    }
    val editing = s.pushAlertDraftGid > 0
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (editing) "设置该图上涨/下跌线 · 保存后由本机监视触发"
            else "搜索选图 → 直接进入该图预警页 · 系统通知 + 微信",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.siteLoggedIn) {
            Text("请先登录网站会员以同步预警配置", fontSize = 12.sp, color = FireDesign.Warning)
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing) {
                AppCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { vm.clearPushAlertDraft() }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(s.pushAlertDraftName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2)
                            Text("GID ${s.pushAlertDraftGid}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            s.pushAlertDraftUp,
                            { v -> vm.update { pushAlertDraftUp = v } },
                            label = { Text("上涨≥") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = FireDesign.FieldShape,
                            textStyle = TextStyle(fontSize = 13.sp),
                        )
                        OutlinedTextField(
                            s.pushAlertDraftDown,
                            { v -> vm.update { pushAlertDraftDown = v } },
                            label = { Text("下跌≤") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = FireDesign.FieldShape,
                            textStyle = TextStyle(fontSize = 13.sp),
                        )
                    }
                    Button(
                        onClick = { vm.savePushAlert() },
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                    ) { Text("保存预警", fontSize = 13.sp) }
                }
                PushWatchSharedHeader(vm, s, "仅控制单图预警 · 与全图异动开关独立", kind = "price")
            } else {
                PushWatchSharedHeader(vm, s, "仅控制单图预警 · 与全图异动开关独立 · 需开后台+登录 iBox", kind = "price")
                AppCard {
                    Text("添加单图预警", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                    OutlinedTextField(
                        s.pushFollowSearch,
                        { v ->
                            vm.update { pushFollowSearch = v }
                            vm.searchColl(v)
                        },
                        label = { Text("搜索藏品") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                    if (s.collHits.isNotEmpty() && s.pushFollowSearch.isNotBlank()) {
                        s.collHits.take(12).forEach { hit ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { vm.pickPushAlertColl(hit) }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(hit.name, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("设置预警 ›", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    } else {
                        Text("点选搜索结果将直接进入该图预警页", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                AppCard {
                    Text("已设预警 · ${s.pushWatchAlerts.size}", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                    if (s.pushWatchAlerts.isEmpty()) {
                        Text("暂无 · 与网站 /alert 同步", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    s.pushWatchAlerts.forEach { a ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { vm.editPushAlert(a) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(a.groupName, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    buildString {
                                        a.alertUp?.let { append("涨≥${it.toInt()} ") }
                                        a.alertDown?.let { append("跌≤${it.toInt()}") }
                                    }.ifBlank { "未设线" },
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text("编辑", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                            IconButton(onClick = { vm.deletePushAlert(a.groupId, a.groupName) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(88.dp))
        }
    }
}

@Composable
private fun AnnouncePushPane(vm: AppViewModel, s: UiState) {
    LaunchedEffect(s.siteLoggedIn) {
        if (s.siteLoggedIn) vm.refreshPushWatchConfig(silent = true)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "约1s 扫公告列表 · 上新系统通知 + 微信 · 点通知打开直达链接 · 日志实时",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.siteLoggedIn) {
            Text("请先登录网站会员", fontSize = 12.sp, color = FireDesign.Warning)
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PushWatchSharedHeader(vm, s, "仅控制公告推送 · 需开后台 + 登录 iBox", kind = "announce")
            Spacer(Modifier.height(88.dp))
        }
    }
}

@Composable
private fun DiscoverPushPane(vm: AppViewModel, s: UiState) {
    LaunchedEffect(s.siteLoggedIn) {
        if (s.siteLoggedIn) vm.refreshPushWatchConfig(silent = true)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "约1s 扫发现趋势 · 上新系统通知 + 微信 · 与「推荐锁定」开关独立 · 日志实时",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.siteLoggedIn) {
            Text("请先登录网站会员", fontSize = 12.sp, color = FireDesign.Warning)
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PushWatchSharedHeader(vm, s, "仅控制发现趋势推送 · 需开后台 + 登录 iBox", kind = "discover")
            Spacer(Modifier.height(88.dp))
        }
    }
}

@Composable
private fun RecommendLockPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    val running = s.recommendLockRunning
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "约300ms 扫发现趋势（同公告锁）· 上新批量锁该图 · 出支付链接 · 月/年卡 · 日志实时",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return@Column }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                s.recommendLockQty,
                { v -> vm.update { recommendLockQty = v } },
                label = { Text("批量数量") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !running,
                shape = FireDesign.FieldShape,
                textStyle = TextStyle(fontSize = 13.sp),
            )
            OutlinedTextField(
                s.recommendLockMaxPrice,
                { v -> vm.update { recommendLockMaxPrice = v } },
                label = { Text("最高单价（可选，空=用地板，≥11）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !running,
                shape = FireDesign.FieldShape,
                textStyle = TextStyle(fontSize = 13.sp),
            )
            if (running) {
                Button(
                    onClick = { vm.stopFire(ctx, "recommend_lock") },
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                ) { Text("停止推荐锁定", fontSize = 13.sp) }
            } else {
                Button(
                    onClick = { vm.startRecommendLockLocal(ctx) },
                    enabled = s.isVip || s.isAdmin || s.isYearVip || s.isMonthVip,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) { Text("开始推荐锁定", fontSize = 13.sp) }
            }
            Spacer(Modifier.height(88.dp))
        }
    }
}

@Composable
internal fun BuyPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (s.buyAutoPay) "本地开火 · 自动支付已开启" else "本地开火 · 未开自动支付时日志输出支付直达链接",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return@Column }
        if (s.buyGid <= 0) {
            CollSearchBox(
                modifier = Modifier.weight(1f),
                query = s.collSearch,
                hits = s.collHits,
                label = "搜索藏品",
                onQuery = { vm.searchColl(it) },
                onPick = { vm.pickColl(it, "buy") },
                onFetchRecent = { vm.fetchRecentCollections(reset = true) },
                onLoadMoreRecent = { vm.fetchRecentCollections(reset = false) },
                recentLoading = s.collRecentLoading,
                recentHasMore = s.collRecentHasMore,
                searchMode = s.collSearchMode,
            )
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.buyCname, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("GID ${s.buyGid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.update { buyGid = 0; buyCname = "" } }) { Text("重选", fontSize = 12.sp) }
                }
                OutlinedTextField(s.buyPrice, { v -> vm.update { buyPrice = v } }, label = { Text("目标价 ≤¥") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = TextStyle(fontSize = 13.sp))
                OutlinedTextField(s.buyQty, { v -> vm.update { buyQty = v } }, label = { Text("数量") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = TextStyle(fontSize = 13.sp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ModeChip(Modifier.weight(1f), "批量+普通", s.buyMode == "cross") { vm.update { buyMode = "cross" } }
                    ModeChip(Modifier.weight(1f), "普通", s.buyMode == "normal") { vm.update { buyMode = "normal" } }
                    ModeChip(Modifier.weight(1f), "纯批量", s.buyMode == "batch") { vm.update { buyMode = "batch" } }
                }
                Text(
                    when (s.buyMode) {
                        "normal" -> "普通：查挂单后逐笔 purchase，适合精捡"
                        "batch" -> "纯批量：只打批购；过于频繁时休息 60s"
                        else -> "交叉：批购与普通穿插（批购间隔6s，本机=私人节奏）"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (s.buyMode == "batch") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            s.buyBatchInterval,
                            { v -> vm.update { buyBatchInterval = v } },
                            label = { Text("批购间隔") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = FireDesign.FieldShape,
                            textStyle = MaterialTheme.typography.bodyMedium,
                        )
                        Text("秒（默认6）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = s.buyAutoPay, onCheckedChange = { checked -> vm.update { buyAutoPay = checked } })
                    Text("自动支付（汇付钱包）", style = MaterialTheme.typography.bodyMedium)
                }
                if (s.buyAutoPay) {
                    OutlinedTextField(
                        s.buyPayPwd,
                        { v -> vm.update { buyPayPwd = v } },
                        label = { Text("支付密码") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (s.buyRunning) Button(onClick = { vm.stopFire(ctx, "buy") }, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger)) { Text("停止捡漏", fontSize = 13.sp) }
                else Button(onClick = { vm.startBuyLocal(ctx) }, enabled = s.isVip || s.isAdmin, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text("开始捡漏（本地）", fontSize = 13.sp) }
            }
        }
    }
}

@Composable
internal fun SellPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("本地开火 · 需寄售密码", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return@Column }
        if (s.sellGid <= 0) {
            CollSearchBox(
                modifier = Modifier.weight(1f),
                query = s.collSearch,
                hits = s.collHits,
                label = "搜索藏品",
                onQuery = { vm.searchColl(it) },
                onPick = { vm.pickColl(it, "sell") },
                onFetchRecent = { vm.fetchRecentCollections(reset = true) },
                onLoadMoreRecent = { vm.fetchRecentCollections(reset = false) },
                recentLoading = s.collRecentLoading,
                recentHasMore = s.collRecentHasMore,
                searchMode = s.collSearchMode,
            )
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.sellCname, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("GID ${s.sellGid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.update { sellGid = 0; sellCname = "" } }) { Text("重选", fontSize = 12.sp) }
                }
                OutlinedTextField(s.sellPrice, { v -> vm.update { sellPrice = v } }, label = { Text("最低接受价 ≥¥") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = TextStyle(fontSize = 13.sp))
                OutlinedTextField(s.sellQty, { v -> vm.update { sellQty = v } }, label = { Text("数量") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = TextStyle(fontSize = 13.sp))
                OutlinedTextField(s.consignPwd, { v -> vm.update { consignPwd = v } }, label = { Text("寄售密码") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = TextStyle(fontSize = 13.sp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = s.sellTimed, onCheckedChange = { checked -> vm.update { sellTimed = checked } })
                    Text("定时卖出（到点立即执行）", fontSize = 13.sp)
                }
                if (s.sellTimed) {
                    TimeWheelPicker(
                        s.sellFireH, s.sellFireM, s.sellFireS,
                        { h -> vm.update { sellFireH = h } },
                        { m -> vm.update { sellFireM = m } },
                        { sec -> vm.update { sellFireS = sec } },
                    )
                }
                if (s.sellRunning) Button(onClick = { vm.stopFire(ctx, "sell") }, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger)) { Text("停止卖求购", fontSize = 13.sp) }
                else Button(onClick = { vm.startSellLocal(ctx) }, enabled = s.isVip || s.isAdmin, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text("开始卖求购（本地）", fontSize = 13.sp) }
            }
        }
    }
}

@Composable
private fun PrecisionPane(vm: AppViewModel, s: UiState) {
    val selectedHold = s.precisionHoldings.firstOrNull { it.id == s.precisionSelectedHoldingId }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("本地直连 · 搜藏品 → UUID/翻页选求购单 → 选持仓 → 精准卖出", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return@Column }
        if (s.precisionGid <= 0) {
            CollSearchBox(
                modifier = Modifier.weight(1f),
                query = s.collSearch,
                hits = s.collHits,
                label = "搜索藏品",
                onQuery = { vm.searchColl(it) },
                onPick = { vm.pickColl(it, "precision") },
                onFetchRecent = { vm.fetchRecentCollections(reset = true) },
                onLoadMoreRecent = { vm.fetchRecentCollections(reset = false) },
                recentLoading = s.collRecentLoading,
                recentHasMore = s.collRecentHasMore,
                searchMode = s.collSearchMode,
            )
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.precisionCname, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("GID ${s.precisionGid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.clearPrecision() }) { Text("重选", fontSize = 12.sp) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        s.precisionUuid,
                        { vm.setPrecisionUuid(it) },
                        label = { Text("求购订单号 orderUuid") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 12.sp),
                    )
                    Button(
                        onClick = { vm.searchPrecisionUuid() },
                        enabled = !s.precisionUuidLoading && s.precisionUuid.isNotBlank(),
                        shape = FireDesign.BtnShape,
                    ) { Text(if (s.precisionUuidLoading) "…" else "匹配", fontSize = 12.sp) }
                }
                if (s.precisionResult.isNotBlank()) {
                    val ok = s.precisionResult.contains("成功") || s.precisionResult.contains("已匹配")
                    val bad = s.precisionResult.contains("失败") || s.precisionResult.contains("错误") ||
                        s.precisionResult.contains("未找到") || s.precisionResult.contains("限流")
                    Text(
                        s.precisionResult,
                        fontSize = 12.sp,
                        color = when {
                            ok -> Color(0xFF047857)
                            bad -> FireDesign.Danger
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                s.precisionSelectedOrder?.let { o ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .border(BorderStroke(1.dp, Color(0xFFA7F3D0)), FireDesign.BtnShape)
                            .background(Color(0xFFECFDF5), FireDesign.BtnShape)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("已匹配  ¥${o.price}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color(0xFF047857))
                        Text(o.orderUuid.ifBlank { "-" }, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${o.createdAt}  ·  ${o.id}/${o.orderRelationId}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "求购列表 第${s.precisionOrdersPage}页 · 共${s.precisionOrdersTotal}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { vm.loadPrecisionOrders(s.precisionOrdersPage - 1) },
                        enabled = s.precisionOrdersPage > 1 && !s.precisionOrdersLoading,
                    ) { Text("上一页", fontSize = 11.sp) }
                    TextButton(
                        onClick = { vm.loadPrecisionOrders(s.precisionOrdersPage + 1) },
                        enabled = s.precisionOrdersPage < (s.precisionOrdersTotal + 19) / 20 && !s.precisionOrdersLoading,
                    ) { Text("下一页", fontSize = 11.sp) }
                    TextButton(onClick = { vm.loadPrecisionOrders(s.precisionOrdersPage) }, enabled = !s.precisionOrdersLoading) {
                        Text(if (s.precisionOrdersLoading) "…" else "刷新", fontSize = 11.sp)
                    }
                }
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .border(BorderStroke(1.dp, FireDesign.Border), FireDesign.BtnShape),
                ) {
                    items(s.precisionOrders, key = { "${it.id}-${it.orderUuid}" }) { o ->
                        val sel = s.precisionSelectedOrder?.id == o.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(if (sel) Color(0xFFEFF6FF) else Color.Transparent)
                                .clickable { vm.selectPrecisionOrder(o) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("¥${o.price}", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(o.orderUuid.ifBlank { "id=${o.id}" }, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(o.createdAt, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(if (sel) "已选" else "选择", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider()
                    }
                    item {
                        when {
                            s.precisionOrdersLoading -> Text("加载中…", Modifier.fillMaxWidth().padding(8.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            s.precisionOrders.isEmpty() -> Text("暂无求购单", Modifier.fillMaxWidth().padding(12.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (s.precisionSelectedOrder != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("持仓", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.loadPrecisionHoldings() }, enabled = !s.precisionHoldingsLoading) {
                            Text(
                                when {
                                    s.precisionHoldingsLoading -> "加载中…"
                                    s.precisionHoldings.isNotEmpty() -> "${s.precisionHoldings.size}件"
                                    else -> "加载持仓"
                                },
                                fontSize = 11.sp,
                            )
                        }
                    }
                    if (s.precisionHoldings.isNotEmpty()) {
                        LazyColumn(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 140.dp)
                                .border(BorderStroke(1.dp, FireDesign.Border), FireDesign.BtnShape),
                        ) {
                            items(s.precisionHoldings, key = { it.id }) { h ->
                                val sel = h.id == s.precisionSelectedHoldingId
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .background(if (sel) Color(0xFFEFF6FF) else Color.Transparent)
                                        .clickable { vm.selectPrecisionHolding(h.id) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        "${h.name.ifBlank { "#${h.tokenId}" }} (#${h.id})",
                                        fontSize = 12.sp,
                                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                    OutlinedTextField(
                        s.consignPwd,
                        { v -> vm.update { consignPwd = v } },
                        label = { Text("寄售密码") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                    Button(
                        onClick = { vm.doPrecisionSell() },
                        enabled = !s.precisionRunning && (s.isVip || s.isAdmin) && selectedHold != null,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) {
                        Text(if (s.precisionRunning) "执行中…" else "精准卖出（本地）", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("本地开火 · 对齐网站 · 上架固定3.5s · 边拉边上 · 编号顺序", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return@Column }
        if (s.batchGid <= 0) {
            CollSearchBox(
                modifier = Modifier.weight(1f),
                query = s.collSearch,
                hits = s.collHits,
                label = "搜索藏品",
                onQuery = { vm.searchColl(it) },
                onPick = { vm.pickColl(it, "batch") },
                onFetchRecent = { vm.fetchRecentCollections(reset = true) },
                onLoadMoreRecent = { vm.fetchRecentCollections(reset = false) },
                recentLoading = s.collRecentLoading,
                recentHasMore = s.collRecentHasMore,
                searchMode = s.collSearchMode,
            )
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.batchCname, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("GID ${s.batchGid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.update { batchGid = 0; batchCname = "" } }) { Text("重选", fontSize = 12.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ModeChip(Modifier.weight(1f), "上架", s.batchAction == "list") { vm.update { batchAction = "list" } }
                    ModeChip(Modifier.weight(1f), "下架", s.batchAction == "unlist") { vm.update { batchAction = "unlist" } }
                }
                if (s.batchAction == "list") {
                    OutlinedTextField(s.batchPrice, { v -> vm.update { batchPrice = v } }, label = { Text("上架价 ¥") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = TextStyle(fontSize = 13.sp))
                    OutlinedTextField(s.consignPwd, { v -> vm.update { consignPwd = v } }, label = { Text("寄售密码") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = TextStyle(fontSize = 13.sp))
                }
                OutlinedTextField(s.batchQty, { v -> vm.update { batchQty = v } }, label = { Text("数量(0=尽量全)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = FireDesign.FieldShape, textStyle = TextStyle(fontSize = 13.sp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = s.batchSafe, onCheckedChange = { checked -> vm.update { batchSafe = checked } })
                    Text(if (s.batchSafe) "安全模式 固定3.5s(编号顺序)" else "快速模式 固定3.5s(编号顺序)", fontSize = 12.sp)
                }
                if (s.batchRunning) Button(onClick = { vm.stopFire(ctx, "batch") }, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger)) { Text("停止", fontSize = 13.sp) }
                else Button(onClick = { vm.startBatchLocal(ctx) }, enabled = s.isVip || s.isAdmin, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                    Text(if (s.batchAction == "unlist") "开始下架（本地）" else "开始上架（本地）", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SweepPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    val maxP = s.sweepMaxPrice.toDoubleOrNull() ?: 0.0
    val qtyN = s.sweepQty.toIntOrNull() ?: 1
    val canStart = s.sweepSeller != null && s.sweepSelected.isNotEmpty() && maxP > 0 && qtyN >= 1
    if (s.sweepSellerConfirm != null) {
        AlertDialog(
            onDismissRequest = { vm.cancelSweepSellerConfirm() },
            title = { Text("确认卖家") },
            text = { Text("定位到卖家：${s.sweepSellerConfirm?.name ?: "未知"}，确认是 TA？") },
            confirmButton = { TextButton(onClick = { vm.confirmSweepSeller() }) { Text("确认") } },
            dismissButton = { TextButton(onClick = { vm.cancelSweepSellerConfirm() }) { Text("取消") } },
        )
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("本地开火 · 点选暗号挂单定位卖家", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.update { sweepHelp = !sweepHelp } }) {
                Text(if (s.sweepHelp) "收起 ▲" else "怎么用？", fontSize = 11.sp)
            }
        }
        if (s.sweepHelp) {
            Text(
                "1. 卖家在市场挂一个暗号藏品（可高价），并开放个人持仓\n" +
                    "2. 买家搜索暗号藏品 → 点选挂单 → 确认卖家昵称锁定\n" +
                    "3. 进入卖家仓库选分组；填最高接受价与数量后会自动勾选「有标价且≤最高价」的件\n" +
                    "4. 确认勾选后点「开始点对点」；只买已勾选件数",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!s.iboxLoggedIn) { IboxLoginCard(vm, s); return@Column }
        if (s.sweepHint.isNotBlank()) {
            Text(s.sweepHint, fontSize = 12.sp, color = FireDesign.Danger)
        }
        if (s.sweepSeller == null) {
            if (s.sweepMarkerGid <= 0) {
                CollSearchBox(
                    modifier = Modifier.weight(1f),
                    query = s.sweepMarkerSearch,
                    hits = s.sweepMarkerHits,
                    label = "搜索暗号藏品",
                    onQuery = { vm.searchColl(it, forMarker = true) },
                    onPick = { vm.pickColl(it, "sweepMarker") },
                )
            } else {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.sweepMarkerCname, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("GID ${s.sweepMarkerGid}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = {
                            vm.clearSweepSeller()
                            vm.update {
                    sweepMarkerGid = 0
                    sweepMarkerCname = ""
                    sweepMarkerOrders = emptyList()
                    sweepMarkerSearch = ""
                }
                        }) { Text("重选", fontSize = 12.sp) }
                    }
                    Text("市场挂单（价格降序，点选定位）", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(
                        Modifier.fillMaxWidth().weight(1f).border(BorderStroke(1.dp, FireDesign.Border), FireDesign.BtnShape),
                    ) {
                        items(s.sweepMarkerOrders, key = { it.orderId.ifBlank { it.digitalCollectionId.toString() } }) { o ->
                            Row(
                                Modifier.fillMaxWidth().clickable { vm.pickMarkerOrder(o) }.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("¥${o.price}  #${o.tokenId.ifBlank { "-" }}", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text(o.sellerName.ifBlank { "卖家待解析" }, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text("选择", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            HorizontalDivider()
                        }
                        item {
                            when {
                                s.sweepMarkerLoading -> Text("加载中…", Modifier.fillMaxWidth().padding(8.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                s.sweepMarkerOrders.isEmpty() -> Text("暂无挂单", Modifier.fillMaxWidth().padding(12.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                !s.sweepMarkerHasMore -> Text("没有更多", Modifier.fillMaxWidth().padding(8.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else -> LaunchedEffect(s.sweepMarkerOrders.size) { vm.loadMarkerOrders(false) }
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("已锁定卖家：${s.sweepSeller?.name ?: "未知"}", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFF047857), modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.reselectSweepSeller() }) { Text("重选卖家", fontSize = 12.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        s.sweepMaxPrice,
                        { v -> vm.setSweepPriceQty(maxPrice = v) },
                        label = { Text("最高接受价 ¥") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                    OutlinedTextField(
                        s.sweepQty,
                        { v -> vm.setSweepPriceQty(qty = v) },
                        label = { Text("数量 N") },
                        modifier = Modifier.width(88.dp),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = TextStyle(fontSize = 13.sp),
                    )
                }
                Text(
                    "已选 ${s.sweepSelected.size} / $qtyN" + if (s.sweepAutoSelectMsg.isNotBlank()) "  ${s.sweepAutoSelectMsg}" else "",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (s.sweepWhGroups.isNotEmpty()) {
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 140.dp).border(BorderStroke(1.dp, FireDesign.Border), FireDesign.BtnShape),
                    ) {
                        items(s.sweepWhGroups, key = { it.groupId }) { g ->
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(if (s.sweepGid == g.groupId) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                                    .clickable { vm.selectWhGroup(g) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(g.name.ifBlank { "GID ${g.groupId}" }, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("GID ${g.groupId} · ${g.count} 件", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider()
                        }
                    }
                } else if (s.sweepWhLoading && s.sweepGid <= 0) {
                    Text("加载仓库分组…", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (s.sweepCname.isNotBlank()) {
                    Text("${s.sweepCname}  GID ${s.sweepGid}", fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (s.sweepGid > 0) {
                    LazyColumn(
                        Modifier.fillMaxWidth().weight(1f).border(BorderStroke(1.dp, FireDesign.Border), FireDesign.BtnShape),
                    ) {
                        items(s.sweepWhItems, key = { it.digitalCollectionId }) { row ->
                            val selected = s.sweepSelected.any { x -> x.digitalCollectionId == row.digitalCollectionId }
                            val over = row.hasPrice() && maxP > 0 && row.price > maxP
                            val canToggle = selected || (!over && s.sweepSelected.size < qtyN)
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable(enabled = canToggle && !s.sweepAutoSelecting) { vm.toggleWhItem(row) }
                                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = selected, onCheckedChange = { if (canToggle) vm.toggleWhItem(row) }, enabled = canToggle && !s.sweepAutoSelecting)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "#${row.tokenId.ifBlank { "-" }}" + if (row.hasPrice()) "  ¥${row.price}" else "",
                                        fontSize = 13.sp,
                                        color = if (over && !selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f) else MaterialTheme.colorScheme.onSurface,
                                    )
                                    when {
                                        !row.hasPrice() -> Text("无标价，按上限约束", fontSize = 10.sp, color = Color(0xFFD97706))
                                        over -> Text("高于最高接受价", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            HorizontalDivider()
                        }
                        item {
                            when {
                                s.sweepWhLoading -> Text("加载中…", Modifier.fillMaxWidth().padding(8.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                s.sweepWhItems.isEmpty() -> Text("该分组暂无持仓", Modifier.fillMaxWidth().padding(12.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                !s.sweepWhHasMore -> Text("没有更多", Modifier.fillMaxWidth().padding(8.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else -> LaunchedEffect(s.sweepWhItems.size, s.sweepGid) { vm.loadWarehouseItems(false) }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = s.sweepAutoPay, onCheckedChange = { checked -> vm.update { sweepAutoPay = checked } })
                    Text("自动支付（汇付钱包）", style = MaterialTheme.typography.bodyMedium)
                }
                if (s.sweepAutoPay) {
                    OutlinedTextField(
                        s.sweepPayPwd,
                        { v -> vm.update { sweepPayPwd = v } },
                        label = { Text("支付密码") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (s.sweepRunning) {
                    Button(onClick = { vm.stopFire(ctx, "sweep") }, modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH), shape = FireDesign.BtnShape, colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger)) {
                        Text("停止", fontSize = 13.sp)
                    }
                } else {
                    Button(
                        onClick = { vm.startSweepLocal(ctx) },
                        enabled = (s.isVip || s.isAdmin) && canStart,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) { Text("开始点对点（本地 · ${s.sweepSelected.size}件）", fontSize = 13.sp) }
                }
            }
        }
    }
}

@Composable
internal fun HoldingsPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    LaunchedEffect(s.iboxLoggedIn) {
        if (s.iboxLoggedIn) vm.ensureHoldingsLoaded()
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "本地直连 · 市值=max(地板,求购最高)×数量",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!s.iboxLoggedIn) {
            IboxLoginCard(vm, s)
        } else {
        val holdSum = s.holdingsItems.sumOf { it.holdNum }
        val kinds = if (s.holdingsApiTotal > 0) s.holdingsApiTotal else s.holdingsItems.size
        HoldingsMarketCard(
            marketValue = s.holdingsMarketValue,
            change = s.holdingsChange,
            changePct = s.holdingsChangePct,
            kinds = kinds,
            holdSum = holdSum,
            pricing = s.holdingsPricingActive,
            priced = s.holdingsPricedCount,
            priceTotal = s.holdingsPriceTotal.coerceAtLeast(1),
            refreshing = s.holdingsLoading || s.holdingsPricingActive,
            onRefresh = {
                vm.loadHoldings(force = true)
            },
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = s.holdingsKeyword,
                onValueChange = { vm.setHoldingsKeyword(it) },
                placeholder = { Text("搜索", fontSize = 12.sp) },
                modifier = Modifier.weight(1f).heightIn(max = 48.dp),
                singleLine = true,
                shape = FireDesign.FieldShape,
                textStyle = TextStyle(fontSize = 13.sp),
            )
            IconButton(
                onClick = { vm.loadHoldings(force = true) },
                enabled = !s.holdingsLoading && !s.holdingsPricingActive,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = FireDesign.Accent, modifier = Modifier.size(20.dp))
            }
        }
        if (s.holdingsError.isNotBlank()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(FireDesign.DangerSoft, FireDesign.ChipShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(s.holdingsError, Modifier.weight(1f), color = FireDesign.Danger, fontSize = 11.sp)
                TextButton(onClick = { vm.loadHoldings(force = true) }) {
                    Text("重试", color = FireDesign.Danger, fontSize = 11.sp)
                }
            }
        }
        when {
            s.holdingsLoading && s.holdingsItems.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            !s.holdingsLoading && s.holdingsItems.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (s.holdingsKeyword.isNotBlank()) "无匹配结果" else "暂无持仓",
                        fontSize = 13.sp,
                        color = FireDesign.InkMuted,
                    )
                }
            }
            else -> {
                LazyColumn(Modifier.weight(1f)) {
                    items(s.holdingsItems, key = { it.id }) { g ->
                        HoldingsRow(g, s.holdingsQuotes[g.id]) {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("gid", g.id.toString()))
                            Toast.makeText(ctx, "已复制 GID ${g.id}", Toast.LENGTH_SHORT).show()
                        }
                        HorizontalDivider(color = FireDesign.BorderSubtle, thickness = 0.5.dp)
                    }
                    item {
                        when {
                            s.holdingsHasMore -> {
                                TextButton(
                                    onClick = { vm.loadHoldings(more = true) },
                                    enabled = !s.holdingsLoadingMore,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        if (s.holdingsLoadingMore) "加载中…" else "加载更多",
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                            s.holdingsItems.isNotEmpty() -> {
                                Text(
                                    "共 ${s.holdingsItems.size} 种",
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    textAlign = TextAlign.Center,
                                    fontSize = 11.sp,
                                    color = FireDesign.InkMuted,
                                )
                            }
                        }
                    }
                }
            }
        }
        } // else iboxLoggedIn
    }
}

private fun fmtMoney(v: Double): String {
    val fmt = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.CHINA))
    return fmt.format(v)
}

@Composable
private fun HoldingsMarketCard(
    marketValue: Double,
    change: Double?,
    changePct: Double?,
    kinds: Int,
    holdSum: Int,
    pricing: Boolean,
    priced: Int,
    priceTotal: Int,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    val up = (change ?: 0.0) >= 0
    Box(
        Modifier
            .fillMaxWidth()
            .clip(FireDesign.CardShape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1A1A2E), Color(0xFF16213E), Color(0xFF0F3460)),
                ),
            )
            .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("总持仓市值", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = onRefresh, enabled = !refreshing, modifier = Modifier.size(28.dp)) {
                    if (pricing) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White.copy(alpha = 0.7f))
                    } else {
                        Icon(Icons.Filled.Refresh, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(16.dp))
                    }
                }
            }
            Text(
                if (marketValue > 0 || priced > 0) "¥${fmtMoney(marketValue)}" else if (pricing) "计算中…" else "--",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            if (pricing && priceTotal > 0) {
                val prog = (priced.toFloat() / priceTotal).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("正在估价（本地）", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                        Text("$priced / $priceTotal", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(FireDesign.PillShape)
                            .background(Color.White.copy(alpha = 0.12f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(prog)
                                .height(3.dp)
                                .background(Color(0xFFFBBF24), FireDesign.PillShape),
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("$kinds 种 · $holdSum 件", color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp)
                if (change != null && changePct != null) {
                    val sign = if (up) "+" else ""
                    Text(
                        "$sign¥${fmtMoney(kotlin.math.abs(change))} ($sign${String.format(Locale.CHINA, "%.2f", changePct)}%)",
                        color = if (up) Color(0xFFF87171) else Color(0xFF34D399),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun HoldingsRow(
    g: com.ibox.fire.fire.HoldingGroup,
    quote: com.ibox.fire.fire.HoldingQuote?,
    onCopyGid: () -> Unit,
) {
    val ctx = LocalContext.current
    val letter = g.name.trim().firstOrNull()?.toString() ?: "#"
    val unit = quote?.unit
    val sub = if (unit != null && unit > 0) unit * g.holdNum else null
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onCopyGid)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(FireDesign.SurfaceMuted),
            contentAlignment = Alignment.Center,
        ) {
            if (g.coverPicUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(ctx)
                        .data(g.coverPicUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = g.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(letter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = FireDesign.InkMuted)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                g.name.ifBlank { "未命名" },
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = FireDesign.Ink,
            )
            Text(
                buildString {
                    append("持有 ${g.holdNum}")
                    if (g.consignNum > 0) append(" · 寄售 ${g.consignNum}")
                    if (g.lockCount > 0) append(" · 锁 ${g.lockCount}")
                },
                fontSize = 11.sp,
                color = FireDesign.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (sub != null) "¥${fmtMoney(sub)}" else "--",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = FireDesign.Ink,
            )
            Text(
                if (unit != null) "¥${fmtMoney(unit)}" else "GID ${g.id}",
                fontSize = 10.sp,
                color = FireDesign.InkMuted,
            )
        }
    }
}

@Composable
internal fun QueryPane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    val depths = AppViewModel.QUERY_DEPTHS
    fun fmtPrice(p: Double): String {
        val r = kotlin.math.round(p)
        return if (kotlin.math.abs(p - r) < 0.005) r.toInt().toString()
        else String.format("%.2f", p)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            !s.iboxLoggedIn -> IboxLoginCard(vm, s)
            s.queryGid <= 0 -> {
            Text(
                "搜索藏品后查挂单 / 求购价位分布",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CollSearchBox(
                modifier = Modifier.weight(1f),
                query = s.collSearch,
                hits = s.collHits,
                label = "搜索藏品",
                onQuery = { vm.searchColl(it) },
                onPick = { vm.pickColl(it, "query") },
                onFetchRecent = { vm.fetchRecentCollections(reset = true) },
                onLoadMoreRecent = { vm.fetchRecentCollections(reset = false) },
                recentLoading = s.collRecentLoading,
                recentHasMore = s.collRecentHasMore,
                searchMode = s.collSearchMode,
            )
            }
            else -> {
        // 藏品 + 类型 + 深度（紧凑）
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    s.queryCname.ifBlank { "GID ${s.queryGid}" },
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("GID ${s.queryGid}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = {
                vm.update {
                    queryGid = 0
                    queryCname = ""
                    queryTiers = emptyList()
                    queryScanned = 0
                    queryApiTotal = 0
                    queryProgressMsg = ""
                }
            }) { Text("重选", fontSize = 12.sp) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ModeChip(Modifier.weight(1f), "查求购", s.queryKind == "purchase") {
                vm.update {
                    queryKind = "purchase"
                    queryTiers = emptyList()
                    queryScanned = 0
                    queryProgressMsg = ""
                }
            }
            ModeChip(Modifier.weight(1f), "查挂单", s.queryKind == "consignment") {
                vm.update {
                    queryKind = "consignment"
                    queryTiers = emptyList()
                    queryScanned = 0
                    queryProgressMsg = ""
                }
            }
        }
        Text("深度", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        depths.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { d ->
                    ModeChip(Modifier.weight(1f), "$d", s.queryDepth == d) {
                        vm.update { queryDepth = d }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (s.queryProgressMsg.isNotBlank()) {
            Text(s.queryProgressMsg, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
        }

        // 结果整理区：汇总 + 全量价位表（可滚）
        if (s.queryTiers.isNotEmpty() || s.queryScanned > 0) {
            val tiers = s.queryTiers
            val totalCnt = tiers.sumOf { it.count }.coerceAtLeast(s.queryScanned)
            val low = tiers.minOfOrNull { it.price }
            val high = tiers.maxOfOrNull { it.price }
            val top = tiers.maxByOrNull { it.count }
            AppCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        buildString {
                            append(if (s.queryKind == "purchase") "求购" else "挂单")
                            append("整理 · ${s.queryScanned} 单")
                            if (s.queryApiTotal > 0) append(" / 接口 ${s.queryApiTotal}")
                            append(" · ${tiers.size} 价位")
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val sb = StringBuilder()
                            sb.appendLine("${s.queryCname} (${s.queryGid})")
                            sb.appendLine(
                                "${if (s.queryKind == "purchase") "求购" else "挂单"} ${s.queryScanned} 单 · ${tiers.size} 价位",
                            )
                            if (low != null && high != null) {
                                sb.appendLine("最低 ¥${fmtPrice(low)} · 最高 ¥${fmtPrice(high)}")
                            }
                            sb.appendLine("价格\t数量\t占比")
                            tiers.forEach { t ->
                                val pct = if (totalCnt > 0) t.count * 100.0 / totalCnt else 0.0
                                sb.appendLine("¥${fmtPrice(t.price)}\t${t.count}\t${String.format("%.1f", pct)}%")
                            }
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("query-tiers", sb.toString()))
                            Toast.makeText(ctx, "价位表已复制", Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) { Text("复制表", fontSize = 12.sp) }
                }
                if (low != null && high != null) {
                    Text(
                        buildString {
                            append("最低 ¥${fmtPrice(low)} · 最高 ¥${fmtPrice(high)}")
                            if (top != null) append(" · 最多 ¥${fmtPrice(top.price)}×${top.count}")
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // 表头
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, FireDesign.ChipShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("价格", Modifier.weight(1.2f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text("数量", Modifier.weight(0.8f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text("占比", Modifier.weight(0.8f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text("累计", Modifier.weight(0.9f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            val cumList = remember(tiers) {
                var c = 0
                tiers.map { c += it.count; c }
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                items(tiers.size) { idx ->
                    val t = tiers[idx]
                    val cum = cumList.getOrElse(idx) { t.count }
                    val pct = if (totalCnt > 0) t.count * 100.0 / totalCnt else 0.0
                    val bg = if (idx % 2 == 0) Color.Transparent else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(bg)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("¥${fmtPrice(t.price)}", Modifier.weight(1.2f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("${t.count}", Modifier.weight(0.8f), fontSize = 13.sp)
                        Text(
                            "${String.format("%.1f", pct)}%",
                            Modifier.weight(0.8f),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "$cum",
                            Modifier.weight(0.9f),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
            Text(
                "点下方开始后，按价格整理挂单/求购数量",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }

        if (s.queryRunning) {
            Button(
                onClick = { vm.stopFire(ctx, "query") },
                modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
                colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
            ) { Text("停止查询", fontSize = 13.sp) }
        } else {
            Button(
                onClick = { vm.startQueryLocal() },
                enabled = s.isVip || s.isAdmin,
                modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            ) {
                Text(
                    if (s.queryKind == "purchase") "开始查求购" else "开始查挂单",
                    fontSize = 13.sp,
                )
            }
        }
        } // else query detail
        } // when
    }
}

@Composable
private fun ModeChip(modifier: Modifier, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier
            .background(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                FireDesign.ChipShape,
            )
            .border(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary else FireDesign.Border,
                FireDesign.ChipShape,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ProfilePane(vm: AppViewModel, s: UiState) {
    val ctx = LocalContext.current
    val view = LocalView.current
    Column(
        Modifier
            .fillMaxSize()
            .background(FireDesign.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = FireDesign.ScreenH)
            .padding(top = 0.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("我的", style = MaterialTheme.typography.headlineMedium, color = FireDesign.Ink)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(FireDesign.TileShape)
                .background(FireDesign.Brand)
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                s.siteUser.ifBlank { "未登录" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = FireDesign.OnBrand,
            )
            Text(
                buildString {
                    append(if (s.isVip || s.isAdmin) "VIP" else "非 VIP")
                    when {
                        s.isYearVip || s.isAdmin -> append(" · 年卡")
                        s.isMonthVip -> append(" · 月卡")
                    }
                    if (s.vipExpiresAt.isNotBlank()) append(" · 到期 ${s.vipExpiresAt.take(10)}")
                },
                style = MaterialTheme.typography.labelSmall,
                color = FireDesign.OnBrand.copy(alpha = 0.65f),
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    performFireHaptic(view, FireHaptic.Tap)
                    vm.refreshAllQuotas()
                }) {
                    Text("刷新额度", color = FireDesign.OnBrand, style = MaterialTheme.typography.labelLarge)
                }
                TextButton(onClick = {
                    performFireHaptic(view, FireHaptic.Danger)
                    vm.siteLogout()
                }) {
                    Text("退出网站", color = FireDesign.OnBrand.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        SectionCard("应用更新") {
            Text(
                "当前版本 ${vm.localVersionName()} (${vm.localVersionCode()})",
                style = MaterialTheme.typography.bodySmall,
                color = FireDesign.InkMuted,
            )
            if (s.updateCheckMsg.isNotBlank()) {
                Text(s.updateCheckMsg, style = MaterialTheme.typography.bodySmall, color = FireDesign.Ink)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    performFireHaptic(view, FireHaptic.Tap)
                    vm.checkAppUpdate(silent = false)
                },
                modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = FireDesign.Ink),
                border = BorderStroke(1.dp, FireDesign.BorderSubtle),
            ) { Text("检查更新", style = MaterialTheme.typography.labelLarge) }
        }
        SectionCard("后台与通知") {
            BackgroundMasterCard(vm, s)
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = FireDesign.BorderSubtle, thickness = 0.5.dp)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("成功通知", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "公告锁/捡漏/抢合等成功时弹出",
                        style = MaterialTheme.typography.labelSmall,
                        color = FireDesign.InkMuted,
                    )
                }
                Switch(
                    checked = s.successNotifyEnabled,
                    onCheckedChange = { vm.setSuccessNotifyEnabled(it) },
                )
            }
        }
        if (s.appPlatform == "newbee") {
            SectionCard("NewBee 账号") {
                if (s.nbLoggedIn) {
                    Text(
                        buildString {
                            if (s.nbUid > 0) append("UID ${s.nbUid}")
                            if (s.nbMobile.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append(s.nbMobile)
                            }
                            if (s.nbNickname.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append(s.nbNickname)
                            }
                            if (isEmpty()) append("已登录")
                        },
                        fontSize = 13.sp,
                    )
                    Text(
                        s.nbToken.take(24) + if (s.nbToken.length > 24) "\u2026" else "",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { vm.nbLogout() }) { Text("退出 NewBee", fontSize = 12.sp) }
                } else NbLoginCard(vm, s)
            }
            SectionCard("iBox 账号（另一平台）") {
                if (s.iboxLoggedIn) {
                    Text("UID ${s.uid} · 已登录", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { vm.iboxLogout() }) { Text("退出 iBox", fontSize = 12.sp) }
                } else {
                    Text("未登录 iBox（切到 iBox 平台后使用）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            SectionCard("iBox 账号") {
                if (s.iboxLoggedIn) {
                    Text("UID ${s.uid}", fontSize = 13.sp)
                    Text(s.token.take(24) + if (s.token.length > 24) "\u2026" else "", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { copyIboxToken(ctx, s.token) }, modifier = Modifier.weight(1f).height(FireDesign.BtnH), shape = FireDesign.BtnShape) {
                            Icon(Icons.Filled.Share, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("复制 Token", fontSize = 12.sp)
                        }
                        TextButton(onClick = { vm.iboxLogout() }) { Text("退出 iBox", fontSize = 12.sp) }
                    }
                } else IboxLoginCard(vm, s)
            }
            SectionCard("NewBee 账号（另一平台）") {
                if (s.nbLoggedIn) {
                    Text(
                        buildString {
                            if (s.nbMobile.isNotBlank()) append(s.nbMobile)
                            else if (s.nbUid > 0) append("UID ${s.nbUid}")
                            else append("已登录")
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { vm.nbLogout() }) { Text("退出 NewBee", fontSize = 12.sp) }
                } else {
                    Text("未登录 NewBee（切到 NewBee 平台后使用）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SectionCard("易代理 API") {
            Text(
                "已内置网站默认提取链接；登录会员后会同步你在网页保存的链接",
                style = MaterialTheme.typography.labelSmall,
                color = FireDesign.InkMuted,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                s.proxyApi,
                { v -> vm.update { proxyApi = v }; vm.persist() },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("提取链接") },
                shape = FireDesign.FieldShape,
                textStyle = MaterialTheme.typography.bodySmall,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = FireDesign.Bg,
                    unfocusedContainerColor = FireDesign.Bg,
                    focusedBorderColor = FireDesign.Border,
                    unfocusedBorderColor = FireDesign.BorderSubtle,
                    cursorColor = FireDesign.Ink,
                ),
            )
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(FireDesign.TileShape)
            .background(FireDesign.Surface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = FireDesign.Ink)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SelectableRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    Text(label, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).background(bg, RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp), fontSize = 12.sp)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkerPicker(workers: Int, onPick: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf(1, 3, 5, 6, 10, 12, 20)
    ExposedDropdownMenuBox(expanded, { expanded = it }) {
        OutlinedTextField("$workers 线程", {}, readOnly = true, label = { Text("并发") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor().width(140.dp), shape = FireDesign.FieldShape)
        ExposedDropdownMenu(expanded, { expanded = false }) {
            options.forEach { n -> DropdownMenuItem(text = { Text("$n 线程") }, onClick = { onPick(n); expanded = false }) }
        }
    }
}
