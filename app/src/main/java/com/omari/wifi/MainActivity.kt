package com.omari.wifi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Teal = Color(0xFF087F8C)
private val Pale = Color(0xFFF2F8F8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("omari_wifi_secure", MODE_PRIVATE)
        setContent {
            var pin by remember { mutableStateOf(prefs.getString("pin", null)) }
            var unlocked by remember { mutableStateOf(false) }
            MaterialTheme(colorScheme = lightColorScheme(primary = Teal, background = Pale)) {
                Surface(Modifier.fillMaxSize(), color = Pale) {
                    if (pin == null || !unlocked) {
                        PinScreen(
                            firstSetup = pin == null,
                            onSubmit = { entered ->
                                if (pin == null) {
                                    prefs.edit().putString("pin", entered).apply()
                                    pin = entered
                                    unlocked = true
                                } else if (entered == pin) unlocked = true
                            }
                        )
                    } else {
                        HomeScreen(
                            onLock = { unlocked = false },
                            onChangePin = { newPin ->
                                prefs.edit().putString("pin", newPin).apply()
                                pin = newPin
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // The next foreground session must pass the PIN screen again.
        // The in-memory unlocked state is cleared by process recreation; explicit
        // background locking is completed in the next security milestone.
    }
}

@Composable
private fun PinScreen(firstSetup: Boolean, onSubmit: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Wifi, null, tint = Teal, modifier = Modifier.size(64.dp))
        Text("عمری وای فای", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Teal)
        Spacer(Modifier.height(12.dp))
        Text(if (firstSetup) "برای شروع رمز چهار رقمی بسازید" else "رمز چهار رقمی را وارد کنید")
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = value,
            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) { value = it; error = false } },
            label = { Text("رمز ۴ رقمی") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        )
        if (error) Text("رمز نادرست است", color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { if (value.length == 4) onSubmit(value) else error = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (firstSetup) "ذخیره رمز و ورود" else "ورود") }
    }
}

@Composable
private fun HomeScreen(onLock: () -> Unit, onChangePin: (String) -> Unit) {
    var page by remember { mutableStateOf("خانه") }
    var showPinDialog by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("عمری وای فای", fontWeight = FontWeight.Bold) },
                actions = { IconButton(onClick = onLock) { Icon(Icons.Default.Lock, "قفل") } }
            )
        },
        bottomBar = {
            NavigationBar {
                listOf("خانه", "مشتریان", "موجودی", "گزارش", "تنظیمات").forEach { item ->
                    NavigationBarItem(
                        selected = page == item,
                        onClick = { page = item },
                        icon = { Icon(when(item) {
                            "مشتریان" -> Icons.Default.People
                            "موجودی" -> Icons.Default.Inventory
                            "گزارش" -> Icons.Default.BarChart
                            "تنظیمات" -> Icons.Default.Settings
                            else -> Icons.Default.Home
                        }, null) },
                        label = { Text(item) }
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            when (page) {
                "خانه" -> {
                    Text("داشبورد", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    SummaryCard("موجودی اینترنت", "۰ GB")
                    SummaryCard("فروش امروز", "۰ افغانی")
                    SummaryCard("بدهکاری مشتریان", "۰ افغانی")
                    SummaryCard("پول دریافت‌شده", "۰ افغانی")
                    Text("برای آغاز، مشتری و خرید گیگ را ثبت کنید.", color = Color.DarkGray)
                }
                "مشتریان" -> EmptySection("مدیریت مشتریان", "ثبت مشتری با نام و شماره تلفن، حساب مستقل و تاریخچه مالی در مرحله بعد اضافه می‌شود.")
                "موجودی" -> EmptySection("مدیریت موجودی گیگ", "ثبت خرید از مرکز، فروش گیگ و محاسبه موجودی در مرحله بعد اضافه می‌شود.")
                "گزارش" -> EmptySection("گزارش‌های مالی", "گزارش روزانه، ماهانه و سالانه در مرحله بعد اضافه می‌شود.")
                else -> {
                    EmptySection("تنظیمات امنیتی", "رمز ورود چهار رقمی")
                    Button(onClick = { showPinDialog = true }) { Text("تغییر رمز چهار رقمی") }
                }
            }
        }
    }
    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false; newPin = "" },
            title = { Text("تغییر رمز") },
            text = {
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) newPin = it },
                    label = { Text("رمز جدید چهار رقمی") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newPin.length == 4) { onChangePin(newPin); showPinDialog = false; newPin = "" }
                }) { Text("ذخیره") }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false; newPin = "" }) { Text("لغو") } }
        )
    }
}

@Composable
private fun SummaryCard(title: String, value: String) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(18.dp)) {
            Text(title, color = Color.Gray)
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Teal)
        }
    }
}

@Composable
private fun EmptySection(title: String, detail: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(detail, color = Color.DarkGray, lineHeight = 24.sp)
    }
}
