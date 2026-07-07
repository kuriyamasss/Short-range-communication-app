package com.example.ui

import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.entity.MessageEntity
import com.example.data.entity.TransferEntity
import com.example.network.P2PPeer
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState

enum class AppTab {
    DISCOVER,
    MESSAGES,
    FILES,
    SETTINGS
}

@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SecureLinkApp(viewModel: MainViewModel) {
    var currentTab by remember { mutableStateOf(AppTab.DISCOVER) }

    // Collect app flows
    val discoveredPeers by viewModel.discoveredPeers.collectAsState()
    val connectedPeer by viewModel.connectedPeer.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val cryptoLogs by viewModel.cryptoLogs.collectAsState()
    val messageList by viewModel.messageList.collectAsState()
    val transferList by viewModel.transferList.collectAsState()

    // Collect E2EE visualizer values
    val lastPlaintext by viewModel.lastPlaintext.collectAsState()
    val lastCiphertext by viewModel.lastCiphertext.collectAsState()
    val lastIv by viewModel.lastIv.collectAsState()

    // Request scanning permissions
    val requiredPermissions = mutableListOf<String>().apply {
        add("android.permission.ACCESS_FINE_LOCATION")
        add("android.permission.ACCESS_COARSE_LOCATION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add("android.permission.BLUETOOTH_SCAN")
            add("android.permission.BLUETOOTH_ADVERTISE")
            add("android.permission.BLUETOOTH_CONNECT")
        }
    }
    
    val permissionState = rememberMultiplePermissionsState(requiredPermissions)

    LaunchedEffect(Unit) {
        permissionState.launchMultiplePermissionRequest()
        viewModel.startDiscovery()
    }

    Scaffold(
        topBar = {
            HeaderBar(
                connectedPeer = connectedPeer,
                onDisconnect = { viewModel.disconnect() }
            )
        },
        bottomBar = {
            BottomNavBar(
                activeTab = currentTab,
                onTabSelected = { currentTab = it }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                when (currentTab) {
                    AppTab.DISCOVER -> DiscoverTabScreen(
                        viewModel = viewModel,
                        isSearching = isSearching,
                        discoveredPeers = discoveredPeers,
                        connectedPeer = connectedPeer,
                        cryptoLogs = cryptoLogs,
                        onConnect = { viewModel.connectPeer(it) },
                        onDisconnect = { viewModel.disconnect() },
                        onStartScan = { viewModel.startDiscovery() },
                        onStopScan = { viewModel.stopDiscovery() }
                    )
                    AppTab.MESSAGES -> MessagesTabScreen(
                        connectedPeer = connectedPeer,
                        messageList = messageList,
                        lastPlaintext = lastPlaintext,
                        lastCiphertext = lastCiphertext,
                        lastIv = lastIv,
                        onSendMessage = { viewModel.sendChatMessage(it) }
                    )
                    AppTab.FILES -> FilesTabScreen(
                        connectedPeer = connectedPeer,
                        transferList = transferList,
                        onSendTestFile = { name, size -> viewModel.sendFileTransfer(name, size) }
                    )
                    AppTab.SETTINGS -> SettingsTabScreen(
                        viewModel = viewModel
                    )
                }
            }
        }
    }
}

