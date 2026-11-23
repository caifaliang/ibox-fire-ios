package com.ibox.fire.ops.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ibox.fire.ops.OpsUiState
import com.ibox.fire.ops.OpsViewModel
import com.ibox.fire.ops.data.OpsAccount
import com.ibox.fire.ops.data.OpsPlatform
import com.ibox.fire.proxy.ProxyPool

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpsApp(vm: OpsViewModel) {
    val s by vm.state.collectAsState()
    DisposableEffect(Unit) {
        vm.startBotUiPolling()
        onDispose { vm.stopBotUiPolling() }
    }
    IboxFireTheme {
        if (!s.siteLoggedIn) {
            OpsSiteLoginScreen(vm, s)
            return@IboxFireTheme
        }
        Scaffold(
            containerColor = FireDesign.Bg,
            topBar = {
                TopAppBar(
                    title = {
                        val workLabel = (IBX_WORK_TABS + NB_WORK_TABS)
                            .firstOrNull { it.id == s.platformWorkTab }?.label
                        val workIsNb = s.platformWorkTab.startsWith("nb_")
                        val h5Plat = when (s.h5ParkPlatform) {
                            OpsPlatform.IBOX.id -> "iBox H5"
                            OpsPlatform.NEWBEE.id -> "NewBee H5"
                            else -> null
                        }
                        val title = when {
                            s.tab == 1 && workLabel != null ->
                                if (workIsNb) "NB$workLabel" else workLabel
                            s.tab == 0 -> "账号"
                            s.tab == 1 -> "平台"
                            s.tab == 2 -> "日志"
                            s.tab == 3 && h5Plat != null -> h5Plat
                            s.tab == 3 -> "官方H5"
                            else -> "数藏撸子科技"
                        }
                        Column {
                            Text(title, fontWeight = FontWeight.Bold)
                            Text(
                                when {
                                    s.running -> "并行抢合中 · ${s.accounts.count { it.selected }} 号"
                                    s.tradeRunning -> "批量交易中 · ${s.accounts.count { it.selected }} 号"
                                    s.tab == 1 && workLabel != null -> "点返回回科技入口"
                                    s.tab == 3 && h5Plat != null -> "点账号进入 · 返回选平台"
                                    s.tab == 3 -> "选 iBox / NewBee 平台"
                                    else -> buildString {
                                        append(s.siteUser.ifBlank { "会员" })
                                        append(" · ")
                                        append(
                                            when {
                                                s.isAdmin -> "管理员"
                                                s.isYearVip -> "年卡"
                                                s.isMonthVip -> "月卡"
                                                s.isVip -> "VIP"
                                                else -> "非VIP"
                                            },
                                        )
                                        append(" · 号池 ${s.accounts.size}")
                                    }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = FireDesign.InkSecondary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = FireDesign.Surface,
                        titleContentColor = FireDesign.Ink,
                    )
                )
            },
            bottomBar = {
                NavigationBar(containerColor = FireDesign.Surface) {
                    val items = listOf(
                        Triple(0, "账号", Icons.Filled.AccountCircle),
                        Triple(1, "平台", Icons.Filled.PlayArrow),
                        Triple(2, "日志", Icons.Filled.List),
                        Triple(3, "官方H5", Icons.Filled.Home),
                    )
                    items.forEach { (idx, label, icon) ->
                        NavigationBarItem(
                            selected = s.tab == idx,
                            onClick = { vm.setTab(idx) },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = FireDesign.Ink,
                                selectedTextColor = FireDesign.Ink,
                                indicatorColor = FireDesign.BrandSubtle,
                            )
                        )
                    }
                }
            }
        ) { pad ->
            Column(
                Modifier
                    .padding(pad)
                    .fillMaxSize()
            ) {
                if (s.botBannerLevel != "hidden") {
                    val bg = when (s.botBannerLevel) {
                        "red" -> Color(0xFFB91C1C)
                        "orange" -> Color(0xFFC2410C)
                        "yellow" -> Color(0xFFA16207)
                        else -> Color(0xFF15803D)
                    }
                    Surface(color = bg, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = s.botBannerText.ifBlank { "机器人状态异常" },
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (s.status.isNotBlank()) {
                    StatusBanner(s.status, s.statusIsError)
                }
                when (s.tab) {
                    0 -> AccountsTab(vm, s)
                    1 -> PlatformTab(vm, s)
                    2 -> LogsTab(vm, s)
                    else -> OfficialH5Tab(vm, s)
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(text: String, err: Boolean) {
    Surface(
        color = if (err) FireDesign.DangerSoft else FireDesign.AccentSoft,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            color = if (err) FireDesign.Danger else FireDesign.Accent,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(FireDesign.CardShape)
            .background(FireDesign.Surface)
            .border(1.dp, FireDesign.Border, FireDesign.CardShape)
            .padding(FireDesign.CardPad),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = FireDesign.Ink,
    unfocusedBorderColor = FireDesign.Border,
    focusedContainerColor = FireDesign.Surface,
    unfocusedContainerColor = FireDesign.Surface,
)

@Composable
private fun OpsSiteLoginScreen(vm: OpsViewModel, s: OpsUiState) {
    Box(
        Modifier
            .fillMaxSize()
            .background(FireDesign.Bg),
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
            Text(
                "数藏撸子科技",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = FireDesign.Ink,
            )
            Text(
                "登录网站会员 · 与网页额度共用",
                style = MaterialTheme.typography.labelSmall,
                color = FireDesign.InkMuted,
            )
            SectionCard("网站会员") {
                Text(
                    "未登录不可使用本 App；开火需 VIP/管理员",
                    style = MaterialTheme.typography.bodySmall,
                    color = FireDesign.InkSecondary,
                )
                OutlinedTextField(
                    value = s.siteUserInput,
                    onValueChange = vm::setSiteUserInput,
                    label = { Text("网站用户名") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = FireDesign.FieldShape,
                    colors = fieldColors(),
                )
                OutlinedTextField(
                    value = s.sitePassInput,
                    onValueChange = vm::setSitePassInput,
                    label = { Text("密码") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = FireDesign.FieldShape,
                    colors = fieldColors(),
                )
                if (s.siteLoginErr.isNotBlank()) {
                    Text(s.siteLoginErr, color = FireDesign.Danger, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = vm::siteLogin,
                    enabled = !s.siteLoginLoading,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FireDesign.Brand,
                        contentColor = FireDesign.OnBrand,
                    ),
                ) {
                    Text(if (s.siteLoginLoading) "登录中…" else "登录网站会员")
                }
            }
        }
    }
}

@Composable
private fun AccountsTab(vm: OpsViewModel, s: OpsUiState) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = FireDesign.ScreenH, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("网站会员") {
            Text(
                buildString {
                    append(s.siteUser.ifBlank { "已登录" })
                    append(" · ")
                    append(
                        when {
                            s.isAdmin -> "管理员"
                            s.isYearVip -> "年卡"
                            s.isMonthVip -> "月卡"
                            s.isVip -> "VIP"
                            else -> "非VIP（不可开火）"
                        },
                    )
                    if (s.vipExpiresAt.isNotBlank()) append(" · 到期 ${s.vipExpiresAt.take(10)}")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = FireDesign.Ink,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = vm::refreshSiteMe,
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = FireDesign.BtnShape,
                ) { Text("刷新会员") }
                OutlinedButton(
                    onClick = { vm.siteLogout() },
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = FireDesign.BtnShape,
                ) { Text("退出登录", color = FireDesign.Danger) }
            }
        }
        OpsPlatform.all.forEach { p ->
            PlatformAccountSection(vm, s, p)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PlatformAccountSection(vm: OpsViewModel, s: OpsUiState, p: OpsPlatform) {
    val expanded = s.accountsExpandedId == p.id
    val platformAccounts = s.accounts.filter { OpsPlatform.fromId(it.platformId).id == p.id }

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(FireDesign.CardShape)
                .background(FireDesign.Surface)
                .border(1.dp, FireDesign.Border, FireDesign.CardShape)
                .clickable { vm.toggleAccountsPlatform(p.id) }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, fontWeight = FontWeight.SemiBold)
                Text(
                    if (p.accountReady) "${platformAccounts.size} 号 · ${p.subtitle}" else p.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = FireDesign.InkMuted,
                )
            }
        }

        if (expanded) {
            if (!p.accountReady) {
                Text("即将支持", color = FireDesign.InkMuted, style = MaterialTheme.typography.bodyMedium)
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("账号池", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.selectAllInPlatform(p.id, true) }) { Text("全选") }
                    TextButton(onClick = { vm.selectAllInPlatform(p.id, false) }) { Text("清空选中") }
                    if (p == OpsPlatform.IBOX || p == OpsPlatform.NEWBEE) {
                        TextButton(
                            onClick = { vm.verifyPlatform(p.id) },
                            enabled = !s.verifying,
                        ) { Text(if (s.verifying) "验活中…" else "一键验活") }
                    }
                }

                if (platformAccounts.isEmpty()) {
                    Text(
                        if (p == OpsPlatform.NEWBEE) "暂无账号。下方密码登录或贴 Token。"
                        else "暂无账号。短信登录、贴 Token，或 QQ 上号后拉取。",
                        color = FireDesign.InkMuted,
                    )
                } else {
                    platformAccounts.forEach { a ->
                        AccountRow(vm, a, s.fireResults[a.id], s.verifying)
                    }
                }

                if (p == OpsPlatform.IBOX) {
                    LoginPipelineCards(vm, s)
                } else if (p == OpsPlatform.NEWBEE) {
                    NewbeeTokenCard(vm, s)
                }
            }
        }
    }
}

@Composable
private fun NewbeeTokenCard(vm: OpsViewModel, s: OpsUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("密码上号（网站 OCR）") {
            Text(
                "走 /api/newbee/login，与用户版相同；成功写入 NewBee 号池。",
                style = MaterialTheme.typography.bodySmall,
                color = FireDesign.InkSecondary,
            )
            OutlinedTextField(
                value = s.phone,
                onValueChange = vm::setPhone,
                label = { Text("手机号") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
                colors = fieldColors(),
            )
            OutlinedTextField(
                value = s.nbPassInput,
                onValueChange = vm::setNbPassInput,
                label = { Text("密码") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = FireDesign.FieldShape,
                colors = fieldColors(),
            )
            if (s.nbLoginErr.isNotBlank()) {
                Text(s.nbLoginErr, color = FireDesign.Danger, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = vm::nbLoginByPassword,
                enabled = !s.loginLoading,
                modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
                colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Brand, contentColor = FireDesign.OnBrand),
            ) {
                Text(if (s.loginLoading) "登录中…" else "登录并加入号池")
            }
        }
        SectionCard("贴 Token 上号") {
            Text(
                "粘贴 NewBee Token，可进官方 H5 / 科技开火。",
                style = MaterialTheme.typography.bodySmall,
                color = FireDesign.InkSecondary,
            )
            OutlinedTextField(
                value = s.tokenInput,
                onValueChange = vm::setTokenInput,
                label = { Text("NewBee Token") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                shape = FireDesign.FieldShape,
                colors = fieldColors(),
            )
            OutlinedTextField(
                value = s.noteInput,
                onValueChange = vm::setNoteInput,
                label = { Text("备注（可选）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
                colors = fieldColors(),
            )
            Button(
                onClick = vm::addToken,
                enabled = !s.loginLoading && s.tokenInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
                colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Brand, contentColor = FireDesign.OnBrand),
            ) {
                Text(if (s.loginLoading) "添加中…" else "添加 NewBee 账号")
            }
        }
    }
}

@Composable
private fun OfficialH5Tab(vm: OpsViewModel, s: OpsUiState) {
    val park = s.h5ParkPlatform
    if (park.isBlank()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = FireDesign.ScreenH, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(FireDesign.TileGap),
        ) {
            Text(
                "官方H5",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = FireDesign.Ink,
            )
            Text(
                "选平台 → 选账号进入 · 与用户版同一套注入",
                style = MaterialTheme.typography.labelSmall,
                color = FireDesign.InkMuted,
            )
            listOf(OpsPlatform.IBOX, OpsPlatform.NEWBEE).forEach { p ->
                val count = s.accounts.count { OpsPlatform.fromId(it.platformId).id == p.id }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = FireDesign.TileMinH)
                        .clip(FireDesign.TileShape)
                        .background(if (p == OpsPlatform.IBOX) FireDesign.Brand else FireDesign.Surface)
                        .border(
                            width = if (p == OpsPlatform.IBOX) 0.dp else 1.dp,
                            color = if (p == OpsPlatform.IBOX) Color.Transparent else FireDesign.Border,
                            shape = FireDesign.TileShape,
                        )
                        .clickable { vm.setH5ParkPlatform(p.id) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        "${p.title} 平台",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (p == OpsPlatform.IBOX) FireDesign.OnBrand else FireDesign.Ink,
                    )
                    Text(
                        if (count > 0) "$count 个账号可进" else "暂无账号 · 先到「账号」页添加",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (p == OpsPlatform.IBOX) FireDesign.OnBrand.copy(alpha = 0.65f) else FireDesign.InkMuted,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        return
    }
    val platform = OpsPlatform.fromId(park)
    val list = s.accounts.filter { OpsPlatform.fromId(it.platformId).id == platform.id }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = FireDesign.ScreenH, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.setH5ParkPlatform("") }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.KeyboardArrowLeft, contentDescription = "返回", tint = FireDesign.Ink)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "${platform.title} 官方H5",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = FireDesign.Ink,
                )
                Text(
                    "点账号进入 · 后台保活",
                    style = MaterialTheme.typography.labelSmall,
                    color = FireDesign.InkMuted,
                )
            }
        }
        if (list.isEmpty()) {
            Text(
                "该平台暂无账号。请到「账号」页展开 ${platform.title} 添加。",
                color = FireDesign.InkMuted,
            )
        } else {
            list.forEach { a ->
                val tag = vm.accountTag(a)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(FireDesign.CardShape)
                        .background(FireDesign.Surface)
                        .border(1.dp, FireDesign.Border, FireDesign.CardShape)
                        .clickable { vm.openH5(a) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tag, fontWeight = FontWeight.SemiBold, color = FireDesign.Ink)
                        Text(
                            "uid ${a.uid}".takeIf { a.uid > 0 } ?: a.id.take(8),
                            style = MaterialTheme.typography.labelSmall,
                            color = FireDesign.InkMuted,
                        )
                    }
                    Text("进入", color = FireDesign.Accent, fontWeight = FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LoginPipelineCards(vm: OpsViewModel, s: OpsUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("短信上号（网站极验）") {
            Text(
                "发码走 /api/snipe/send-sms-auto，与用户版 Fire 同一套极验，需等十几秒。",
                style = MaterialTheme.typography.bodySmall,
                color = FireDesign.InkSecondary,
            )
            OutlinedTextField(
                value = s.phone, onValueChange = vm::setPhone,
                label = { Text("手机号") }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, shape = FireDesign.FieldShape, colors = fieldColors()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = s.code, onValueChange = vm::setCode,
                    label = { Text("验证码") }, modifier = Modifier.weight(1f),
                    singleLine = true, shape = FireDesign.FieldShape, colors = fieldColors()
                )
                OutlinedButton(
                    onClick = vm::sendSms,
                    enabled = !s.smsLoading,
                    modifier = Modifier.height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) {
                    Text(if (s.smsLoading) "极验中…" else "发码")
                }
            }
            if (s.smsSent) {
                Text("验证码已发送", color = FireDesign.Success, style = MaterialTheme.typography.bodySmall)
            }
            OutlinedTextField(
                value = s.noteInput, onValueChange = vm::setNoteInput,
                label = { Text("备注（客户名/群名）") }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, shape = FireDesign.FieldShape, colors = fieldColors()
            )
            Button(
                onClick = vm::loginSms,
                enabled = !s.loginLoading,
                modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
                colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Brand, contentColor = FireDesign.OnBrand)
            ) {
                Text(if (s.loginLoading) "登录中…" else "登录并加入账号池")
            }
        }

        SectionCard("粘贴 Token") {
            OutlinedTextField(
                value = s.tokenInput, onValueChange = vm::setTokenInput,
                label = { Text("JWT Token") }, modifier = Modifier.fillMaxWidth(),
                minLines = 2, shape = FireDesign.FieldShape, colors = fieldColors()
            )
            OutlinedButton(
                onClick = vm::addToken,
                enabled = !s.loginLoading,
                modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                shape = FireDesign.BtnShape,
            ) { Text("校验并添加") }
        }

        SectionCard("云端同步（QQ 上号）") {
            OutlinedTextField(
                value = s.opsSecret, onValueChange = vm::setOpsSecret,
                label = { Text("Ops Secret（同 bot_secret）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true, shape = FireDesign.FieldShape, colors = fieldColors()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = vm::syncPull, modifier = Modifier.weight(1f).height(44.dp), shape = FireDesign.BtnShape) {
                    Text("拉取云端")
                }
                OutlinedButton(onClick = vm::syncPush, modifier = Modifier.weight(1f).height(44.dp), shape = FireDesign.BtnShape) {
                    Text("推送本地")
                }
            }
            Text(
                "点「显示登录二维码」→ 用【机器人QQ】扫本页。WiFi 被代理时请打开手机流量。",
                style = MaterialTheme.typography.bodySmall,
                color = FireDesign.InkMuted,
            )
            if (s.botStatusText.isNotBlank()) {
                Text(
                    s.botStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (s.statusIsError && s.botBusy.not()) FireDesign.Danger else FireDesign.Ink,
                )
            }
            val qrBytes = s.botQrPng
            if (qrBytes != null) {
                val bmp = remember(qrBytes) {
                    BitmapFactory.decodeByteArray(qrBytes, 0, qrBytes.size)
                }
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "登录二维码",
                        modifier = Modifier
                            .size(240.dp)
                            .background(Color.White)
                            .padding(8.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text("二维码损坏，请再点一次", color = FireDesign.Danger, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Text(
                    if (s.botBusy) "正在出码…" else "下方出码后用机器人 QQ 扫",
                    style = MaterialTheme.typography.bodySmall,
                    color = FireDesign.InkMuted,
                )
            }
            Button(
                onClick = { vm.refreshBotQr(silent = false) },
                enabled = s.opsSecret.isNotBlank() && !s.botBusy,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = FireDesign.BtnShape,
            ) {
                Text(if (s.botBusy) "出码中…" else "显示登录二维码")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = vm::wakeBot,
                    enabled = !s.botBusy,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = FireDesign.BtnShape,
                ) {
                    Text(if (s.botBusy) "处理中…" else "掉线时一键上线")
                }
                OutlinedButton(
                    onClick = vm::refreshBotStatus,
                    enabled = !s.botBusy,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = FireDesign.BtnShape,
                ) {
                    Text("刷新状态")
                }
            }
        }
    }
}

@Composable
private fun AccountRow(vm: OpsViewModel, a: OpsAccount, lastGot: Int?, verifying: Boolean) {
    val h5Ready = OpsPlatform.fromId(a.platformId).h5Ready
    var confirmDelete by remember { mutableStateOf(false) }
    var showSecrets by remember { mutableStateOf(false) }
    val hasSecrets = a.payPassword.isNotBlank() || a.consignPassword.isNotBlank()
    val aliveColor = when (a.alive) {
        true -> FireDesign.Success
        false -> FireDesign.Danger
        null -> FireDesign.InkMuted
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除账号") },
            text = {
                Text(
                    buildString {
                        append("确认删除 ")
                        append(a.phone.ifBlank { "uid=${a.uid}" })
                        append("？删除后需重新登录/导入。")
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        vm.removeAccount(a.id)
                    },
                ) { Text("删除", color = FireDesign.Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            },
        )
    }
    if (showSecrets) {
        AccountSecretsDialog(
            account = a,
            onDismiss = { showSecrets = false },
            onSave = { pay, consign ->
                vm.saveAccountSecrets(a.id, pay, consign)
                showSecrets = false
            },
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(FireDesign.CardShape)
            .background(FireDesign.Surface)
            .border(1.dp, FireDesign.Border, FireDesign.CardShape)
            .clickable { vm.toggleSelect(a.id) }
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = a.selected, onCheckedChange = { vm.toggleSelect(a.id) })
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(aliveColor)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    buildString {
                        append(a.phone.ifBlank { "uid=${a.uid}" })
                        if (a.note.isNotBlank()) append(" · ${a.note}")
                        if (hasSecrets) append(" · 已配密码")
                    },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${a.source.uppercase()} · ${a.token.take(18)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = FireDesign.InkMuted,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
                if (lastGot != null) {
                    Text("上次到手 $lastGot", color = FireDesign.Success, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            TextButton(onClick = { vm.verifyOne(a.id) }, enabled = !verifying) { Text("验活") }
            TextButton(onClick = { vm.openH5(a) }, enabled = h5Ready) { Text("H5") }
            TextButton(onClick = { vm.copyToken(a) }) { Text("复制token") }
            TextButton(onClick = { showSecrets = true }) { Text("设置") }
            TextButton(onClick = { confirmDelete = true }) { Text("删") }
        }
    }
}

@Composable
private fun AccountSecretsDialog(
    account: OpsAccount,
    onDismiss: () -> Unit,
    onSave: (payPassword: String, consignPassword: String) -> Unit,
) {
    var pay by remember(account.id) { mutableStateOf(account.payPassword) }
    var consign by remember(account.id) { mutableStateOf(account.consignPassword) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                buildString {
                    append("账号设置 · ")
                    append(account.phone.ifBlank { "uid=${account.uid}" })
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "本机保存，不上传云端。供后续批量捡漏（支付密码）与卖求购/上架（寄售密码）。",
                    style = MaterialTheme.typography.labelSmall,
                    color = FireDesign.InkMuted,
                )
                OutlinedTextField(
                    value = pay,
                    onValueChange = { pay = it },
                    label = { Text("支付密码") },
                    placeholder = { Text("汇付钱包，可留空") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                OutlinedTextField(
                    value = consign,
                    onValueChange = { consign = it },
                    label = { Text("寄售密码") },
                    placeholder = { Text("卖求购/上架，可留空") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(pay, consign) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun PlatformTab(vm: OpsViewModel, s: OpsUiState) {
    val work = s.platformWorkTab
    // 进入功能页：整页工作台（与 User 科技一致），点返回才回模块入口
    if (work.isNotBlank()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = FireDesign.ScreenH, vertical = 4.dp),
        ) {
            if (work.startsWith("nb_")) {
                OpsNewbeeFeaturePage(vm, s, work)
            } else {
                OpsIboxFeaturePage(vm, s, work)
            }
            Spacer(Modifier.height(12.dp))
        }
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = FireDesign.ScreenH, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OpsPlatform.all.forEach { p ->
            PlatformFireSection(vm, s, p)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PlatformFireSection(vm: OpsViewModel, s: OpsUiState, p: OpsPlatform) {
    val expanded = s.platformExpandedId == p.id

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(FireDesign.CardShape)
                .background(FireDesign.Surface)
                .border(1.dp, FireDesign.Border, FireDesign.CardShape)
                .clickable { vm.togglePlatformPanel(p.id) }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, fontWeight = FontWeight.SemiBold)
                Text(
                    p.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = FireDesign.InkMuted,
                )
            }
        }

        if (expanded) {
            when (p) {
                OpsPlatform.IBOX -> IboxTechHub(vm)
                OpsPlatform.NEWBEE -> NewbeeTechHub(vm)
                else -> Text(
                    "即将支持",
                    color = FireDesign.InkMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** 与 User 科技模块对齐：仅入口瓷砖，点击后进入功能页 */
private data class OpsTechTile(
    val id: String,
    val label: String,
    val hint: String,
)

private val IBX_WORK_TABS = listOf(
    OpsTechTile("synth", "抢合", "合成开火"),
    OpsTechTile("buy", "捡漏", "批量捡漏"),
    OpsTechTile("sell", "卖求购", "批量卖出"),
    OpsTechTile("unlist", "上下架", "批量上下架"),
    OpsTechTile("presale", "抢购", "列表开火"),
)

private val NB_WORK_TABS = listOf(
    OpsTechTile("nb_synth", "抢合", "多号并行合成"),
    OpsTechTile("nb_snipe", "捡漏", "多号并行捡漏"),
    OpsTechTile("nb_presale", "抢购", "多号并行首发"),
)

@Composable
private fun IboxTechHub(vm: OpsViewModel) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(FireDesign.TileGap),
    ) {
        Text(
            "iBox科技",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = FireDesign.Ink,
        )
        Text(
            "点模块进入 · ${IBX_WORK_TABS.size} 项 · 不默认展开",
            style = MaterialTheme.typography.labelSmall,
            color = FireDesign.InkMuted,
        )
        IBX_WORK_TABS.chunked(2).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FireDesign.TileGap),
            ) {
                row.forEach { tile ->
                    OpsFeatureTile(
                        tile = tile,
                        accent = tile.id == "synth",
                        onClick = { vm.setPlatformWorkTab(tile.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun OpsFeatureTile(
    tile: OpsTechTile,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (accent) FireDesign.Brand else FireDesign.Surface
    val fg = if (accent) FireDesign.OnBrand else FireDesign.Ink
    val muted = if (accent) FireDesign.OnBrand.copy(alpha = 0.55f) else FireDesign.InkMuted
    Column(
        modifier
            .heightIn(min = FireDesign.TileMinH)
            .clip(FireDesign.TileShape)
            .background(bg)
            .border(
                width = if (accent) 0.dp else 1.dp,
                color = if (accent) Color.Transparent else FireDesign.Border,
                shape = FireDesign.TileShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            tile.label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            tile.hint,
            style = MaterialTheme.typography.labelSmall,
            color = muted,
            modifier = Modifier.padding(top = 6.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NewbeeTechHub(vm: OpsViewModel) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(FireDesign.TileGap),
    ) {
        Text(
            "NewBee科技",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = FireDesign.Ink,
        )
        Text(
            "点模块进入 · ${NB_WORK_TABS.size} 项 · 多号并行",
            style = MaterialTheme.typography.labelSmall,
            color = FireDesign.InkMuted,
        )
        NB_WORK_TABS.chunked(2).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FireDesign.TileGap),
            ) {
                row.forEach { tile ->
                    OpsFeatureTile(
                        tile = tile,
                        accent = tile.id == "nb_synth",
                        onClick = { vm.setPlatformWorkTab(tile.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun OpsIboxFeaturePage(vm: OpsViewModel, s: OpsUiState, tab: String) {
    val meta = IBX_WORK_TABS.firstOrNull { it.id == tab } ?: IBX_WORK_TABS.first()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { vm.setPlatformWorkTab("") },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.Filled.KeyboardArrowLeft,
                    contentDescription = "返回科技",
                    tint = FireDesign.Ink,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    meta.label,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = FireDesign.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    meta.hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = FireDesign.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when (tab) {
            "buy" -> IboxBatchTradePanel(vm, s, kind = "buy")
            "sell" -> IboxBatchTradePanel(vm, s, kind = "sell")
            "unlist" -> IboxUnlistPanel(vm, s)
            "presale" -> IboxPresalePanel(vm, s)
            else -> IboxSynthPanel(vm, s)
        }
    }
}

@Composable
private fun OpsNewbeeFeaturePage(vm: OpsViewModel, s: OpsUiState, tab: String) {
    val meta = NB_WORK_TABS.firstOrNull { it.id == tab } ?: NB_WORK_TABS.first()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { vm.setPlatformWorkTab("") },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.Filled.KeyboardArrowLeft,
                    contentDescription = "返回科技",
                    tint = FireDesign.Ink,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "NB · ${meta.label}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = FireDesign.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    meta.hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = FireDesign.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when (tab) {
            "nb_snipe" -> NbSnipePanel(vm, s)
            "nb_presale" -> NbPresalePanel(vm, s)
            else -> NbSynthPanel(vm, s)
        }
    }
}

@Composable
private fun NbSynthPanel(vm: OpsViewModel, s: OpsUiState) {
    val selCount = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.NEWBEE
    }
    val item = s.nbSynthSelected
    var listExpanded by remember { mutableStateOf(s.nbSynthListExpanded || item == null) }
    LaunchedEffect(item?.id, s.nbSynthListExpanded) {
        listExpanded = s.nbSynthListExpanded || item == null
    }
    FireSectionCard("NB 抢合") {
        Text(
            "已选 $selCount 号 · 提前0.8s · 本机+易代理并发",
            style = MaterialTheme.typography.labelSmall,
            color = FireDesign.InkMuted,
        )
        if (selCount == 0) {
            Text(
                "请先到「账号」页展开 NewBee 并勾选账号",
                color = FireDesign.Danger,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (s.nbSynthBusy.isNotBlank()) {
            Text(s.nbSynthBusy, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = s.nbSynthBfType == 0,
                onClick = {
                    vm.setNbSynthBfType(0)
                    vm.refreshNbSynthList()
                },
                label = { Text("限时") },
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = s.nbSynthBfType == 1,
                onClick = {
                    vm.setNbSynthBfType(1)
                    vm.refreshNbSynthList()
                },
                label = { Text("常驻") },
                modifier = Modifier.weight(1f),
            )
        }
        if (item != null && !listExpanded) {
            OpsPickedBar(
                title = item.name,
                subtitle = "ID ${item.id}" +
                    (if (item.code.isNotBlank()) " · ${item.code}" else "") +
                    (if (item.startTime.isNotBlank()) " · ${item.startTime}" else ""),
                running = s.tradeRunning,
                onExpand = {
                    listExpanded = true
                    vm.setNbSynthListExpanded(true)
                },
                onClear = {
                    vm.clearNbSynthSelection()
                    listExpanded = true
                },
            )
        } else {
            OutlinedTextField(
                value = s.nbSynthQuery,
                onValueChange = vm::setNbSynthQuery,
                label = { Text("搜索活动") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
                trailingIcon = {
                    IconButton(onClick = vm::refreshNbSynthList) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                    }
                },
            )
            Text(
                if (item == null) "选择活动 · ${s.nbSynthItems.size} 条"
                else "点选更换 · ${s.nbSynthItems.size} 条",
                style = MaterialTheme.typography.labelSmall,
                color = FireDesign.InkMuted,
            )
            CompactPickList(
                modifier = Modifier.heightIn(
                    min = if (item == null) 200.dp else 120.dp,
                    max = if (item == null) 320.dp else 200.dp,
                ),
            ) {
                items(s.nbSynthItems.size, key = { s.nbSynthItems[it].id }) { i ->
                    val p = s.nbSynthItems[i]
                    CompactListRow(
                        title = p.name,
                        meta = "ID ${p.id}" + if (p.startTime.isNotBlank()) " · ${p.startTime}" else "",
                        trailing = if (p.code.isNotBlank()) p.code.take(8) else null,
                        onClick = {
                            vm.selectNbSynth(p)
                            listExpanded = false
                        },
                        showDivider = i < s.nbSynthItems.lastIndex,
                    )
                }
            }
            if (item != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = {
                            listExpanded = false
                            vm.setNbSynthListExpanded(false)
                        },
                    ) { Text("收起列表", fontSize = 11.sp) }
                }
            }
        }
        if (item != null) {
            if (s.nbSynthMaterials.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("材料（开火时自动选取）", style = MaterialTheme.typography.labelSmall, color = FireDesign.InkMuted)
                s.nbSynthMaterials.forEach { m ->
                    Text(
                        "${m.name} · 需${m.need} · 持有${m.owned}",
                        fontSize = 11.sp,
                        color = FireDesign.InkSecondary,
                    )
                }
            }
            OutlinedTextField(
                value = s.nbSynthQty,
                onValueChange = vm::setNbSynthQty,
                label = { Text("每号数量") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            FireSectionCard("开火时间") {
                TimeWheelPicker(
                    s.fireH, s.fireM, s.fireS,
                    onHour = vm::setFireH,
                    onMinute = vm::setFireM,
                    onSecond = vm::setFireS,
                )
            }
            if (s.synthRoute == "proxy") {
                OutlinedTextField(
                    value = s.extractUrl,
                    onValueChange = vm::setExtractUrl,
                    label = { Text("易代理 API") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    shape = FireDesign.FieldShape,
                    textStyle = TextStyle(fontSize = 11.sp),
                )
            }
            Spacer(Modifier.height(8.dp))
            if (s.tradeRunning || s.running) {
                Button(
                    onClick = vm::stopFire,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                ) { Text("停止 NB 抢合") }
            } else {
                Button(
                    onClick = { vm.startNbSynth(immediate = false) },
                    enabled = selCount > 0,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) { Text("定时抢合（$selCount 号 · 提前0.8s）") }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { vm.startNbSynth(immediate = true) },
                    enabled = selCount > 0,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) { Text("立即开火") }
            }
        }
    }
}

@Composable
private fun NbSnipePanel(vm: OpsViewModel, s: OpsUiState) {
    val selCount = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.NEWBEE
    }
    val payReady = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.NEWBEE && it.payPassword.isNotBlank()
    }
    FireSectionCard("NB 捡漏") {
        Text(
            "已选 $selCount 号 · 支付密码就绪 $payReady（账号行「设置」）· fast/batch/cross",
            style = MaterialTheme.typography.labelSmall,
            color = FireDesign.InkMuted,
        )
        if (selCount == 0) {
            Text(
                "请先到「账号」页展开 NewBee 并勾选账号",
                color = FireDesign.Danger,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (s.nbSnipePid <= 0) {
            OutlinedTextField(
                value = s.nbSnipeSearch,
                onValueChange = vm::searchNbSnipe,
                label = { Text("搜索藏品 / 填 PID") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            s.nbSnipeHits.take(10).forEach { hit ->
                Text(
                    buildString {
                        append(hit.name)
                        if (hit.floor.isNotBlank()) append(" · 地板 ${hit.floor}")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.pickNbSnipe(hit) }
                        .padding(vertical = 8.dp),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.nbSnipeName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("PID ${s.nbSnipePid}", style = MaterialTheme.typography.labelSmall, color = FireDesign.InkMuted)
                }
                TextButton(onClick = vm::clearNbSnipeSelection) { Text("重选") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("fast" to "快捷", "batch" to "批量", "cross" to "交叉").forEach { (id, label) ->
                    FilterChip(
                        selected = s.nbSnipeMode == id,
                        onClick = { vm.setNbSnipeMode(id) },
                        label = { Text(label) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Text(
                when (s.nbSnipeMode) {
                    "fast" -> "快捷：地板达标后 fastBuy，间隔 1s"
                    "batch" -> "批量：batchBuy，间隔 2s"
                    else -> "交叉：批量→快捷→快捷→批量…，间隔 1s"
                },
                style = MaterialTheme.typography.labelSmall,
                color = FireDesign.InkMuted,
            )
            OutlinedTextField(
                value = s.nbSnipePrice,
                onValueChange = vm::setNbSnipePrice,
                label = { Text("目标价 ≤¥") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            OutlinedTextField(
                value = s.nbSnipeQty,
                onValueChange = vm::setNbSnipeQty,
                label = { Text("每号数量") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            Spacer(Modifier.height(8.dp))
            if (s.tradeRunning || s.running) {
                Button(
                    onClick = vm::stopFire,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                ) { Text("停止 NB 捡漏") }
            } else {
                Button(
                    onClick = vm::startNbSnipe,
                    enabled = selCount > 0,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) { Text("开始批量捡漏（$selCount 号 · 密码就绪 $payReady）") }
            }
        }
    }
}

@Composable
private fun NbPresalePanel(vm: OpsViewModel, s: OpsUiState) {
    val selCount = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.NEWBEE
    }
    val item = s.nbPresaleSelected
    var listExpanded by remember { mutableStateOf(s.nbPresaleListExpanded || item == null) }
    LaunchedEffect(item?.pid, s.nbPresaleListExpanded) {
        listExpanded = s.nbPresaleListExpanded || item == null
    }
    FireSectionCard("NB 抢购") {
        Text(
            "已选 $selCount 号 · 易代理抽活 → 高峰并发 → 拖尾；账号行可设支付密码",
            style = MaterialTheme.typography.labelSmall,
            color = FireDesign.InkMuted,
        )
        if (selCount == 0) {
            Text(
                "请先到「账号」页展开 NewBee 并勾选账号",
                color = FireDesign.Danger,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (s.nbPresaleBusy.isNotBlank()) {
            Text(s.nbPresaleBusy, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        if (item != null && !listExpanded) {
            OpsPickedBar(
                title = item.name,
                subtitle = "¥${item.price} · pid ${item.pid}" +
                    if (item.startTime.isNotBlank()) " · ${item.startTime}" else "",
                running = s.tradeRunning,
                onExpand = {
                    listExpanded = true
                    vm.setNbPresaleListExpanded(true)
                },
                onClear = {
                    vm.clearNbPresaleSelection()
                    listExpanded = true
                },
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (item == null) "选择首发 · ${s.nbPresaleItems.size} 条"
                else "点选更换 · ${s.nbPresaleItems.size} 条",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = FireDesign.InkMuted,
            )
            IconButton(onClick = vm::refreshNbPresaleList, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新")
            }
        }
        if (listExpanded || item == null) {
            CompactPickList(
                modifier = Modifier.heightIn(
                    min = if (item == null) 200.dp else 120.dp,
                    max = if (item == null) 320.dp else 200.dp,
                ),
            ) {
                items(s.nbPresaleItems.size, key = { s.nbPresaleItems[it].pid }) { i ->
                    val p = s.nbPresaleItems[i]
                    CompactListRow(
                        title = p.name,
                        meta = buildString {
                            append("pid ${p.pid}")
                            if (p.startTime.isNotBlank()) append(" · ${p.startTime}")
                        },
                        trailing = "¥${p.price}",
                        onClick = {
                            vm.selectNbPresale(p)
                            listExpanded = false
                        },
                        showDivider = i < s.nbPresaleItems.lastIndex,
                    )
                }
            }
        }
        if (item != null) {
            OutlinedTextField(
                value = s.nbPresaleQty,
                onValueChange = vm::setNbPresaleQty,
                label = { Text("每号数量") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            FireSectionCard("开火时间") {
                TimeWheelPicker(
                    s.fireH, s.fireM, s.fireS,
                    onHour = vm::setFireH,
                    onMinute = vm::setFireM,
                    onSecond = vm::setFireS,
                )
            }
            OutlinedTextField(
                value = s.extractUrl,
                onValueChange = vm::setExtractUrl,
                label = { Text("易代理 API") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                shape = FireDesign.FieldShape,
                textStyle = TextStyle(fontSize = 11.sp),
            )
            Spacer(Modifier.height(8.dp))
            if (s.tradeRunning || s.running) {
                Button(
                    onClick = vm::stopFire,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                ) { Text("停止 NB 抢购") }
            } else {
                Button(
                    onClick = vm::startNbPresale,
                    enabled = selCount > 0,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) { Text("开始抢购（$selCount 号 · 易代理）") }
            }
        }
    }
}

/** 批量捡漏或卖求购：已选账号并行，密码读账号设置 */
@Composable
private fun IboxBatchTradePanel(vm: OpsViewModel, s: OpsUiState, kind: String = "buy") {
    val isBuy = kind == "buy"
    val selCount = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX
    }
    val payReady = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX && it.payPassword.isNotBlank()
    }
    val consignReady = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX && it.consignPassword.isNotBlank()
    }
    FireSectionCard(if (isBuy) "批量捡漏" else "批量卖求购") {
        Text(
            if (isBuy) "已选 $selCount 号 · 支付密码就绪 $payReady（账号行「设置」）"
            else "已选 $selCount 号 · 寄售密码就绪 $consignReady（账号行「设置」）",
            style = MaterialTheme.typography.labelSmall,
            color = FireDesign.InkMuted,
        )
        Spacer(Modifier.height(8.dp))
        if (s.batchGid <= 0) {
            OutlinedTextField(
                value = s.batchSearch,
                onValueChange = vm::searchBatchColl,
                label = { Text("搜索藏品") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            s.batchHits.take(8).forEach { hit ->
                Text(
                    hit.name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.pickBatchColl(hit) }
                        .padding(vertical = 8.dp),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.batchName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("GID ${s.batchGid}", style = MaterialTheme.typography.labelSmall, color = FireDesign.InkMuted)
                }
                TextButton(onClick = vm::clearBatchColl) { Text("重选") }
            }
            OutlinedTextField(
                value = s.batchPrice,
                onValueChange = vm::setBatchPrice,
                label = { Text(if (isBuy) "目标价 ≤¥" else "最低接受价 ≥¥") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            OutlinedTextField(
                value = s.batchQty,
                onValueChange = vm::setBatchQty,
                label = { Text("每号数量") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            if (isBuy) {
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("cross" to "交叉", "normal" to "普通", "batch" to "纯批量").forEach { (id, label) ->
                        FilterChip(
                            selected = s.batchBuyMode == id,
                            onClick = { vm.setBatchBuyMode(id) },
                            label = { Text(label) },
                        )
                    }
                }
                if (s.batchBuyMode == "batch") {
                    OutlinedTextField(
                        value = s.batchBuyInterval,
                        onValueChange = vm::setBatchBuyInterval,
                        label = { Text("批购间隔(秒)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = s.batchRequirePay,
                        onCheckedChange = vm::setBatchRequirePay,
                    )
                    Text("必须配置支付密码才开火（自动付）", fontSize = 12.sp)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = s.batchSellTimed,
                        onCheckedChange = vm::setBatchSellTimed,
                    )
                    Text("定时卖出", fontSize = 12.sp)
                }
                if (s.batchSellTimed) {
                    TimeWheelPicker(
                        s.batchFireH, s.batchFireM, s.batchFireS,
                        vm::setBatchFireH, vm::setBatchFireM, vm::setBatchFireS,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (s.tradeRunning || s.running) {
                Button(
                    onClick = vm::stopFire,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                ) { Text("停止任务") }
            } else if (isBuy) {
                Button(
                    onClick = vm::startBatchBuy,
                    enabled = selCount > 0,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) { Text("开始批量捡漏（$selCount 号 · 密码就绪 $payReady）") }
            } else {
                Button(
                    onClick = vm::startBatchSell,
                    enabled = selCount > 0,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) { Text("开始批量卖求购（$selCount 号 · 密码就绪 $consignReady）") }
            }
        }
    }
}

@Composable
private fun IboxUnlistPanel(vm: OpsViewModel, s: OpsUiState) {
    val isList = s.batchAction != "unlist"
    val selCount = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX
    }
    val consignReady = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX && it.consignPassword.isNotBlank()
    }
    FireSectionCard("批量上下架") {
        Text(
            if (isList) "已选 $selCount 号 · 寄售密码就绪 $consignReady（账号行「设置」）· 上架固定约3.5s"
            else "已选 $selCount 号 · 下架不需要寄售密码",
            style = MaterialTheme.typography.labelSmall,
            color = FireDesign.InkMuted,
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = isList,
                onClick = { vm.setBatchAction("list") },
                label = { Text("上架") },
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = !isList,
                onClick = { vm.setBatchAction("unlist") },
                label = { Text("下架") },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(4.dp))
        if (s.batchGid <= 0) {
            OutlinedTextField(
                value = s.batchSearch,
                onValueChange = vm::searchBatchColl,
                label = { Text("搜索藏品") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            s.batchHits.take(8).forEach { hit ->
                Text(
                    hit.name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.pickBatchColl(hit) }
                        .padding(vertical = 8.dp),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.batchName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("GID ${s.batchGid}", style = MaterialTheme.typography.labelSmall, color = FireDesign.InkMuted)
                }
                TextButton(onClick = vm::clearBatchColl) { Text("重选") }
            }
            if (isList) {
                OutlinedTextField(
                    value = s.batchPrice,
                    onValueChange = vm::setBatchPrice,
                    label = { Text("上架价 ¥") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = FireDesign.FieldShape,
                )
            }
            OutlinedTextField(
                value = s.batchQty,
                onValueChange = vm::setBatchQty,
                label = { Text(if (isList) "每号上架数量(0=尽量全)" else "每号下架数量(0=尽量全)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = s.batchSafeMode, onCheckedChange = vm::setBatchSafeMode)
                Text(
                    if (s.batchSafeMode) "安全模式（慢间隔，降风控）" else "快速模式（仍受寄售间隔约束）",
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (s.tradeRunning || s.running) {
                Button(
                    onClick = vm::stopFire,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                ) { Text("停止任务") }
            } else {
                Button(
                    onClick = vm::startBatchListUnlist,
                    enabled = selCount > 0,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) {
                    Text(
                        if (isList) "开始批量上架（$selCount 号 · 密码就绪 $consignReady）"
                        else "开始批量下架（$selCount 号）",
                    )
                }
            }
        }
    }
}

@Composable
private fun IboxPresalePanel(vm: OpsViewModel, s: OpsUiState) {
    val selCount = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX
    }
    val item = s.presaleSelected
    var listExpanded by remember { mutableStateOf(s.presaleListExpanded || item == null) }
    LaunchedEffect(item?.saleId, s.presaleListExpanded) {
        listExpanded = s.presaleListExpanded || item == null
    }
    FireSectionCard("抢购") {
        Text(
            "已选 $selCount 号 · 易代理抽活 → 网站极验预存 → 风暴；码尽复用同IP补码",
            style = MaterialTheme.typography.labelSmall,
            color = FireDesign.InkMuted,
        )
        if (s.presaleBusy.isNotBlank()) {
            Text(s.presaleBusy, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        if (item != null && !listExpanded) {
            OpsPickedBar(
                title = item.name,
                subtitle = "¥${item.price} · #${item.saleId}" +
                    if (item.startTime.isNotBlank()) " · ${item.startTime}" else "",
                running = s.tradeRunning,
                onExpand = {
                    listExpanded = true
                    vm.setPresaleListExpanded(true)
                },
                onClear = {
                    vm.clearPresaleSelection()
                    listExpanded = true
                },
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (item == null) "选择发售后列表自动收起 · ${s.presaleItems.size} 条"
                else "点选更换 · ${s.presaleItems.size} 条",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = FireDesign.InkMuted,
            )
            IconButton(onClick = vm::refreshPresaleList, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新")
            }
        }
        if (listExpanded || item == null) {
            CompactPickList(
                modifier = Modifier.heightIn(
                    min = if (item == null) 200.dp else 120.dp,
                    max = if (item == null) 320.dp else 200.dp,
                ),
            ) {
                items(s.presaleItems.size, key = { s.presaleItems[it].saleId }) { i ->
                    val p = s.presaleItems[i]
                    CompactListRow(
                        title = p.name,
                        meta = buildString {
                            append("#${p.saleId}")
                            if (p.price > 0) append(" · ¥${p.price}")
                            if (p.startTime.isNotBlank()) append(" · ${p.startTime}")
                        },
                        onClick = {
                            vm.selectPresale(p)
                            listExpanded = false
                        },
                        showDivider = i < s.presaleItems.lastIndex,
                    )
                }
            }
        }
        if (item != null) {
            OutlinedTextField(
                value = s.presaleQty,
                onValueChange = vm::setPresaleQty,
                label = { Text("每号数量") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
            )
            FireSectionCard("开火时间") {
                TimeWheelPicker(
                    s.fireH, s.fireM, s.fireS,
                    onHour = vm::setFireH,
                    onMinute = vm::setFireM,
                    onSecond = vm::setFireS,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (s.tradeRunning || s.running) {
                Button(
                    onClick = vm::stopFire,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                    colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                ) { Text("停止抢购") }
            } else {
                Button(
                    onClick = vm::startPresale,
                    enabled = selCount > 0,
                    modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                    shape = FireDesign.BtnShape,
                ) { Text("开始抢购（$selCount 号 · 网站极验）") }
            }
        }
    }
}

@Composable
private fun IboxSynthPanel(vm: OpsViewModel, s: OpsUiState) {
    val selected = s.selected
    var listExpanded by remember { mutableStateOf(s.listExpanded || selected == null) }
    LaunchedEffect(selected?.id, s.listExpanded) {
        listExpanded = s.listExpanded || selected == null
    }
    val selCount = s.accounts.count {
        it.selected && OpsPlatform.fromId(it.platformId) == OpsPlatform.IBOX
    }

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "与用户版相同：本机直连 sail；DNS 失败才网站中转 · 已选 $selCount 号",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (selCount == 0) {
            Text(
                "请先到「账号」页展开 iBox 并勾选账号",
                color = FireDesign.Danger,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (selected != null && !listExpanded) {
            OpsPickedBar(
                title = selected.name,
                subtitle = "#${selected.id}" + if (selected.startTime.isNotBlank()) " · ${selected.startTime}" else "",
                running = s.running,
                onExpand = { listExpanded = true; vm.setListExpanded(true) },
                onClear = { vm.clearSynthSelection() },
            )
        } else {
            OutlinedTextField(
                value = s.synthQuery,
                onValueChange = vm::setSynthQuery,
                label = { Text("搜索活动") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = FireDesign.FieldShape,
                textStyle = TextStyle(fontSize = 13.sp),
                colors = fieldColors(),
                trailingIcon = {
                    IconButton(onClick = { vm.refreshActivities() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                    }
                },
            )
            Text(
                if (selected == null) "选择活动后列表自动收起 · ${s.activities.size} 条"
                else "点选更换 · ${s.activities.size} 条",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CompactPickList(
                modifier = Modifier.heightIn(
                    min = if (selected == null) 200.dp else 120.dp,
                    max = if (selected == null) 320.dp else 200.dp,
                ),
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
                TextButton(
                    onClick = { listExpanded = false; vm.setListExpanded(false) },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("收起列表", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (selected != null) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (s.busyMsg.isNotEmpty()) {
                    Text(s.busyMsg, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                }
                if (s.channels.isNotEmpty()) {
                    FireSectionCard("通道") {
                        s.channels.forEach { ch ->
                            SelectableRow(
                                label = ch.name.ifEmpty { "通道 ${ch.id}" },
                                selected = s.channelId == ch.id,
                                onClick = { vm.selectChannel(ch.id) },
                            )
                        }
                    }
                }
                if (s.materials.isNotEmpty()) {
                    FireSectionCard("材料") {
                        s.materials.forEach { m ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = m.albumId in s.checkedAlbums,
                                    onCheckedChange = { checked -> vm.toggleAlbum(m.albumId, checked) },
                                )
                                Text("${m.name} (${m.albumId})", fontSize = 12.sp)
                            }
                        }
                    }
                }
                FireSectionCard("开火时间") {
                    TimeWheelPicker(
                        s.fireH, s.fireM, s.fireS,
                        onHour = vm::setFireH,
                        onMinute = vm::setFireM,
                        onSecond = vm::setFireS,
                    )
                }
                FireSectionCard("模式") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = s.synthRoute == "direct",
                            onClick = { vm.setSynthRoute("direct") },
                            label = { Text("纯本地") },
                        )
                        FilterChip(
                            selected = s.synthRoute == "proxy",
                            onClick = { vm.setSynthRoute("proxy") },
                            label = { Text("本地+易代理") },
                        )
                    }
                    if (s.synthRoute == "proxy") {
                        Text(
                            "先抽${ProxyPool.SYNTH_EXTRACT_N}条易代理，存活全上+本机并发；到点只开火不抽",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = s.extractUrl,
                            onValueChange = vm::setExtractUrl,
                            label = { Text("易代理 API") },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            minLines = 2,
                            shape = FireDesign.FieldShape,
                            colors = fieldColors(),
                            textStyle = TextStyle(fontSize = 11.sp),
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        FilterChip(
                            selected = s.synthBatchChunk == 0 && s.synthAllowBatch,
                            onClick = { vm.setBatchMode(true, 0) },
                            label = { Text("可批量") },
                        )
                        FilterChip(
                            selected = s.synthBatchChunk == 10,
                            onClick = { vm.setBatchMode(true, 10) },
                            label = { Text("每次10") },
                        )
                        FilterChip(
                            selected = s.synthBatchChunk == 1 || (s.synthBatchChunk == 0 && !s.synthAllowBatch),
                            onClick = { vm.setBatchMode(false, 1) },
                            label = { Text("每次1次") },
                        )
                    }
                }
                FireSectionCard("参数") {
                    OutlinedTextField(
                        value = s.qty,
                        onValueChange = vm::setQty,
                        label = { Text("数量") },
                        modifier = Modifier.width(120.dp),
                        singleLine = true,
                        shape = FireDesign.FieldShape,
                        colors = fieldColors(),
                    )
                    Text(
                        if (s.synthRoute == "proxy")
                            "提前 0.8s · 不限时 · 本机+易代理并发0间隔 · ${selCount}号并行"
                        else
                            "提前 0.8s · 不限时 · 本机直连0间隔 · ${selCount}号并行",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (s.running) {
                    Button(
                        onClick = vm::stopFire,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = FireDesign.Danger),
                    ) { Text("停止抢合", fontSize = 13.sp) }
                } else {
                    Button(
                        onClick = vm::startFire,
                        enabled = selCount > 0,
                        modifier = Modifier.fillMaxWidth().height(FireDesign.BtnH),
                        shape = FireDesign.BtnShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) {
                        val batch = when {
                            s.synthBatchChunk == 10 -> "每次10"
                            s.synthAllowBatch && s.synthBatchChunk == 0 -> "批量"
                            else -> "每次1"
                        }
                        val route = if (s.synthRoute == "proxy") "本机+易代理" else "纯本地"
                        Text("开始抢合（$route · ${selCount}号并行 · 数量${s.qty} · $batch）", fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun OpsPickedBar(
    title: String,
    subtitle: String,
    running: Boolean,
    onExpand: () -> Unit,
    onClear: () -> Unit,
) {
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
            TextButton(onClick = { if (!running) onClear() }) {
                Text(if (running) "进行中" else "清除", fontSize = 12.sp)
            }
        }
    }
}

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
                )
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(meta, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp)
                }
            }
            if (!trailing.isNullOrBlank()) {
                Text(trailing, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp))
            }
            Icon(
                Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp).padding(start = 4.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
        }
        if (showDivider) {
            HorizontalDivider(Modifier.padding(start = 12.dp), thickness = 0.5.dp, color = FireDesign.BorderSubtle)
        }
    }
}

@Composable
private fun FireSectionCard(title: String, content: @Composable () -> Unit) {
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
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    Text(
        label,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(bg, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        fontSize = 12.sp,
    )
}

@Composable
private fun LogsTab(vm: OpsViewModel, s: OpsUiState) {
    val listState = rememberLazyListState()
    val lines: List<Triple<String, String, String>> = buildList {
        if (s.logFilterId.isBlank()) {
            // 全部：含系统行（*）与各账号，按时间戳前缀交织
            val bag = mutableListOf<Triple<String, String, String>>()
            s.accountLogs.forEach { (id, ls) ->
                val tag = when (id) {
                    "*" -> "系统"
                    else -> s.accounts.find { it.id == id }?.let { vm.accountTag(it) } ?: id.take(6)
                }
                ls.forEach { bag.add(Triple(id, tag, it)) }
            }
            addAll(bag.sortedBy { it.third })
        } else {
            val tag = s.accounts.find { it.id == s.logFilterId }?.let { vm.accountTag(it) } ?: "本号"
            (s.accountLogs[s.logFilterId] ?: emptyList()).forEach {
                add(Triple(s.logFilterId, tag, it))
            }
        }
    }

    LaunchedEffect(lines.size, s.logFilterId) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = s.logFilterId.isBlank(),
                onClick = { vm.setLogFilter("") },
                label = { Text("全部") }
            )
            s.accounts.forEach { a ->
                val tag = vm.accountTag(a)
                val n = s.accountLogs[a.id]?.size ?: 0
                FilterChip(
                    selected = s.logFilterId == a.id,
                    onClick = { vm.setLogFilter(a.id) },
                    label = { Text("$tag ($n)") }
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = vm::clearLogs) { Text("清空") }
        }

        Text(
            if (s.logFilterId.isBlank())
                "全部按时间交织（含系统行）；点账号芯片只看该号。"
            else "仅显示该号日志",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = FireDesign.InkMuted
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (lines.isEmpty()) {
                item {
                    Text(
                        "抢合后这里按账号分流显示日志。",
                        color = FireDesign.InkMuted,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
            items(lines.size) { i ->
                val (id, tag, line) = lines[i]
                val color = when {
                    id == "*" -> FireDesign.InkSecondary
                    line.contains("异常") || line.contains("失败") || line.contains("硬挂") -> FireDesign.LogErr
                    line.contains("OK") || line.contains("到手") || line.contains("▶▶") -> FireDesign.LogOk
                    else -> FireDesign.LogText
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        tag.take(14),
                        modifier = Modifier.width(88.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (id == "*") FireDesign.InkMuted else FireDesign.Accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = color,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
