package com.github.tvbox.osc.mobile.ext.thundercat

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.extension.ExtensionPage
import com.github.tvbox.osc.mobile.extension.ExtensionRegistry
import com.github.tvbox.osc.mobile.extension.MobileExtension
import com.github.tvbox.osc.mobile.extension.SettingsEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * ThunderCat 字幕扩展：把迅雷字幕 + SubtitleCat + 伪射手（assrt）三个字幕源登记为播放页的字幕提供者。
 * 搜索/下载逻辑移植自 drunkleee/Emby.Subtitle.ThunderCat（MIT License，
 * Copyright (c) 2026 drunkleee）。播放时在字幕面板里点「在线字幕」即可调取，
 * 候选由用户手动选择，挂载与渲染走本体现有的外挂字幕。
 */
class PluginEntry : MobileExtension {
    private val assrtProvider = AssrtSubtitleProvider()

    override fun register(registry: ExtensionRegistry) {
        registry.onAppStart { context -> ThunderCatSettings.init(context) }
        registry.subtitleProvider(ThunderCatSubtitleProvider())
        registry.subtitleProvider(assrtProvider)
        registry.page(
            ExtensionPage(id = "thundercat.settings") { _ ->
                ThunderCatSettingsScreen(assrtProvider)
            },
        )
        registry.settingsEntry(
            SettingsEntry(
                id = "thundercat.settings",
                group = "播放",
                title = "ThunderCat 字幕",
                icon = Icons.Rounded.Subtitles,
                iconColor = Color(0xFF5B8DEF),
                order = 40,
                value = {
                    val sources = ArrayList<String>(3)
                    if (ThunderCatSettings.enableThunder) sources += "迅雷"
                    if (ThunderCatSettings.enableSubtitleCat) sources += "SubtitleCat"
                    if (ThunderCatSettings.enableAssrt) {
                        sources += if (ThunderCatSettings.assrtToken.isBlank()) "伪射手(未填Token)" else "伪射手"
                    }
                    if (sources.isEmpty()) "已关闭" else sources.joinToString(" / ")
                },
            ) { navigator -> navigator.openPage("thundercat.settings") },
        )
    }
}

@Composable
private fun ThunderCatSettingsScreen(assrt: AssrtSubtitleProvider) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var thunder by remember { mutableStateOf(ThunderCatSettings.enableThunder) }
    var subtitleCat by remember { mutableStateOf(ThunderCatSettings.enableSubtitleCat) }
    var assrtEnabled by remember { mutableStateOf(ThunderCatSettings.enableAssrt) }
    var token by remember { mutableStateOf(ThunderCatSettings.assrtToken) }
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var success by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text("ThunderCat 字幕", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "播放时打开字幕面板，点「在线字幕」按片名和季集搜索，选一条挂上即可。" +
                "字幕由迅雷字幕、SubtitleCat 与伪射手（assrt）三个第三方源提供，版本对不上时用字幕面板里的时间轴偏移微调。",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        SourceSwitchRow(
            title = "迅雷字幕",
            detail = "中文外语剧字幕较多，简繁都有",
            checked = thunder,
        ) { value ->
            thunder = value
            ThunderCatSettings.enableThunder = value
        }
        SourceSwitchRow(
            title = "SubtitleCat",
            detail = "多语言字幕，中文多为机器翻译",
            checked = subtitleCat,
        ) { value ->
            subtitleCat = value
            ThunderCatSettings.enableSubtitleCat = value
        }
        SourceSwitchRow(
            title = "伪射手（assrt）",
            detail = if (ThunderCatSettings.assrtToken.isBlank()) {
                "需填写 API Token 后才参与搜索；未填时自动跳过"
            } else {
                "中文/双语字幕质量较好，按 Token 配额搜索"
            },
            checked = assrtEnabled,
        ) { value ->
            assrtEnabled = value
            ThunderCatSettings.enableAssrt = value
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            OutlinedTextField(
                value = token,
                onValueChange = { value -> token = value.filter { !it.isWhitespace() } },
                singleLine = true,
                enabled = !checking,
                label = { Text("伪射手 API Token") },
                placeholder = { Text("粘贴 assrt.net 的 32 位 API Token") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val value = token.trim()
                    if (value.isNotEmpty() && !checking) {
                        checking = true
                        status = ""
                        scope.launch {
                            try {
                                val message = assrt.checkToken(value)
                                ThunderCatSettings.assrtToken = value
                                success = true
                                status = message
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (e: Throwable) {
                                success = false
                                status = e.message?.takeIf { it.isNotBlank() } ?: "验证失败，请检查网络后重试"
                            } finally {
                                checking = false
                            }
                        }
                    }
                },
                enabled = token.isNotBlank() && !checking,
            ) {
                Text(
                    when {
                        checking -> "验证中…"
                        token.trim() != ThunderCatSettings.assrtToken -> "保存并验证"
                        else -> "验证连接"
                    },
                )
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = status,
                    fontSize = 12.sp,
                    color = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "注册并登录 assrt.net 后，在用户面板复制 API Token 填入；Token 只保存在本机，保存前会先验证一次。",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SourceSwitchRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            Text(
                detail,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