// --- Header Bar ---
@Composable
fun HeaderBar(
    connectedPeer: P2PPeer?,
    onDisconnect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEADDFF)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Secure Link Logo",
                    tint = Color(0xFF21005D),
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = "SecureLink",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF00A36C))
                    )
                    Text(
                        text = "P2P Encrypted",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color(0xFF6750A4)
                    )
                }
            }
        }

        if (connectedPeer != null) {
            OutlinedButton(
                onClick = onDisconnect,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFBA1A1A)),
                modifier = Modifier
                    .testTag("disconnect_header_button")
                    .height(34.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xFFBA1A1A))
            ) {
                Text("断开连接", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// --- Bottom Navigation Bar ---
@Composable
fun BottomNavBar(
    activeTab: AppTab,
    onTabSelected: (AppTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
            .background(Color(0xFFF3EDF7))
            .border(width = 0.5.dp, color = Color(0xFFCAC4D0).copy(alpha = 0.4f))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        BottomNavItem(
            tab = AppTab.DISCOVER,
            activeTab = activeTab,
            label = "探索发现",
            icon = Icons.Default.Radar,
            testTag = "tab_discover",
            onClick = { onTabSelected(AppTab.DISCOVER) }
        )
        BottomNavItem(
            tab = AppTab.MESSAGES,
            activeTab = activeTab,
            label = "加密聊天",
            icon = Icons.Default.Lock,
            testTag = "tab_messages",
            onClick = { onTabSelected(AppTab.MESSAGES) }
        )
        BottomNavItem(
            tab = AppTab.FILES,
            activeTab = activeTab,
            label = "文件传输",
            icon = Icons.Default.Folder,
            testTag = "tab_files",
            onClick = { onTabSelected(AppTab.FILES) }
        )
        BottomNavItem(
            tab = AppTab.SETTINGS,
            activeTab = activeTab,
            label = "设置中心",
            icon = Icons.Default.Settings,
            testTag = "tab_settings",
            onClick = { onTabSelected(AppTab.SETTINGS) }
        )
    }
}

@Composable
fun RowScope.BottomNavItem(
    tab: AppTab,
    activeTab: AppTab,
    label: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    val isActive = activeTab == tab
    Column(
        modifier = Modifier
            .weight(1f)
            .clickable(onClick = onClick)
            .testTag(testTag)
            .alpha(if (isActive) 1f else 0.6f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isActive) Color(0xFFE8DEF8) else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) Color(0xFF1D192B) else Color(0xFF49454F),
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF1D192B)
        )
    }
}

