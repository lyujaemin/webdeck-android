package com.webdeck.launcher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.webdeck.launcher.data.PresetWebApps
import com.webdeck.launcher.data.UrlUtils
import com.webdeck.launcher.data.WebAppColors
import com.webdeck.launcher.data.WebAppItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditWebAppSheet(
    editingApp: WebAppItem?,
    onDismiss: () -> Unit,
    onSave: (
        existingId: String?,
        name: String,
        rawUrl: String,
        iconColorHex: Long,
        iconEmoji: String?,
        desktopMode: Boolean,
        fullScreenImmersive: Boolean,
        pullToRefreshEnabled: Boolean,
        allowMediaCapture: Boolean,
        allowGeolocation: Boolean,
        pinAfterSave: Boolean
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var urlText by remember(editingApp) { mutableStateOf(editingApp?.url ?: "") }
    var nameText by remember(editingApp) { mutableStateOf(editingApp?.name ?: "") }
    var userEditedName by remember(editingApp) { mutableStateOf(editingApp != null) }
    var selectedColor by remember(editingApp) {
        mutableLongStateOf(editingApp?.iconColorHex ?: WebAppColors.palette.first())
    }
    var emojiText by remember(editingApp) { mutableStateOf(editingApp?.iconEmoji ?: "") }
    var desktopMode by remember(editingApp) { mutableStateOf(editingApp?.desktopMode ?: false) }
    var immersiveMode by remember(editingApp) { mutableStateOf(editingApp?.fullScreenImmersive ?: false) }
    var pullToRefresh by remember(editingApp) { mutableStateOf(editingApp?.pullToRefreshEnabled ?: true) }
    var allowMedia by remember(editingApp) { mutableStateOf(editingApp?.allowMediaCapture ?: true) }
    var allowGeo by remember(editingApp) { mutableStateOf(editingApp?.allowGeolocation ?: true) }
    var pinAfterSave by remember(editingApp) { mutableStateOf(false) }

    val isUrlValid = remember(urlText) { UrlUtils.isValidWebUrl(urlText) }
    val canSave = isUrlValid && nameText.trim().isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = if (editingApp == null) "새 웹앱 추가" else "웹앱 설정 편집",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            // Quick presets when creating a new WebApp
            if (editingApp == null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "빠른 추천",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PresetWebApps.quickPresets.forEach { preset ->
                            FilterChip(
                                selected = urlText == preset.url,
                                onClick = {
                                    urlText = preset.url
                                    nameText = preset.name
                                    selectedColor = preset.iconColorHex
                                    userEditedName = true
                                },
                                label = { Text(preset.name) }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = urlText,
                onValueChange = { next ->
                    urlText = next
                    if (!userEditedName) {
                        val suggested = UrlUtils.suggestAppName(next)
                        if (suggested.isNotBlank()) {
                            nameText = suggested
                            selectedColor = WebAppColors.colorForSeed(suggested)
                        }
                    }
                },
                label = { Text("웹앱 주소 (URL)") },
                placeholder = { Text("https://example.com 또는 localhost:3000") },
                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                singleLine = true,
                isError = urlText.isNotBlank() && !isUrlValid,
                supportingText = {
                    if (urlText.isNotBlank() && !isUrlValid) {
                        Text("올바른 도메인 또는 http(s):// 주소를 입력해 주세요.")
                    } else {
                        Text("https:// 생략 시 자동으로 적용됩니다.")
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = nameText,
                onValueChange = {
                    nameText = it
                    userEditedName = it.isNotBlank()
                },
                label = { Text("앱 이름") },
                placeholder = { Text("홈 화면에 표시될 이름") },
                leadingIcon = { Icon(Icons.Rounded.Title, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth()
            )

            // Icon color & optional custom emoji
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "아이콘 배경 색상",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    WebAppColors.palette.forEach { colorHex ->
                        val selected = selectedColor == colorHex
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(colorHex))
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            width = 2.5.dp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            shape = CircleShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { selectedColor = colorHex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "선택됨",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = emojiText,
                onValueChange = { emojiText = it.take(2) },
                label = { Text("아이콘 이모지 (선택)") },
                placeholder = { Text("비워두면 사이트 파비콘을 자동으로 사용합니다") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider()

            Text(
                text = "실행 및 권한 옵션",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )

            SettingSwitchRow(
                title = "당겨서 새로고침",
                subtitle = "화면 상단에서 아래로 당겨 페이지를 새로고침합니다",
                checked = pullToRefresh,
                onCheckedChange = { pullToRefresh = it }
            )

            SettingSwitchRow(
                title = "전체 화면 몰입 모드",
                subtitle = "실행 시 상단 상태바와 하단 내비게이션 바를 숨깁니다",
                checked = immersiveMode,
                onCheckedChange = { immersiveMode = it }
            )

            SettingSwitchRow(
                title = "데스크톱(PC) 모드",
                subtitle = "모바일 대신 데스크톱 버전 화면으로 요청합니다",
                checked = desktopMode,
                onCheckedChange = { desktopMode = it }
            )

            SettingSwitchRow(
                title = "카메라·마이크 권한 허용",
                subtitle = "QR 스캔, 화상통화, 음성 입력 등 미디어 기능 지원",
                checked = allowMedia,
                onCheckedChange = { allowMedia = it }
            )

            SettingSwitchRow(
                title = "위치 정보 권한 허용",
                subtitle = "지도·주변 검색 등 GPS 위치 기반 기능 지원",
                checked = allowGeo,
                onCheckedChange = { allowGeo = it }
            )

            if (editingApp == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { pinAfterSave = !pinAfterSave }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = pinAfterSave,
                        onCheckedChange = { pinAfterSave = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "저장 후 안드로이드 홈 화면에 바로가기 아이콘 추가",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    onSave(
                        editingApp?.id,
                        nameText,
                        urlText,
                        selectedColor,
                        emojiText,
                        desktopMode,
                        immersiveMode,
                        pullToRefresh,
                        allowMedia,
                        allowGeo,
                        pinAfterSave
                    )
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = if (editingApp == null) "웹앱 추가" else "변경사항 저장",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
