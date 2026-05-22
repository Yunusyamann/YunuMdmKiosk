package com.yunus.mdm

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.telephony.SmsManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private lateinit var devicePolicyManager: DevicePolicyManager
    private lateinit var adminComponent: ComponentName
    private var imageCapture: ImageCapture? = null

    private val prefs by lazy {
        getSharedPreferences("yunu_mdm_prefs", Context.MODE_PRIVATE)
    }

    private val adminUser = "admin"
    private val adminPassword = "1234"
    private val exitPin = "2468"

    private val allowedExternalPackages = arrayOf(
        "com.whatsapp",
        "com.instagram.android",
        "com.android.chrome",
        "com.google.android.youtube",
        "com.google.android.apps.maps",
        "com.google.android.apps.messaging"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        devicePolicyManager = getSystemService(DevicePolicyManager::class.java)
        adminComponent = ComponentName(this, MdmDeviceAdminReceiver::class.java)

        configureLockTaskForDeviceOwner()

        setContent {
            YunuMdmTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Navy900
                ) {
                    MdmRoot()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()

        configureLockTaskForDeviceOwner()

        if (prefs.getBoolean("logged_in", false)) {
            enterKioskMode()
        }
    }

    private fun configureLockTaskForDeviceOwner() {
        if (!devicePolicyManager.isDeviceOwnerApp(packageName)) return

        runCatching {
            devicePolicyManager.setLockTaskPackages(
                adminComponent,
                arrayOf(packageName, *allowedExternalPackages)
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                devicePolicyManager.setLockTaskFeatures(
                    adminComponent,
                    DevicePolicyManager.LOCK_TASK_FEATURE_NONE
                )
            }

            val homeFilter = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }

            devicePolicyManager.addPersistentPreferredActivity(
                adminComponent,
                homeFilter,
                ComponentName(this, MainActivity::class.java)
            )
        }
    }

    private fun enterKioskMode() {
        if (!devicePolicyManager.isDeviceOwnerApp(packageName)) {
            toast("Device Owner kurulumu yapılmadı. Gerçek kiosk kilidi aktif değil.")
            return
        }

        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

        if (activityManager.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) {
            runCatching {
                startLockTask()
            }.onFailure {
                toast("Lock Task başlatılamadı: ${it.localizedMessage ?: "Bilinmeyen hata"}")
            }
        }
    }

    private fun exitKioskModeAndClose() {
        runCatching {
            stopLockTask()
        }

        prefs.edit()
            .putBoolean("logged_in", false)
            .apply()

        moveTaskToBack(true)
    }

    @Composable
    private fun MdmRoot() {
        var isLoggedIn by remember {
            mutableStateOf(prefs.getBoolean("logged_in", false))
        }

        var currentScreen by remember {
            mutableStateOf(MdmScreen.Home)
        }

        var showExitDialog by remember {
            mutableStateOf(false)
        }

        LaunchedEffect(isLoggedIn) {
            if (isLoggedIn) {
                enterKioskMode()
            }
        }

        BackHandler(enabled = true) {
            if (!isLoggedIn) {
                moveTaskToBack(true)
            } else if (currentScreen != MdmScreen.Home) {
                currentScreen = MdmScreen.Home
            } else {
                showExitDialog = true
            }
        }

        if (!isLoggedIn) {
            LoginScreen(
                onLogin = { username, password ->
                    if (username == adminUser && password == adminPassword) {
                        prefs.edit()
                            .putBoolean("logged_in", true)
                            .apply()

                        isLoggedIn = true
                        enterKioskMode()
                    } else {
                        toast("Kullanıcı adı veya şifre hatalı")
                    }
                }
            )
        } else {
            MdmShell(
                screen = currentScreen,
                onScreenChange = {
                    currentScreen = it
                },
                onExitClick = {
                    showExitDialog = true
                }
            )
        }

        if (showExitDialog) {
            ExitDialog(
                onDismiss = {
                    showExitDialog = false
                },
                onConfirm = { pin ->
                    if (pin == exitPin) {
                        showExitDialog = false
                        exitKioskModeAndClose()
                    } else {
                        toast("Çıkış şifresi hatalı")
                    }
                }
            )
        }
    }

    @Composable
    private fun LoginScreen(
        onLogin: (String, String) -> Unit
    ) {
        var username by remember {
            mutableStateOf("admin")
        }

        var password by remember {
            mutableStateOf("")
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground())
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PulseShieldIcon()

                Spacer(Modifier.height(28.dp))

                Text(
                    text = "Yunu MDM",
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                Text(
                    text = "Güvenli kiosk yönetim ekranı",
                    color = SoftText,
                    fontSize = 15.sp
                )

                Spacer(Modifier.height(32.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Navy800.copy(alpha = 0.92f)
                    ),
                    border = BorderStroke(
                        width = 1.dp,
                        color = StrokeBlue.copy(alpha = 0.35f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp)
                    ) {
                        Text(
                            text = "Yönetici Girişi",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            text = "Varsayılan demo: admin / 1234",
                            color = MutedText,
                            fontSize = 12.sp
                        )

                        Spacer(Modifier.height(18.dp))

                        MdmTextField(
                            value = username,
                            onValueChange = {
                                username = it
                            },
                            label = "Kullanıcı adı"
                        )

                        Spacer(Modifier.height(12.dp))

                        MdmTextField(
                            value = password,
                            onValueChange = {
                                password = it
                            },
                            label = "Şifre",
                            password = true
                        )

                        Spacer(Modifier.height(20.dp))

                        Button(
                            onClick = {
                                onLogin(username.trim(), password)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentBlue
                            )
                        ) {
                            Text(
                                text = "🔒",
                                fontSize = 18.sp
                            )

                            Spacer(Modifier.width(8.dp))

                            Text(
                                text = "MDM Paneline Gir",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MdmShell(
        screen: MdmScreen,
        onScreenChange: (MdmScreen) -> Unit,
        onExitClick: () -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground())
        ) {
            TopMdmBar(
                onExitClick = onExitClick
            )

            AnimatedVisibility(
                visible = !devicePolicyManager.isDeviceOwnerApp(packageName)
            ) {
                SetupWarningCard()
            }

            if (screen == MdmScreen.Home) {
                Dashboard(
                    onScreenChange = onScreenChange
                )
            } else {
                ModuleContainer(
                    title = screen.title,
                    icon = screen.icon,
                    onBack = {
                        onScreenChange(MdmScreen.Home)
                    }
                ) {
                    when (screen) {
                        MdmScreen.Info -> InfoModule()
                        MdmScreen.Policies -> PoliciesModule()
                        MdmScreen.Catalog -> CatalogModule()
                        MdmScreen.Messages -> MessagesModule()
                        MdmScreen.Network -> MiniBrowserModule()
                        MdmScreen.Location -> OpenStreetMapModule()
                        MdmScreen.Help -> HelpModule()
                        MdmScreen.Camera -> CameraModule()
                        MdmScreen.Gallery -> GalleryModule()
                        MdmScreen.Home -> Unit
                    }
                }
            }
        }
    }

    @Composable
    private fun TopMdmBar(
        onExitClick: () -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(AccentBlue.copy(alpha = 0.18f))
                    .border(
                        width = 1.dp,
                        color = AccentBlue.copy(alpha = 0.45f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "🛡",
                    color = AccentBlue,
                    fontSize = 24.sp
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "Yunu MDM",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 21.sp
                )

                Text(
                    text = "Kısıtlı uygulama alanı",
                    color = MutedText,
                    fontSize = 12.sp
                )
            }

            IconButton(
                onClick = onExitClick,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(DangerRed.copy(alpha = 0.14f))
                    .border(
                        width = 1.dp,
                        color = DangerRed.copy(alpha = 0.45f),
                        shape = CircleShape
                    )
            ) {
                Text(
                    text = "⎋",
                    color = DangerRed,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    @Composable
    private fun SetupWarningCard() {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            colors = CardDefaults.cardColors(
                containerColor = WarningAmber.copy(alpha = 0.13f)
            ),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(
                width = 1.dp,
                color = WarningAmber.copy(alpha = 0.45f)
            )
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "!",
                    color = WarningAmber,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                Spacer(Modifier.width(10.dp))

                Text(
                    text = "Cihaz sahibi kurulumu yapılmadı. Gerçek kiosk kilidi için ADB ile Device Owner olarak etkinleştir.",
                    color = Color.White,
                    fontSize = 12.sp
                )
            }
        }
    }

    @Composable
    private fun Dashboard(
        onScreenChange: (MdmScreen) -> Unit
    ) {
        val tiles = listOf(
            MdmScreen.Info,
            MdmScreen.Policies,
            MdmScreen.Catalog,
            MdmScreen.Messages,
            MdmScreen.Network,
            MdmScreen.Location,
            MdmScreen.Camera,
            MdmScreen.Gallery,
            MdmScreen.Help
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            Text(
                text = "Yetkili Uygulamalar",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                text = "Cihaz yalnızca bu paneldeki modüller ve yetkili uygulamalar için kullanılacak şekilde tasarlandı.",
                color = SoftText,
                fontSize = 13.sp
            )

            Spacer(Modifier.height(18.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                gridItems(tiles) { tile ->
                    MdmTile(
                        tile = tile,
                        onClick = {
                            onScreenChange(tile)
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun MdmTile(
        tile: MdmScreen,
        onClick: () -> Unit
    ) {
        Card(
            modifier = Modifier
                .height(146.dp)
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(
                containerColor = Navy800.copy(alpha = 0.83f)
            ),
            border = BorderStroke(
                width = 1.dp,
                color = StrokeBlue.copy(alpha = 0.32f)
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                if (tile == MdmScreen.Info) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(DangerRed),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "!",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.72f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tile.icon,
                            color = Color.White,
                            fontSize = 30.sp
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = tile.title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = tile.subtitle,
                        color = MutedText,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    @Composable
    private fun ModuleContainer(
        title: String,
        icon: String,
        onBack: () -> Unit,
        content: @Composable () -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onBack,
                    border = BorderStroke(
                        width = 1.dp,
                        color = StrokeBlue.copy(alpha = 0.55f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = "Geri",
                        color = Color.White
                    )
                }

                Spacer(Modifier.width(12.dp))

                Text(
                    text = icon,
                    color = AccentBlue,
                    fontSize = 22.sp
                )

                Spacer(Modifier.width(8.dp))

                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Spacer(Modifier.height(16.dp))

            Card(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Navy800.copy(alpha = 0.88f)
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = StrokeBlue.copy(alpha = 0.35f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp)
                ) {
                    content()
                }
            }
        }
    }

    @Composable
    private fun InfoModule() {
        ScrollColumn {
            SectionTitle("Sistemin Çalışma Mantığı")

            Paragraph(
                "Yunu MDM, cihazı tek bir kurumsal kullanım alanına sabitleyen sade bir kiosk prototipidir. Yönetici girişi sonrası ana panel açılır ve çıkış işlemi yalnızca çıkış PIN'i ile yapılır."
            )

            Paragraph(
                "Gerçek kilit davranışı Android Device Owner + Lock Task Mode ile sağlanır. Bu nedenle overlay veya erişilebilirlik servisiyle kullanıcıyı zorla ekrana hapsetmek yerine, Android'in kurumsal cihaz yönetimi altyapısı kullanılır."
            )

            Paragraph(
                "Bu sürümde aktif modüller: bilgi ekranı, güvenlik politikaları, SMS benzeri mesaj ekranı, mini tarayıcı, OpenStreetMap tabanlı harita, demo uygulama kataloğu, kamera ve uygulama içi galeri."
            )

            InfoStrip(
                label = "Giriş",
                value = "admin / 1234"
            )

            InfoStrip(
                label = "Çıkış PIN",
                value = "2468"
            )

            InfoStrip(
                label = "Kiosk yöntemi",
                value = "Device Owner + Lock Task"
            )
        }
    }

    @Composable
    private fun PoliciesModule() {
        ScrollColumn {
            SectionTitle("Güvenlik Politikaları")

            PolicyItem(
                "Cihaz yalnızca yetkilendirilmiş MDM paneli üzerinden kullanılmalıdır."
            )

            PolicyItem(
                "Kiosk modundan çıkış için yönetici tarafından belirlenmiş PIN gerekir."
            )

            PolicyItem(
                "SMS ve kamera işlemleri açık kullanıcı aksiyonu ile başlatılır; arka planda gizli işlem yapılmaz."
            )

            PolicyItem(
                "Mini tarayıcı ve harita modülü kurum tarafından izin verilen ağ erişimi kapsamında kullanılmalıdır."
            )

            PolicyItem(
                "Katalog ekranındaki uygulamalar demo amaçlıdır. Üretim sürümünde paket beyaz liste politikası sunucudan yönetilmelidir."
            )

            PolicyItem(
                "Kurumsal dağıtımda varsayılan şifreler kaldırılmalı, PIN ve kullanıcı bilgileri güvenli saklama ile yönetilmelidir."
            )
        }
    }

    @Composable
    private fun CatalogModule() {
        val context = LocalContext.current

        val apps = listOf(
            CatalogApp(
                name = "WhatsApp",
                packageName = "com.whatsapp",
                icon = "W",
                color = Color(0xFF25D366),
                description = "Kurumsal mesajlaşma"
            ),
            CatalogApp(
                name = "Instagram",
                packageName = "com.instagram.android",
                icon = "IG",
                color = Color(0xFFE4405F),
                description = "Sosyal medya"
            ),
            CatalogApp(
                name = "Chrome",
                packageName = "com.android.chrome",
                icon = "C",
                color = Color(0xFF4285F4),
                description = "Web erişimi"
            ),
            CatalogApp(
                name = "YouTube",
                packageName = "com.google.android.youtube",
                icon = "▶",
                color = Color(0xFFFF0033),
                description = "Video içerik"
            ),
            CatalogApp(
                name = "Maps",
                packageName = "com.google.android.apps.maps",
                icon = "M",
                color = Color(0xFF34A853),
                description = "Harita"
            ),
            CatalogApp(
                name = "Messages",
                packageName = "com.google.android.apps.messaging",
                icon = "✉",
                color = Color(0xFF5E6AD2),
                description = "SMS uygulaması"
            )
        )

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Text(
                text = "Demo Uygulama Kataloğu",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                text = "Bu ekran, MDM panelinde izin verilecek uygulamaların demo görünümüdür.",
                color = MutedText,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(16.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                gridItems(apps) { app ->
                    CatalogAppCard(
                        app = app,
                        installed = isPackageInstalled(context, app.packageName),
                        onClick = {
                            launchExternalApp(context, app)
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun CatalogAppCard(
        app: CatalogApp,
        installed: Boolean,
        onClick: () -> Unit
    ) {
        Card(
            modifier = Modifier
                .height(154.dp)
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = Navy700.copy(alpha = 0.72f)
            ),
            border = BorderStroke(
                width = 1.dp,
                color = app.color.copy(alpha = 0.42f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(app.color.copy(alpha = 0.95f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = app.icon,
                        color = Color.White,
                        fontSize = if (app.icon.length > 1) 20.sp else 26.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = app.name,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = app.description,
                    color = SoftText,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = if (installed) "Yüklü" else "Demo / Yüklü değil",
                    color = if (installed) Color(0xFF4ADE80) else WarningAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    @Composable
    private fun MessagesModule() {
        val conversations = remember {
            demoConversations()
        }

        var showComposeDialog by remember {
            mutableStateOf(false)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(24.dp))
                .background(MessageBackground)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                MessageHeader()

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 86.dp),
                    contentPadding = PaddingValues(bottom = 18.dp)
                ) {
                    listItems(conversations) { conversation ->
                        SmsConversationRow(conversation)
                    }
                }
            }

            Button(
                onClick = {
                    showComposeDialog = true
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(18.dp)
                    .height(58.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFE5E7FF),
                    contentColor = Color(0xFF111827)
                ),
                shape = RoundedCornerShape(22.dp)
            ) {
                Text(
                    text = "💬",
                    fontSize = 19.sp
                )

                Spacer(Modifier.width(8.dp))

                Text(
                    text = "Sohbet başlatın",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (showComposeDialog) {
            SmsComposeDialog(
                onDismiss = {
                    showComposeDialog = false
                }
            )
        }
    }

    @Composable
    private fun MessageHeader() {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFF2F0FA))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "G",
                color = Color(0xFF4285F4),
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Spacer(Modifier.width(18.dp))

            Text(
                text = "Mesajlar",
                color = Color(0xFF202124),
                fontSize = 25.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )

            Text(
                text = "⌕",
                color = Color(0xFF202124),
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.width(16.dp))

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE8F0FE))
                    .border(
                        width = 3.dp,
                        color = Color(0xFF4285F4),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Y",
                    color = Color(0xFF174EA6),
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }

    @Composable
    private fun SmsConversationRow(
        item: SmsConversation
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MessageBackground)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(item.avatarColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "●",
                    color = Color.White,
                    fontSize = 22.sp
                )
            }

            Spacer(Modifier.width(16.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = item.sender,
                    color = Color(0xFF202124),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = item.preview,
                    color = Color(0xFF202124),
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    maxLines = 2
                )
            }

            Spacer(Modifier.width(8.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = item.time,
                    color = Color(0xFF202124),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )

                if (item.unreadCount > 0) {
                    Spacer(Modifier.height(10.dp))

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF5E669F)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.unreadCount.toString(),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun SmsComposeDialog(
        onDismiss: () -> Unit
    ) {
        val context = LocalContext.current

        var phone by remember {
            mutableStateOf("")
        }

        var message by remember {
            mutableStateOf("")
        }

        var hasSmsPermission by remember {
            mutableStateOf(
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.SEND_SMS
                ) == PackageManager.PERMISSION_GRANTED
            )
        }

        val smsPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            hasSmsPermission = granted

            if (granted) {
                toast("SMS izni verildi. Gönder butonuna tekrar bas.")
            } else {
                toast("SMS izni verilmedi")
            }
        }

        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Navy800,
            title = {
                Text(
                    text = "Yeni SMS",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "Numara ve mesaj girerek SMS gönderimi yapabilirsin.",
                        color = SoftText,
                        fontSize = 13.sp
                    )

                    Spacer(Modifier.height(14.dp))

                    MdmTextField(
                        value = phone,
                        onValueChange = {
                            phone = it
                        },
                        label = "Telefon numarası",
                        keyboardType = KeyboardType.Phone
                    )

                    Spacer(Modifier.height(10.dp))

                    MdmTextField(
                        value = message,
                        onValueChange = {
                            message = it
                        },
                        label = "Mesaj",
                        singleLine = false,
                        minLines = 4
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!hasSmsPermission) {
                            smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                        } else if (phone.isBlank() || message.isBlank()) {
                            toast("Numara ve mesaj boş bırakılamaz")
                        } else {
                            sendSmsMessage(
                                context = context,
                                phone = phone.trim(),
                                message = message.trim()
                            )

                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentBlue
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Gönder")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss
                ) {
                    Text(
                        text = "İptal",
                        color = AccentBlue
                    )
                }
            }
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun MiniBrowserModule() {
        val context = LocalContext.current

        var urlText by remember {
            mutableStateOf("https://www.google.com")
        }

        var currentTitle by remember {
            mutableStateOf("Mini Browser")
        }

        val webView = remember {
            WebView(context).apply {
                webViewClient = WebViewClient()

                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false

                loadUrl("https://www.google.com")
            }
        }

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Text(
                text = currentTitle,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                text = "Temel web erişimi için sade tarayıcı modülü.",
                color = MutedText,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                MdmTextField(
                    value = urlText,
                    onValueChange = {
                        urlText = it
                    },
                    label = "Web adresi veya arama",
                    modifier = Modifier.weight(1f),
                    keyboardType = KeyboardType.Uri
                )

                Spacer(Modifier.width(8.dp))

                Button(
                    onClick = {
                        val target = normalizeUrl(urlText)
                        urlText = target
                        currentTitle = target
                        webView.loadUrl(target)
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentBlue
                    )
                ) {
                    Text("Git")
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (webView.canGoBack()) {
                            webView.goBack()
                        }
                    },
                    border = BorderStroke(1.dp, StrokeBlue.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Geri", color = Color.White)
                }

                OutlinedButton(
                    onClick = {
                        if (webView.canGoForward()) {
                            webView.goForward()
                        }
                    },
                    border = BorderStroke(1.dp, StrokeBlue.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("İleri", color = Color.White)
                }

                OutlinedButton(
                    onClick = {
                        webView.reload()
                    },
                    border = BorderStroke(1.dp, StrokeBlue.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Yenile", color = Color.White)
                }
            }

            Spacer(Modifier.height(12.dp))

            AndroidView(
                factory = {
                    webView
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .border(
                        width = 1.dp,
                        color = StrokeBlue.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(20.dp)
                    )
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun OpenStreetMapModule() {
        val context = LocalContext.current

        val webView = remember {
            WebView(context).apply {
                webViewClient = WebViewClient()

                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false

                loadDataWithBaseURL(
                    "https://www.openstreetmap.org",
                    openStreetMapHtml(),
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Text(
                text = "Kahramanmaraş Haritası",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                text = "Varsayılan konum: Kahramanmaraş merkez. Harita OpenStreetMap tile altyapısı ile yüklenir.",
                color = MutedText,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(12.dp))

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Navy700.copy(alpha = 0.74f)
                ),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = StrokeBlue.copy(alpha = 0.32f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "⌖",
                        color = AccentBlue,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(Modifier.width(12.dp))

                    Column {
                        Text(
                            text = "Kahramanmaraş",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )

                        Text(
                            text = "37.5753, 36.9228",
                            color = SoftText,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            AndroidView(
                factory = {
                    webView
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White)
                    .border(
                        width = 1.dp,
                        color = StrokeBlue.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(22.dp)
                    )
            )
        }
    }

    @Composable
    private fun CameraModule() {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current

        val previewView = remember {
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            }
        }

        var hasCameraPermission by remember {
            mutableStateOf(
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            )
        }

        var statusText by remember {
            mutableStateOf("Kamera hazır")
        }

        val cameraPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            hasCameraPermission = granted
            statusText = if (granted) {
                "Kamera hazır"
            } else {
                "Kamera izni verilmedi"
            }
        }

        if (hasCameraPermission) {
            DisposableEffect(lifecycleOwner) {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                val executor = ContextCompat.getMainExecutor(context)

                val listener = Runnable {
                    val cameraProvider = cameraProviderFuture.get()

                    val preview = Preview.Builder()
                        .build()
                        .also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }

                    imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()

                    val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                    runCatching {
                        cameraProvider.unbindAll()

                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            cameraSelector,
                            preview,
                            imageCapture
                        )
                    }.onFailure {
                        statusText = "Kamera başlatılamadı: ${it.localizedMessage ?: "Bilinmeyen hata"}"
                    }
                }

                cameraProviderFuture.addListener(listener, executor)

                onDispose {
                    runCatching {
                        cameraProviderFuture.get().unbindAll()
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Text(
                text = "Kamera",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = statusText,
                color = MutedText,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(12.dp))

            if (!hasCameraPermission) {
                PermissionCard(
                    title = "Kamera izni gerekiyor",
                    description = "Fotoğraf çekebilmek için kamera izni verilmeli.",
                    button = "İzin Ver",
                    onClick = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                )
            } else {
                AndroidView(
                    factory = {
                        previewView
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.Black)
                )

                Spacer(Modifier.height(14.dp))

                Button(
                    onClick = {
                        capturePhoto(
                            context = context,
                            onSaved = { uri ->
                                saveImageUri(uri)
                                statusText = "Fotoğraf kaydedildi"
                                toast("Fotoğraf galeriye eklendi")
                            },
                            onError = { error ->
                                statusText = error
                                toast(error)
                            }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentBlue
                    )
                ) {
                    Text(
                        text = "📷",
                        fontSize = 18.sp
                    )

                    Spacer(Modifier.width(8.dp))

                    Text(
                        text = "Fotoğraf Çek",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    @Composable
    private fun GalleryModule() {
        val context = LocalContext.current

        val images = remember {
            mutableStateListOf<String>().apply {
                addAll(loadImageUris())
            }
        }

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Galeri",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = "Kamera modülüyle çekilen fotoğraflar",
                        color = MutedText,
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        images.clear()
                        images.addAll(loadImageUris())
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = StrokeBlue.copy(alpha = 0.6f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = "Yenile",
                        color = Color.White
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (images.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Henüz fotoğraf yok",
                        color = MutedText
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    gridItems(images) { uriString ->
                        GalleryImage(
                            uri = Uri.parse(uriString),
                            context = context
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun GalleryImage(
        uri: Uri,
        context: Context
    ) {
        AndroidView(
            factory = {
                ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageURI(uri)
                }
            },
            update = {
                it.setImageURI(uri)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.Black)
                .border(
                    width = 1.dp,
                    color = StrokeBlue.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(22.dp)
                )
        )
    }

    @Composable
    private fun HelpModule() {
        ScrollColumn {
            SectionTitle("Yardım")

            Paragraph(
                "Çıkış için sağ üstteki çıkış simgesine basılır ve çıkış PIN'i girilir."
            )

            Paragraph(
                "Kiosk kilidi çalışmıyorsa uygulama Device Owner olarak kurulmamış demektir. ADB kurulum adımını tamamlayıp uygulamayı yeniden başlat."
            )

            Paragraph(
                "Mini tarayıcı ve OpenStreetMap ekranı için AndroidManifest.xml içine INTERNET izni eklenmelidir."
            )

            Paragraph(
                "Katalogdaki uygulamaların açılabilmesi için cihazda ilgili uygulamaların kurulu olması gerekir."
            )

            Paragraph(
                "Kamera fotoğraf çekmiyorsa kamera iznini kontrol et. SMS gönderimi için cihazda SIM hattı ve SMS izni gerekir."
            )
        }
    }

    @Composable
    private fun ExitDialog(
        onDismiss: () -> Unit,
        onConfirm: (String) -> Unit
    ) {
        var pin by remember {
            mutableStateOf("")
        }

        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Navy800,
            title = {
                Text(
                    text = "MDM Çıkışı",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "Uygulamadan çıkmak için yönetici çıkış PIN'ini gir.",
                        color = SoftText,
                        fontSize = 14.sp
                    )

                    Spacer(Modifier.height(14.dp))

                    MdmTextField(
                        value = pin,
                        onValueChange = {
                            pin = it.take(8)
                        },
                        label = "Çıkış PIN",
                        password = true,
                        keyboardType = KeyboardType.Number
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onConfirm(pin)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DangerRed
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Çık")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss
                ) {
                    Text(
                        text = "İptal",
                        color = AccentBlue
                    )
                }
            }
        )
    }

    @Composable
    private fun MdmTextField(
        value: String,
        onValueChange: (String) -> Unit,
        label: String,
        modifier: Modifier = Modifier.fillMaxWidth(),
        password: Boolean = false,
        keyboardType: KeyboardType = KeyboardType.Text,
        singleLine: Boolean = true,
        minLines: Int = 1
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = {
                Text(label)
            },
            modifier = modifier,
            singleLine = singleLine,
            minLines = minLines,
            shape = RoundedCornerShape(18.dp),
            visualTransformation = if (password) {
                PasswordVisualTransformation()
            } else {
                androidx.compose.ui.text.input.VisualTransformation.None
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType
            )
        )
    }

    @Composable
    private fun PulseShieldIcon() {
        val transition = rememberInfiniteTransition(
            label = "pulse"
        )

        val radius by transition.animateFloat(
            initialValue = 58f,
            targetValue = 100f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 1600,
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "radius"
        )

        val alpha by transition.animateFloat(
            initialValue = 0.20f,
            targetValue = 0.03f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 1600,
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "alpha"
        )

        Box(
            modifier = Modifier
                .size(118.dp)
                .drawBehind {
                    drawCircle(
                        color = AccentBlue.copy(alpha = alpha),
                        radius = radius
                    )
                }
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.07f))
                .border(
                    width = 1.dp,
                    color = AccentBlue.copy(alpha = 0.55f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "🛡",
                color = AccentBlue,
                fontSize = 54.sp
            )
        }
    }

    @Composable
    private fun ScrollColumn(
        content: @Composable () -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            content()
        }
    }

    @Composable
    private fun SectionTitle(
        text: String
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 21.sp,
            fontWeight = FontWeight.ExtraBold
        )

        Spacer(Modifier.height(12.dp))
    }

    @Composable
    private fun Paragraph(
        text: String
    ) {
        Text(
            text = text,
            color = SoftText,
            fontSize = 14.sp,
            lineHeight = 21.sp
        )

        Spacer(Modifier.height(12.dp))
    }

    @Composable
    private fun InfoStrip(
        label: String,
        value: String
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Navy700.copy(alpha = 0.72f))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = MutedText,
                modifier = Modifier.weight(1f),
                fontSize = 13.sp
            )

            Text(
                text = value,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }

    @Composable
    private fun PolicyItem(
        text: String
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 3.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(AccentBlue)
            )

            Spacer(Modifier.width(12.dp))

            Text(
                text = text,
                color = SoftText,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }

        Divider(
            color = StrokeBlue.copy(alpha = 0.18f)
        )
    }

    @Composable
    private fun PermissionCard(
        title: String,
        description: String,
        button: String,
        onClick: () -> Unit
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = Navy700.copy(alpha = 0.75f)
            ),
            border = BorderStroke(
                width = 1.dp,
                color = StrokeBlue.copy(alpha = 0.35f)
            )
        ) {
            Column(
                modifier = Modifier.padding(18.dp)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = description,
                    color = SoftText,
                    fontSize = 14.sp
                )

                Spacer(Modifier.height(14.dp))

                Button(
                    onClick = onClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentBlue
                    )
                ) {
                    Text(button)
                }
            }
        }
    }

    private fun capturePhoto(
        context: Context,
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val capture = imageCapture ?: run {
            onError("Kamera henüz hazır değil")
            return
        }

        val name = "YUNU_MDM_${
            SimpleDateFormat(
                "yyyyMMdd_HHmmss",
                Locale.US
            ).format(Date())
        }.jpg"

        val contentValues = ContentValues().apply {
            put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                name
            )

            put(
                MediaStore.MediaColumns.MIME_TYPE,
                "image/jpeg"
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/YunuMDM"
                )
            }
        }

        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        ).build()

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(
                    outputFileResults: ImageCapture.OutputFileResults
                ) {
                    val uri = outputFileResults.savedUri

                    if (uri != null) {
                        onSaved(uri)
                    } else {
                        onError("Fotoğraf kaydedildi ancak URI alınamadı")
                    }
                }

                override fun onError(
                    exception: ImageCaptureException
                ) {
                    onError(
                        "Fotoğraf kaydedilemedi: ${exception.localizedMessage ?: "Bilinmeyen hata"}"
                    )
                }
            }
        )
    }

    private fun sendSmsMessage(
        context: Context,
        phone: String,
        message: String
    ) {
        runCatching {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }

            smsManager.sendTextMessage(
                phone,
                null,
                message,
                null,
                null
            )
        }.onSuccess {
            toast("SMS gönderim isteği oluşturuldu")
        }.onFailure {
            toast("SMS gönderilemedi: ${it.localizedMessage ?: "Bilinmeyen hata"}")
        }
    }

    private fun saveImageUri(
        uri: Uri
    ) {
        val current = loadImageUris().toMutableList()
        val uriString = uri.toString()

        current.remove(uriString)
        current.add(0, uriString)

        prefs.edit()
            .putString(
                "image_uris",
                current.take(100).joinToString("\n")
            )
            .apply()
    }

    private fun loadImageUris(): List<String> {
        return prefs.getString("image_uris", "").orEmpty()
            .split("\n")
            .map {
                it.trim()
            }
            .filter {
                it.isNotEmpty()
            }
    }

    private fun normalizeUrl(
        input: String
    ): String {
        val cleaned = input.trim()

        if (cleaned.isBlank()) {
            return "https://www.google.com"
        }

        return when {
            cleaned.startsWith("http://") || cleaned.startsWith("https://") -> cleaned
            cleaned.contains(".") && !cleaned.contains(" ") -> "https://$cleaned"
            else -> "https://www.google.com/search?q=${Uri.encode(cleaned)}"
        }
    }

    private fun isPackageInstalled(
        context: Context,
        packageName: String
    ): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
        }.isSuccess
    }

    private fun launchExternalApp(
        context: Context,
        app: CatalogApp
    ) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)

        if (launchIntent == null) {
            toast("${app.name} cihazda yüklü değil")
            return
        }

        runCatching {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
        }.onFailure {
            toast("${app.name} açılamadı: ${it.localizedMessage ?: "Bilinmeyen hata"}")
        }
    }

    private fun openStreetMapHtml(): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="utf-8" />
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
                <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
                <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
                <style>
                    html, body, #map {
                        height: 100%;
                        width: 100%;
                        margin: 0;
                        padding: 0;
                        background: #ffffff;
                    }
                    .info {
                        position: absolute;
                        top: 12px;
                        left: 12px;
                        right: 12px;
                        z-index: 999;
                        background: rgba(8, 26, 51, 0.92);
                        color: white;
                        border-radius: 14px;
                        padding: 10px 12px;
                        font-family: Arial, sans-serif;
                        font-size: 14px;
                        box-shadow: 0 6px 18px rgba(0,0,0,0.20);
                    }
                    .info b {
                        color: #2EA7FF;
                    }
                </style>
            </head>
            <body>
                <div id="map"></div>
                <div class="info">
                    <b>Yunu MDM</b><br/>
                    Varsayılan konum: Kahramanmaraş
                </div>
                <script>
                    var lat = 37.5753;
                    var lon = 36.9228;
                    var map = L.map('map').setView([lat, lon], 13);

                    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
                        maxZoom: 19,
                        attribution: '&copy; OpenStreetMap contributors'
                    }).addTo(map);

                    L.marker([lat, lon]).addTo(map)
                        .bindPopup('Kahramanmaraş')
                        .openPopup();

                    L.circle([lat, lon], {
                        color: '#2EA7FF',
                        fillColor: '#2EA7FF',
                        fillOpacity: 0.18,
                        radius: 1800
                    }).addTo(map);
                </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun demoConversations(): List<SmsConversation> {
        return listOf(
            SmsConversation(
                sender = "MAVI",
                preview = "Son çağrı! 500 TL Kartuş puanın yarın siliniyor.\n...",
                time = "12:34",
                unreadCount = 7,
                avatarColor = Color(0xFF43C6DB)
            ),
            SmsConversation(
                sender = "ZR YATIRIM",
                preview = "Giriş Şifreniz 747613 olarak oluşturulmuştur. Ziraat Yatırım B003",
                time = "11:37",
                unreadCount = 5,
                avatarColor = Color(0xFFA855F7)
            ),
            SmsConversation(
                sender = "FINDEKS",
                preview = "Findeks Mobil'de bilgileriniz güncellenmiş olabilir. Tüm kredi ve kredi kartlarınızın borç değişimlerini g...",
                time = "10:31",
                unreadCount = 6,
                avatarColor = Color(0xFFEF5A52)
            ),
            SmsConversation(
                sender = "MONEY",
                preview = "Kampanya: Sevgili Money'li üniversite öğrencileri Migros'ta ayrıcalıklı! Migros Hemen'de ücretsiz teslimat...",
                time = "Pzt",
                unreadCount = 9,
                avatarColor = Color(0xFFA855F7)
            ),
            SmsConversation(
                sender = "ZIRAATBANK",
                preview = "EGO KART-SANAL işyerinden 04.05.2026 17:25 tarihli 50,00TL harcamanız için şifre:220077...",
                time = "Pzt",
                unreadCount = 5,
                avatarColor = Color(0xFFA855F7)
            ),
            SmsConversation(
                sender = "Yaay",
                preview = "Yaay SMS şifresi: 932919 B001",
                time = "Pzt",
                unreadCount = 1,
                avatarColor = Color(0xFF43C6DB)
            ),
            SmsConversation(
                sender = "TURKSAT",
                preview = "Sosyal açıdan desteklenmesi gereken engellilere, harp ve vazife şehitlerinin dul ve yetimleri ile gazilere yönelik...",
                time = "Pzt",
                unreadCount = 4,
                avatarColor = Color(0xFF43C6DB)
            ),
            SmsConversation(
                sender = "ERGUN TURAN",
                preview = "İstanbul'un kutlu fatihi, cihan padişahı Fatih Sultan Mehmet Han'ı ebediyete irtihalinin yıl dönümünde...",
                time = "Pzt",
                unreadCount = 0,
                avatarColor = Color(0xFFA855F7)
            )
        )
    }

    private fun toast(
        message: String
    ) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }
}

class MdmDeviceAdminReceiver : DeviceAdminReceiver()

private data class SmsConversation(
    val sender: String,
    val preview: String,
    val time: String,
    val unreadCount: Int,
    val avatarColor: Color
)

private data class CatalogApp(
    val name: String,
    val packageName: String,
    val icon: String,
    val color: Color,
    val description: String
)

private enum class MdmScreen(
    val title: String,
    val subtitle: String,
    val icon: String
) {
    Home(
        title = "Ana Panel",
        subtitle = "",
        icon = "▦"
    ),

    Info(
        title = "Info",
        subtitle = "Sistem bilgisi",
        icon = "i"
    ),

    Policies(
        title = "Policies",
        subtitle = "Güvenlik",
        icon = "✓"
    ),

    Catalog(
        title = "Catalog",
        subtitle = "Uygulamalar",
        icon = "▦"
    ),

    Messages(
        title = "Messages",
        subtitle = "SMS kutusu",
        icon = "✉"
    ),

    Network(
        title = "Network",
        subtitle = "Mini tarayıcı",
        icon = "⌁"
    ),

    Location(
        title = "Location",
        subtitle = "Harita",
        icon = "⌖"
    ),

    Camera(
        title = "Camera",
        subtitle = "Fotoğraf",
        icon = "📷"
    ),

    Gallery(
        title = "Gallery",
        subtitle = "Kayıtlar",
        icon = "□"
    ),

    Help(
        title = "Help",
        subtitle = "Destek",
        icon = "?"
    )
}

@Composable
private fun YunuMdmTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AccentBlue,
            secondary = CyanSoft,
            background = Navy900,
            surface = Navy800,
            onPrimary = Color.White,
            onSecondary = Color.White,
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = content
    )
}

private fun AppBackground(): Brush {
    return Brush.verticalGradient(
        listOf(
            Color(0xFF071A33),
            Color(0xFF061224),
            Color(0xFF020817)
        )
    )
}

private val Navy900 = Color(0xFF020817)
private val Navy800 = Color(0xFF081A33)
private val Navy700 = Color(0xFF0D2747)
private val AccentBlue = Color(0xFF2EA7FF)
private val CyanSoft = Color(0xFF38D7FF)
private val StrokeBlue = Color(0xFF6BBEFF)
private val SoftText = Color(0xFFD4E4F7)
private val MutedText = Color(0xFF8FA8C7)
private val DangerRed = Color(0xFFFF4D5E)
private val WarningAmber = Color(0xFFFFC857)
private val MessageBackground = Color(0xFFFCF8FF)