// --- TAB 1: DISCOVER SCREEN ---
@Composable
fun DiscoverTabScreen(
    viewModel: MainViewModel,
    isSearching: Boolean,
    discoveredPeers: List<P2PPeer>,
    connectedPeer: P2PPeer?,
    cryptoLogs: List<String>,
    onConnect: (P2PPeer) -> Unit,
    onDisconnect: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit
) {
    val context = LocalContext.current
    var inputIp by remember { mutableStateOf("") }

    val infiniteTransition = rememberInfiniteTransition(label = "RadarPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Restart
        ),
        label = "PulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Restart
        ),
        label = "PulseAlpha"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { Spacer(modifier = Modifier.height(8.dp)) }

        // Scanning Status Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFEADDFF)),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "近场设备搜寻",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF21005D)
                        )
                        Text(
                            text = if (isSearching) "正在扫描附近设备..." else "扫描已停止",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF21005D)
                        )
                    }

                    Box(contentAlignment = Alignment.Center) {
                        if (isSearching) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .graphicsLayer {
                                        scaleX = pulseScale
                                        scaleY = pulseScale
                                        alpha = pulseAlpha
                                    }
                                    .border(2.dp, Color(0xFF6750A4), CircleShape)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF6750A4))
                                .clickable {
                                    if (isSearching) onStopScan() else onStartScan()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isSearching) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = "Scan Toggle",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
        }

        // Manual IP Connection Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, Color(0xFFCAC4D0).copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "手动 IP 直连 (局域网/热点)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = inputIp,
                            onValueChange = { inputIp = it },
                            placeholder = { Text("输入对方 IP 地址") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ip_input"),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = TextStyle(fontSize = 13.sp),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF6750A4),
                                unfocusedBorderColor = Color(0xFFCAC4D0)
                            )
                        )
                        Button(
                            onClick = {
                                if (inputIp.isNotBlank()) {
                                    onConnect(
                                        P2PPeer(
                                            id = "ip-${inputIp.replace(".", "_")}",
                                            name = "局域网远程节点",
                                            type = "LAN",
                                            ipAddress = inputIp,
                                            port = 8899
                                        )
                                    )
                                } else {
                                    Toast.makeText(context, "请输入 IP 地址", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6750A4)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("ip_connect_button")
                        ) {
                            Text("连接", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "可连接的设备 (发现中...)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF49454F),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // Peers List
        if (discoveredPeers.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Radar,
                            contentDescription = "No Peers",
                            tint = Color(0xFF49454F).copy(alpha = 0.5f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "未发现任何设备，正在启动本地探索服务...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF49454F),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(discoveredPeers) { peer ->
                val isConnecting = peer.isConnecting
                val isCurrentPeer = connectedPeer?.id == peer.id

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isCurrentPeer) Color(0xFFE8DEF8) else Color.White)
                        .border(
                            width = 1.dp,
                            color = if (isCurrentPeer) Color(0xFF6750A4) else Color(0xFFCAC4D0).copy(alpha = 0.5f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFF3EDF7)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (peer.type == "LAN") Icons.Default.Wifi else Icons.Default.Bluetooth,
                                contentDescription = peer.type,
                                tint = Color(0xFF49454F)
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = peer.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1D1B20)
                            )
                            Text(
                                text = if (peer.id.startsWith("sim-")) "内置安全沙箱 (测试专用)" else "局域网: ${peer.ipAddress ?: "局域网节点"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF49454F)
                            )
                        }
                    }

                    if (isCurrentPeer) {
                        Button(
                            onClick = onDisconnect,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFBA1A1A)),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.testTag("btn_disconnect_${peer.id}")
                        ) {
                            Text("断开", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                        }
                    } else {
                        Button(
                            onClick = { onConnect(peer) },
                            enabled = !isConnecting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isConnecting) Color(0xFFE6E1E5) else Color(0xFF6750A4),
                                contentColor = if (isConnecting) Color(0xFF49454F) else Color.White
                            ),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.testTag("btn_connect_${peer.id}")
                        ) {
                            Text(
                                text = if (isConnecting) "连接中..." else "安全连接",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }

        // Active Connection Panel
        item {
            if (connectedPeer != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE8DEF8)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Connected",
                            tint = Color(0xFF00A36C),
                            modifier = Modifier.size(24.dp)
                        )
                        Column {
                            Text(
                                text = "E2EE 加密通道建立成功!",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1D192B)
                            )
                            Text(
                                text = "已和 ${connectedPeer.name} 协商 ephemeral AES-256 会话密钥。",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF49454F)
                            )
                        }
                    }
                }
            }
        }

        // Cryptographic Logs Console
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1D1B20)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Terminal,
                                contentDescription = "Console",
                                tint = Color(0xFFEADDFF)
                            )
                            Text(
                                text = "端到端加密握手日志 (ECDH/RSA)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFEADDFF)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        val scrollState = rememberLazyListState()
                        
                        LaunchedEffect(cryptoLogs.size) {
                            if (cryptoLogs.isNotEmpty()) {
                                scrollState.animateScrollToItem(cryptoLogs.size - 1)
                            }
                        }

                        LazyColumn(
                            state = scrollState,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(cryptoLogs) { log ->
                                Text(
                                    text = log,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = Color(0xFF00FF66),
                                    modifier = Modifier.padding(bottom = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

// --- TAB 2: MESSAGES CHAT ---
@Composable
fun MessagesTabScreen(
    connectedPeer: P2PPeer?,
    messageList: List<MessageEntity>,
    lastPlaintext: String,
    lastCiphertext: String,
    lastIv: String,
    onSendMessage: (String) -> Unit
) {
    var chatText by remember { mutableStateOf("") }
    val chatScrollState = rememberLazyListState()

    LaunchedEffect(messageList.size) {
        if (messageList.isNotEmpty()) {
            chatScrollState.animateScrollToItem(messageList.size - 1)
        }
    }

    if (connectedPeer == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Lock",
                    tint = Color(0xFF6750A4).copy(alpha = 0.6f),
                    modifier = Modifier.size(64.dp)
                )
                Text(
                    text = "加密聊天通道未开启",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "请先在“探索发现”页面，选择并安全连接一个节点设备以开启端到端双向加密聊天。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF49454F),
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF3EDF7)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked channel",
                        tint = Color(0xFF6750A4),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "正在与 ${connectedPeer.name} 进行端到端加密会话",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF49454F),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Encryption visualizer Card
            AnimatedVisibility(visible = lastPlaintext.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFEADDFF)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "⚡ 实时 E2EE 加密机 (传输明密文对照)",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF21005D)
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("明文 (Plaintext)", fontSize = 10.sp, color = Color(0xFF6750A4), fontWeight = FontWeight.Bold)
                                Text(
                                    text = lastPlaintext,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF21005D),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowRight,
                                contentDescription = "Encrypting",
                                tint = Color(0xFF6750A4),
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            Column(modifier = Modifier.weight(2f)) {
                                Text("AES-GCM 密文 (Ciphertext Base64)", fontSize = 10.sp, color = Color(0xFF6750A4), fontWeight = FontWeight.Bold)
                                Text(
                                    text = lastCiphertext,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF21005D),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            LazyColumn(
                state = chatScrollState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messageList) { msg ->
                    val isOutgoing = msg.isOutgoing
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start
                    ) {
                        Column(
                            modifier = Modifier.widthIn(max = 280.dp),
                            horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start
                        ) {
                            Text(
                                text = msg.senderName,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF49454F),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(
                                        RoundedCornerShape(
                                            topStart = 16.dp,
                                            topEnd = 16.dp,
                                            bottomStart = if (isOutgoing) 16.dp else 2.dp,
                                            bottomEnd = if (isOutgoing) 2.dp else 16.dp
                                        )
                                    )
                                    .background(
                                        if (isOutgoing) Color(0xFF6750A4) else Color(0xFFE8DEF8)
                                    )
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = msg.text,
                                        color = if (isOutgoing) Color.White else Color(0xFF1D192B),
                                        fontSize = 14.sp
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.alpha(0.6f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "Encrypted",
                                            tint = if (isOutgoing) Color.White else Color(0xFF49454F),
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = "AES",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isOutgoing) Color.White else Color(0xFF49454F)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Message Input
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = chatText,
                    onValueChange = { chatText = it },
                    placeholder = { Text("安全对话...", fontSize = 14.sp) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_input_field"),
                    shape = RoundedCornerShape(24.dp),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (chatText.isNotBlank()) {
                            onSendMessage(chatText)
                            chatText = ""
                        }
                    }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF6750A4),
                        unfocusedBorderColor = Color(0xFFCAC4D0)
                    )
                )

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF6750A4))
                        .clickable {
                            if (chatText.isNotBlank()) {
                                onSendMessage(chatText)
                                chatText = ""
                            }
                        }
                        .testTag("send_chat_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Send,
                        contentDescription = "Send",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

// --- TAB 3: FILES TAB SCREEN ---
@Composable
fun FilesTabScreen(
    connectedPeer: P2PPeer?,
    transferList: List<TransferEntity>,
    onSendTestFile: (String, Long) -> Unit
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { Spacer(modifier = Modifier.height(8.dp)) }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFEADDFF)),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "端到端加密文件传输机",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF21005D)
                    )
                    Text(
                        text = "发送文件将被无损切分为数据块，经 ephemeral AES-256 会话密钥高强度流加密发送，接收端校验完整度后在本地合并恢复。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF21005D)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (connectedPeer != null) {
                                    onSendTestFile("Contract_Final_v2.pdf", 12400000L) // 12.4 MB
                                } else {
                                    Toast.makeText(context, "请先连接设备!", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6750A4)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("send_pdf_button")
                        ) {
                            Text("发 PDF 报告", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }

                        Button(
                            onClick = {
                                if (connectedPeer != null) {
                                    onSendTestFile("Photo_Backup_Image.png", 5400000L) // 5.4 MB
                                } else {
                                    Toast.makeText(context, "请先连接设备!", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6750A4)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("send_photo_button")
                        ) {
                            Text("发 PNG 图片", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "文件加密传输记录",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF49454F),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (transferList.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = "Empty history",
                            tint = Color(0xFF49454F).copy(alpha = 0.5f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "暂无传输记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF49454F)
                        )
                    }
                }
            }
        } else {
            items(transferList) { transfer ->
                val progress = if (transfer.fileSize > 0) transfer.bytesTransferred.toFloat() / transfer.fileSize else 0f
                val progressPct = (progress * 100).toInt()
                val isIncoming = transfer.direction == "INCOMING"
                val isCompleted = transfer.status == "COMPLETED"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFFCAC4D0).copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFD0BCFF)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = "File Icon",
                            tint = Color(0xFF381E72)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = transfer.fileName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1D1B20),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "$progressPct%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF6750A4)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isIncoming) "来自: ${transfer.peerName}" else "发往: ${transfer.peerName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF49454F)
                            )
                            Text(
                                text = if (isCompleted) "传输成功" else "加密传输中...",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (isCompleted) Color(0xFF00A36C) else Color(0xFF6750A4)
                                )
                            )
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = Color(0xFF6750A4),
                            trackColor = Color(0xFFE6E1E5)
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

