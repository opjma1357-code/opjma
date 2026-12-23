package com.skys1.geminivoice.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skys1.geminivoice.bluetooth.PairedBtDevice
import com.skys1.geminivoice.data.TriggerMode
import com.skys1.geminivoice.data.UserConfig
import com.skys1.geminivoice.service.ServiceUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    config: UserConfig,
    serviceState: ServiceUiState,
    pairedDevices: List<PairedBtDevice>,
    hasAllPermissions: Boolean,
    isMicTesting: Boolean,
    micLevel: Float,
    micDbText: String,
    activeRouteLabel: String,
    onRequestPermissions: () -> Unit,
    onRefreshDevices: () -> Unit,
    onUpdateConfig: (UserConfig) -> Unit,
    onToggleService: () -> Unit,
    onToggleMicTest: () -> Unit,
    onTestLaunchGemini: () -> Unit,
    onOpenAssistantSettings: () -> Unit
) {
    var deviceMenuExpanded by remember { mutableStateOf(false) }
    var guideExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "SKY S1 제미나이 호출",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 권한 요청 배너
            if (!hasAllPermissions) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "필수 권한 허용 필요",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Text(
                            text = "스마트안경 마이크 연결(BLUETOOTH_CONNECT), 음성 대기(RECORD_AUDIO), 알림 표시(POST_NOTIFICATIONS) 권한을 허용해 주세요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Button(onClick = onRequestPermissions) {
                            Text("권한 한 번에 요청")
                        }
                    }
                }
            }

            // 2. 상태 요약 카드
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (serviceState.isRunning) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (serviceState.isRunning) "호출 대기 활성" else "대기 중지됨",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Text(
                                text = config.triggerMode.label,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    Text(
                        text = serviceState.statusText,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (serviceState.lastHeardText.isNotBlank()) {
                        Text(
                            text = "최근 인식: \"${serviceState.lastHeardText}\"",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onToggleService,
                            modifier = Modifier.weight(1f),
                            colors = if (serviceState.isRunning) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error
                                )
                            } else {
                                ButtonDefaults.buttonColors()
                            }
                        ) {
                            Icon(
                                imageVector = if (serviceState.isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (serviceState.isRunning) "대기 중지" else "호출 대기 시작")
                        }
                        OutlinedButton(onClick = onTestLaunchGemini) {
                            Text("제미나이 호출")
                        }
                    }
                }
            }

            // 3. 블루투스 기기 선택 (SKY S1)
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Bluetooth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "스마트안경 블루투스 연결",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        IconButton(onClick = onRefreshDevices) {
                            Icon(Icons.Default.Refresh, contentDescription = "기기 새로고침")
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { deviceMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val label = when {
                                config.selectedDeviceName.isNotBlank() -> config.selectedDeviceName
                                pairedDevices.isNotEmpty() -> "페어링된 기기 선택 (${pairedDevices.size}개)"
                                else -> "페어링된 기기 없음 (시스템 설정에서 연결)"
                            }
                            Text(label)
                        }
                        DropdownMenu(
                            expanded = deviceMenuExpanded,
                            onDismissRequest = { deviceMenuExpanded = false }
                        ) {
                            pairedDevices.forEach { device ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (device.isLikelySkyS1) {
                                                "${device.name} (추천)"
                                            } else {
                                                device.name
                                            }
                                        )
                                    },
                                    onClick = {
                                        onUpdateConfig(
                                            config.copy(
                                                selectedDeviceAddress = device.address,
                                                selectedDeviceName = device.name
                                            )
                                        )
                                        deviceMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Bluetooth SCO/HFP 마이크 자동 연결",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(
                            checked = config.autoRouteSco,
                            onCheckedChange = { onUpdateConfig(config.copy(autoRouteSco = it)) }
                        )
                    }
                    Text(
                        text = "상태: ${serviceState.scoStatusText}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 4. 마이크 라우팅 테스트
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "마이크 라우팅 테스트",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "현재 입력 경로: $activeRouteLabel",
                        style = MaterialTheme.typography.bodySmall
                    )
                    LinearProgressIndicator(
                        progress = { micLevel },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isMicTesting) "입력 레벨: $micDbText" else "테스트 대기 중",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = onToggleMicTest) {
                            Text(if (isMicTesting) "테스트 중지" else "테스트 시작")
                        }
                    }
                }
            }

            // 5. 트리거 모드 설정
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "호출 트리거 모드",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TriggerMode.entries.take(2).forEach { mode ->
                            FilterChip(
                                selected = config.triggerMode == mode,
                                onClick = { onUpdateConfig(config.copy(triggerMode = mode)) },
                                label = { Text(mode.label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TriggerMode.entries.drop(2).forEach { mode ->
                            FilterChip(
                                selected = config.triggerMode == mode,
                                onClick = { onUpdateConfig(config.copy(triggerMode = mode)) },
                                label = { Text(mode.label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text(
                        text = config.triggerMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (config.triggerMode == TriggerMode.VOICE_KEYWORD ||
                        config.triggerMode == TriggerMode.BOTH
                    ) {
                        OutlinedTextField(
                            value = config.wakeKeywordsCsv,
                            onValueChange = { onUpdateConfig(config.copy(wakeKeywordsCsv = it)) },
                            label = { Text("호출 키워드 (쉼표로 구분)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = false,
                            maxLines = 2
                        )
                    }

                    if (config.triggerMode == TriggerMode.GLASSES_BUTTON ||
                        config.triggerMode == TriggerMode.BOTH
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "안경 터치 버튼 더블탭으로 호출",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Switch(
                                checked = config.requireDoubleTap,
                                onCheckedChange = {
                                    onUpdateConfig(config.copy(requireDoubleTap = it))
                                }
                            )
                        }
                    }
                }
            }

            // 6. 최근 실행 로그
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "최근 동작 로그",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (serviceState.logs.isEmpty()) {
                        Text(
                            text = "아직 기록된 동작이 없습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        serviceState.logs.forEach { log ->
                            Text(
                                text = log,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // 7. 설정 및 제한 사항 안내 (접이식)
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "설정 가이드 및 기기 특성",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(onClick = { guideExpanded = !guideExpanded }) {
                            Icon(
                                imageVector = if (guideExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "안내 펼치기"
                            )
                        }
                    }
                    AnimatedVisibility(visible = guideExpanded) {
                        Column(
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "• 기본 디지털 어시스턴트를 Google Gemini로 지정하면 가장 자연스럽게 음성 대화가 이어집니다.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "• 스카이 핏 S1(SG-S1)은 별도 공개 SDK가 없는 표준 블루투스 오디오(HFP/AVRCP) 기기입니다. 따라서 음성 대기는 Android SpeechRecognizer + SCO 마이크 라우팅을 사용합니다.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "• 배터리 최적화에서 이 앱을 '제한 없음'으로 설정하면 장시간 백그라운드 대기가 안정적입니다.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            OutlinedButton(onClick = onOpenAssistantSettings) {
                                Text("기본 디지털 어시스턴트 설정 열기")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