// --- TAB 4: SETTINGS TAB SCREEN ---
@Composable
fun SettingsTabScreen(
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    var deviceName by remember { mutableStateOf(viewModel.p2pEngine.localName) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { Spacer(modifier = Modifier.height(8.dp)) }

        // Local Device Settings Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFCAC4D0).copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "本设备局域网广播名称",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1D1B20)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = deviceName,
                            onValueChange = { deviceName = it },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("local_name_input"),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF6750A4),
                                unfocusedBorderColor = Color(0xFFCAC4D0)
                            )
                        )
                        Button(
                            onClick = {
                                viewModel.changeLocalName(deviceName)
                                Toast.makeText(context, "广播名称更新成功", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6750A4)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("save_name_button")
                        ) {
                            Text("保存", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Ephemeral Keys Info Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFCAC4D0).copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "临时非对称证书 (Ephemeral RSA)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1D1B20)
                    )
                    Text(
                        text = "本程序每次启动都会生成全新的 2048-bit RSA 密钥对。私钥完全保存在内存中，退出即毁，确保前向安全性 (Forward Secrecy)。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF49454F)
                    )
                    
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF3EDF7), RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("临时公钥 SHA-256 (Base64 Fingerprint):", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6750A4))
                            Text(
                                text = viewModel.p2pEngine.localRsaPublicKeyBase64.take(45) + "...",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = Color(0xFF1D1B20)
                            )
                        }
                    }
                }
            }
        }

        // Privacy and technology details Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFCAC4D0).copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "传输原理与安全策略",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1D1B20)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "info",
                            tint = Color(0xFF6750A4),
                            modifier = Modifier.size(24.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "1. 免互联网依赖",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1D1B20)
                            )
                            Text(
                                text = "通过局域网的 DNS-SD / NSD 及 TCP Sockets 直连，在没有外界互联网的环境下能实现完全离线的点对点超高速传输。",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF49454F)
                            )

                            Text(
                                text = "2. 点对点流式加密",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1D1B20)
                            )
                            Text(
                                text = "任何文本或文件都经 256-bit AES-GCM 工业级标准在本地加密后再发射。绝对不留任何明文在信道中，杜绝任何第三方截获或解密的可行性。",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF49454F)
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
