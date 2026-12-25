package com.omari.wifi

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val Teal = Color(0xFF087F8C)
private val Pale = Color(0xFFF2F8F8)
private val moneyFmt = java.text.NumberFormat.getIntegerInstance(java.util.Locale.US)

private data class Customer(val id: String, val name: String, val phone: String)
private data class Ledger(val customerId: String, val type: String, val amount: Long, val gb: Double, val note: String, val date: String)
private data class StockBuy(val gb: Double, val cost: Long, val source: String, val date: String, val note: String)
private data class Expense(val title: String, val amount: Long, val date: String, val note: String)

class MainActivity : FragmentActivity() {
    private val locked = mutableStateOf(true)
    private lateinit var prefs: android.content.SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("omari_wifi_secure", MODE_PRIVATE)
        setContent {
            var pin by remember { mutableStateOf(prefs.getString("pin", null)) }
            var biometricEnabled by remember { mutableStateOf(prefs.getBoolean("biometric", false)) }
            val customers = remember { mutableStateListOf<Customer>().apply { addAll(loadCustomers()) } }
            val ledger = remember { mutableStateListOf<Ledger>().apply { addAll(loadLedger()) } }
            val buys = remember { mutableStateListOf<StockBuy>().apply { addAll(loadBuys()) } }
            val expenses = remember { mutableStateListOf<Expense>().apply { addAll(loadExpenses()) } }

            fun persist() {
                saveAll(customers, ledger, buys, expenses)
            }

            MaterialTheme(colorScheme = lightColorScheme(primary = Teal, background = Pale)) {
                Surface(Modifier.fillMaxSize(), color = Pale) {
                    if (pin == null || locked.value) {
                        PinScreen(
                            firstSetup = pin == null,
                            biometricEnabled = biometricEnabled,
                            onFingerprint = { authenticate(
                                onSuccess = { locked.value = false },
                                onFailure = {}
                            ) },
                            onSubmit = { entered ->
                                if (pin == null) {
                                    prefs.edit().putString("pin", entered).apply()
                                    pin = entered
                                    locked.value = false
                                } else if (entered == pin) locked.value = false
                            }
                        )
                    } else {
                        HomeScreen(
                            customers = customers,
                            ledger = ledger,
                            buys = buys,
                            expenses = expenses,
                            biometricEnabled = biometricEnabled,
                            onBiometricChange = {
                                biometricEnabled = it
                                prefs.edit().putBoolean("biometric", it).apply()
                            },
                            onLock = { locked.value = true },
                            onChangePin = { value ->
                                prefs.edit().putString("pin", value).apply()
                                pin = value
                            },
                            onAddCustomer = { name, phone ->
                                customers.add(Customer(java.util.UUID.randomUUID().toString(), name, phone))
                                persist()
                            },
                            onBuy = { gb, cost, source, note ->
                                buys.add(StockBuy(gb, cost, source, LocalDate.now().toString(), note))
                                persist()
                            },
                            onSale = { customerId, gb, price, paid, note ->
                                ledger.add(Ledger(customerId, "sale", price, gb, note, LocalDate.now().toString()))
                                if (paid > 0) ledger.add(Ledger(customerId, "payment", -paid, 0.0, "پرداخت هنگام فروش", LocalDate.now().toString()))
                                persist()
                            },
                            onPayment = { customerId, amount, note ->
                                ledger.add(Ledger(customerId, "payment", -amount, 0.0, note, LocalDate.now().toString()))
                                persist()
                            },
                            onAdjustment = { customerId, amount, isDebt, note ->
                                ledger.add(Ledger(customerId, if (isDebt) "debit" else "credit", if (isDebt) amount else -amount, 0.0, note, LocalDate.now().toString()))
                                persist()
                            },
                            onExpense = { title, amount, note ->
                                expenses.add(Expense(title, amount, LocalDate.now().toString(), note))
                                persist()
                            }
                        )
                    }
                }
            }
        }
    }

    private fun authenticate(onSuccess: () -> Unit, onFailure: () -> Unit) {
        val manager = BiometricManager.from(this)
        if (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) != BiometricManager.BIOMETRIC_SUCCESS) {
            onFailure()
            return
        }
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onSuccess() }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { onFailure() }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("ورود به عمری وای فای")
            .setSubtitle("اثر انگشت یا قفل دستگاه را تأیید کنید")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }

    private fun loadCustomers(): List<Customer> = runCatching {
        val a = JSONArray(prefs.getString("customers", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); Customer(o.getString("id"), o.getString("name"), o.getString("phone")) }
    }.getOrDefault(emptyList())

    private fun loadLedger(): List<Ledger> = runCatching {
        val a = JSONArray(prefs.getString("ledger", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); Ledger(o.getString("customerId"), o.getString("type"), o.getLong("amount"), o.getDouble("gb"), o.getString("note"), o.getString("date")) }
    }.getOrDefault(emptyList())

    private fun loadBuys(): List<StockBuy> = runCatching {
        val a = JSONArray(prefs.getString("buys", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); StockBuy(o.getDouble("gb"), o.getLong("cost"), o.getString("source"), o.getString("date"), o.getString("note")) }
    }.getOrDefault(emptyList())

    private fun loadExpenses(): List<Expense> = runCatching {
        val a = JSONArray(prefs.getString("expenses", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); Expense(o.getString("title"), o.getLong("amount"), o.getString("date"), o.getString("note")) }
    }.getOrDefault(emptyList())

    private fun saveAll(c: List<Customer>, l: List<Ledger>, b: List<StockBuy>, e: List<Expense>) {
        val ca = JSONArray(); c.forEach { ca.put(JSONObject().put("id",it.id).put("name",it.name).put("phone",it.phone)) }
        val la = JSONArray(); l.forEach { la.put(JSONObject().put("customerId",it.customerId).put("type",it.type).put("amount",it.amount).put("gb",it.gb).put("note",it.note).put("date",it.date)) }
        val ba = JSONArray(); b.forEach { ba.put(JSONObject().put("gb",it.gb).put("cost",it.cost).put("source",it.source).put("date",it.date).put("note",it.note)) }
        val ea = JSONArray(); e.forEach { ea.put(JSONObject().put("title",it.title).put("amount",it.amount).put("date",it.date).put("note",it.note)) }
        prefs.edit().putString("customers",ca.toString()).putString("ledger",la.toString()).putString("buys",ba.toString()).putString("expenses",ea.toString()).apply()
    }

    override fun onStop() { locked.value = true; super.onStop() }
}

@Composable
private fun PinScreen(firstSetup: Boolean, biometricEnabled: Boolean, onFingerprint: () -> Unit, onSubmit: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.Wifi, null, tint = Teal, modifier = Modifier.size(64.dp))
        Text("عمری وای فای", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Teal)
        Spacer(Modifier.height(12.dp))
        Text(if (firstSetup) "برای شروع رمز چهار رقمی بسازید" else "رمز چهار رقمی را وارد کنید")
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(value, { if (it.length <= 4 && it.all(Char::isDigit)) { value = it; error = false } }, label = { Text("رمز ۴ رقمی") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        if (error) Text("رمز نادرست است", color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(16.dp))
        Button(onClick = { if (value.length == 4) onSubmit(value) else error = true }, modifier = Modifier.fillMaxWidth()) { Text(if (firstSetup) "ذخیره رمز و ورود" else "ورود") }
        if (!firstSetup && biometricEnabled) {
            TextButton(onClick = onFingerprint) { Icon(Icons.Default.Fingerprint, null); Spacer(Modifier.width(6.dp)); Text("ورود با اثر انگشت") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    customers: List<Customer>, ledger: List<Ledger>, buys: List<StockBuy>, expenses: List<Expense>,
    biometricEnabled: Boolean, onBiometricChange: (Boolean) -> Unit, onLock: () -> Unit, onChangePin: (String) -> Unit,
    onAddCustomer: (String,String) -> Unit, onBuy: (Double,Long,String,String) -> Unit,
    onSale: (String,Double,Long,Long,String) -> Unit, onPayment: (String,Long,String) -> Unit,
    onAdjustment: (String,Long,Boolean,String) -> Unit, onExpense: (String,Long,String) -> Unit
) {
    var page by remember { mutableStateOf("خانه") }
    var dialog by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Customer?>(null) }
    var showPin by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    val boughtGb = buys.sumOf { it.gb }
    val soldGb = ledger.filter { it.type == "sale" }.sumOf { it.gb }
    val stockGb = boughtGb - soldGb
    val sales = ledger.filter { it.type == "sale" }.sumOf { it.amount }
    val received = -ledger.filter { it.type == "payment" }.sumOf { it.amount }
    val debt = customers.sumOf { c -> ledger.filter { it.customerId == c.id }.sumOf { it.amount } }
    val expenseTotal = expenses.sumOf { it.amount }
    val costPerGb = if (boughtGb > 0) buys.sumOf { it.cost }.toDouble() / boughtGb else 0.0
    val profit = sales - (costPerGb * soldGb).toLong() - expenseTotal

    Scaffold(
        topBar = { TopAppBar(title = { Text("عمری وای فای", fontWeight = FontWeight.Bold) }, actions = { IconButton(onClick = onLock) { Icon(Icons.Default.Lock, "قفل") } }) },
        bottomBar = {
            NavigationBar {
                listOf("خانه","مشتریان","موجودی","گزارش","تنظیمات").forEach { item ->
                    NavigationBarItem(selected = page == item, onClick = { page = item }, icon = {
                        Icon(when(item) { "مشتریان" -> Icons.Default.People; "موجودی" -> Icons.Default.Inventory; "گزارش" -> Icons.Default.BarChart; "تنظیمات" -> Icons.Default.Settings; else -> Icons.Default.Home }, null)
                    }, label = { Text(item) })
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
            when(page) {
                "خانه" -> {
                    Text("داشبورد مدیریت", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCard("موجودی گیگ", formatGb(stockGb), Modifier.weight(1f))
                        MetricCard("مشتریان", customers.size.toString(), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCard("فروش کل", money(sales), Modifier.weight(1f))
                        MetricCard("دریافتی", money(received), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCard("بدهی خالص", money(debt), Modifier.weight(1f))
                        MetricCard("سود تقریبی", money(profit), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("عملیات سریع", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    ActionButton("ثبت مشتری", Icons.Default.PersonAdd) { dialog = "customer" }
                    ActionButton("خرید گیگ از مرکز", Icons.Default.AddShoppingCart) { dialog = "buy" }
                    ActionButton("فروش اینترنت به مشتری", Icons.Default.Wifi) { dialog = "sale" }
                    ActionButton("ثبت پرداخت مشتری", Icons.Default.Payments) { dialog = "payment" }
                    ActionButton("ثبت هزینه", Icons.Default.ReceiptLong) { dialog = "expense" }
                }
                "مشتریان" -> {
                    Text("دفتر حساب مشتریان", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = { dialog = "customer" }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.PersonAdd,null); Text("  ثبت مشتری جدید") }
                    OutlinedButton(onClick = { dialog = "adjustment" }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.EditNote,null); Text("  ثبت بدهکاری یا طلبکاری دستی") }
                    if (customers.isEmpty()) EmptyHint("هنوز مشتری ثبت نشده است.")
                    customers.forEach { c ->
                        val bal = ledger.filter { it.customerId == c.id }.sumOf { it.amount }
                        Card(Modifier.fillMaxWidth().padding(vertical=4.dp).clickable { chosen = c }, shape = RoundedCornerShape(14.dp)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text(c.name, fontWeight = FontWeight.Bold); Text(c.phone, color = Color.Gray) }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(money(kotlin.math.abs(bal)), color = if (bal > 0) Color(0xFFB3261E) else Color(0xFF087F8C), fontWeight = FontWeight.Bold)
                                    Text(if (bal > 0) "بدهکار" else if (bal < 0) "طلبکار" else "تسویه", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                "موجودی" -> {
                    Text("انبار و خرید اینترنت", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    MetricCard("کل خریداری‌شده", formatGb(boughtGb), Modifier.fillMaxWidth())
                    MetricCard("کل فروخته‌شده", formatGb(soldGb), Modifier.fillMaxWidth())
                    MetricCard("باقی‌مانده", formatGb(stockGb), Modifier.fillMaxWidth())
                    Button(onClick = { dialog = "buy" }, modifier = Modifier.fillMaxWidth()) { Text("ثبت خرید گیگ از مرکز") }
                    Text("تاریخچه خریدها", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    buys.asReversed().forEach { b ->
                        InfoCard(b.source + " • " + b.date, formatGb(b.gb) + "  |  " + money(b.cost), b.note)
                    }
                    Text("فروش‌ها", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    ledger.filter { it.type == "sale" }.asReversed().forEach { e ->
                        val name = customers.firstOrNull { it.id == e.customerId }?.name ?: "مشتری"
                        InfoCard(name + " • " + e.date, formatGb(e.gb) + "  |  " + money(e.amount), e.note)
                    }
                }
                "گزارش" -> {
                    var period by remember { mutableStateOf("امروز") }
                    Text("گزارش مالی", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("امروز","ماه","سال","همه").forEach { p -> FilterChip(selected = period == p, onClick = { period = p }, label = { Text(p) }) }
                    }
                    val today = LocalDate.now()
                    fun matches(date: String): Boolean {
                        val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return false
                        return when(period) { "امروز" -> d == today; "ماه" -> d.year == today.year && d.month == today.month; "سال" -> d.year == today.year; else -> true }
                    }
                    val filtered = ledger.filter { matches(it.date) }
                    val s = filtered.filter { it.type == "sale" }.sumOf { it.amount }
                    val r = -filtered.filter { it.type == "payment" }.sumOf { it.amount }
                    val g = filtered.filter { it.type == "sale" }.sumOf { it.gb }
                    val ex = expenses.filter { matches(it.date) }.sumOf { it.amount }
                    val cogs = (costPerGb * g).toLong()
                    MetricCard("فروش", money(s), Modifier.fillMaxWidth())
                    MetricCard("پول دریافت‌شده", money(r), Modifier.fillMaxWidth())
                    MetricCard("گیگ فروخته‌شده", formatGb(g), Modifier.fillMaxWidth())
                    MetricCard("هزینه‌ها", money(ex), Modifier.fillMaxWidth())
                    MetricCard("سود تخمینی", money(s-cogs-ex), Modifier.fillMaxWidth())
                    Text("هزینه‌های ثبت‌شده", fontWeight = FontWeight.Bold)
                    expenses.filter { matches(it.date) }.asReversed().forEach { InfoCard(it.title + " • " + it.date, money(it.amount), it.note) }
                    Button(onClick = { dialog = "expense" }, modifier = Modifier.fillMaxWidth()) { Text("ثبت هزینه جدید") }
                }
                else -> {
                    Text("تنظیمات", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    InfoCard("امنیت برنامه", "قفل با رمز چهار رقمی", "هنگام خروج و رفتن به پس‌زمینه دوباره قفل می‌شود.")
                    Button(onClick = { showPin = true }, modifier = Modifier.fillMaxWidth()) { Text("تغییر رمز چهار رقمی") }
                    Row(Modifier.fillMaxWidth().padding(vertical=12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("ورود با اثر انگشت", fontWeight = FontWeight.Bold); Text("از حسگر واقعی دستگاه استفاده می‌کند.", fontSize=12.sp, color=Color.Gray) }
                        Switch(checked = biometricEnabled, onCheckedChange = onBiometricChange)
                    }
                    Text("واحد پول: افغانی (AFN)", fontWeight = FontWeight.Bold)
                    Text("ذخیره‌سازی: داخل گوشی و قابل استفاده بدون اینترنت", color = Color.Gray)
                }
            }
        }
    }

    if (dialog.isNotEmpty()) {
        when(dialog) {
            "customer" -> DataDialog("ثبت مشتری", listOf("نام مشتری","شماره تلفن"), listOf(KeyboardType.Text,KeyboardType.Phone), onDismiss={dialog=""}) { v ->
                if (v[0].isNotBlank() && v[1].isNotBlank()) onAddCustomer(v[0].trim(),v[1].trim())
                dialog=""
            }
            "buy" -> DataDialog("خرید گیگ از مرکز", listOf("مقدار گیگابایت","قیمت کل به افغانی","نام فروشنده یا مرکز","توضیحات (اختیاری)"), listOf(KeyboardType.Decimal,KeyboardType.Number,KeyboardType.Text,KeyboardType.Text), onDismiss={dialog=""}) { v ->
                val gb=v[0].toDoubleOrNull() ?: 0.0; val cost=v[1].toLongOrNull() ?: 0L
                if(gb>0 && cost>=0 && v[2].isNotBlank()) onBuy(gb,cost,v[2].trim(),v[3])
                dialog=""
            }
            "sale" -> CustomerTransactionDialog("فروش اینترنت", customers, true, onDismiss={dialog=""}) { id,gb,amount,paid,note ->
                val available = buys.sumOf { it.gb } - ledger.filter { it.type=="sale" }.sumOf { it.gb }
                if(gb>0 && gb<=available && amount>0 && paid>=0 && paid<=amount) onSale(id,gb,amount,paid,note)
                dialog=""
            }
            "payment" -> CustomerTransactionDialog("ثبت پرداخت مشتری", customers, false, onDismiss={dialog=""}) { id,_,amount,_,note ->
                if(amount>0) onPayment(id,amount,note)
                dialog=""
            }
            "adjustment" -> AdjustmentDialog(customers, onDismiss={dialog=""}) { id,amount,isDebt,note ->
                if(amount>0) onAdjustment(id,amount,isDebt,note)
                dialog=""
            }
            "expense" -> DataDialog("ثبت هزینه", listOf("عنوان هزینه (برق، تعمیرات و...)","مبلغ به افغانی","توضیحات (اختیاری)"), listOf(KeyboardType.Text,KeyboardType.Number,KeyboardType.Text), onDismiss={dialog=""}) { v ->
                val amount=v[1].toLongOrNull() ?: 0L
                if(v[0].isNotBlank() && amount>0) onExpense(v[0].trim(),amount,v[2])
                dialog=""
            }
        }
    }
    if (chosen != null) {
        val c=chosen!!
        val history=ledger.filter { it.customerId==c.id }
        val balance=history.sumOf { it.amount }
        AlertDialog(onDismissRequest={chosen=null}, title={Text(c.name)}, text={
            Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())) {
                Text("شماره: " + c.phone)
                Text("مانده حساب: " + money(kotlin.math.abs(balance)) + " " + if(balance>0) "بدهکار" else if(balance<0) "طلبکار" else "تسویه", fontWeight=FontWeight.Bold)
                Spacer(Modifier.height(10.dp)); Text("تاریخچه حساب", fontWeight=FontWeight.Bold)
                if(history.isEmpty()) Text("هنوز گردش حسابی ثبت نشده است.")
                history.asReversed().forEach { e ->
                    val label=when(e.type) { "sale" -> "فروش اینترنت"; "payment" -> "پرداخت"; "debit" -> "بدهکاری دستی"; else -> "طلبکاری دستی" }
                    Text(label + " • " + e.date + " • " + money(kotlin.math.abs(e.amount)) + if(e.gb>0) " • " + formatGb(e.gb) else "")
                    if(e.note.isNotBlank()) Text(e.note, color=Color.Gray, fontSize=12.sp)
                    Divider()
                }
            }
        }, confirmButton={ TextButton(onClick={chosen=null}) { Text("بستن") } }, dismissButton={
            TextButton(onClick={chosen=null; dialog="payment"}) { Text("ثبت پرداخت") }
        })
    }
    if(showPin) AlertDialog(onDismissRequest={showPin=false;newPin=""}, title={Text("تغییر رمز ورود")}, text={
        OutlinedTextField(newPin,{if(it.length<=4 && it.all(Char::isDigit)) newPin=it},label={Text("رمز جدید ۴ رقمی")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),visualTransformation=PasswordVisualTransformation())
    }, confirmButton={TextButton(onClick={if(newPin.length==4){onChangePin(newPin);showPin=false;newPin=""}}){Text("ذخیره")}}, dismissButton={TextButton(onClick={showPin=false;newPin=""}){Text("لغو")}})
}

@Composable
private fun DataDialog(title: String, labels: List<String>, types: List<KeyboardType>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val values= remember(title) { mutableStateListOf<String>().apply { repeat(labels.size){add("")} } }
    AlertDialog(onDismissRequest=onDismiss, title={Text(title)}, text={
        Column(Modifier.heightIn(max=430.dp).verticalScroll(rememberScrollState())) {
            labels.forEachIndexed { i,label ->
                OutlinedTextField(value=values[i],onValueChange={values[i]=it},label={Text(label)},modifier=Modifier.fillMaxWidth().padding(vertical=4.dp),keyboardOptions=KeyboardOptions(keyboardType=types[i]),singleLine=true)
            }
        }
    }, confirmButton={TextButton(onClick={onSave(values.toList())}){Text("ثبت")}}, dismissButton={TextButton(onClick=onDismiss){Text("لغو")}})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerTransactionDialog(title: String, customers: List<Customer>, sale: Boolean, onDismiss: () -> Unit, onSave: (String,Double,Long,Long,String) -> Unit) {
    var customerId by remember { mutableStateOf(customers.firstOrNull()?.id ?: "") }
    var expanded by remember { mutableStateOf(false) }
    var gb by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var paid by remember { mutableStateOf("0") }
    var note by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=onDismiss,title={Text(title)},text={
        Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState())) {
            if(customers.isEmpty()) Text("ابتدا یک مشتری ثبت کنید.")
            else {
                ExposedDropdownMenuBox(expanded=expanded,onExpandedChange={expanded=it}) {
                    OutlinedTextField(value=customers.firstOrNull{it.id==customerId}?.name ?: "انتخاب مشتری",onValueChange={},readOnly=true,label={Text("مشتری")},trailingIcon={ExposedDropdownMenuDefaults.TrailingIcon(expanded)},modifier=Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
                        customers.forEach { c -> DropdownMenuItem(text={Text(c.name+" • "+c.phone)},onClick={customerId=c.id;expanded=false}) }
                    }
                }
            }
            if(sale) OutlinedTextField(gb,{gb=it},label={Text("مقدار گیگابایت")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
            OutlinedTextField(amount,{amount=it},label={Text(if(sale) "قیمت فروش به افغانی" else "مبلغ پرداخت به افغانی")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
            if(sale) OutlinedTextField(paid,{paid=it},label={Text("مبلغ پرداخت‌شده")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
            OutlinedTextField(note,{note=it},label={Text("توضیحات (اختیاری)")},modifier=Modifier.fillMaxWidth())
        }
    },confirmButton={TextButton(onClick={
        if(customerId.isNotBlank()) onSave(customerId,gb.toDoubleOrNull() ?: 0.0,amount.toLongOrNull() ?: 0L,paid.toLongOrNull() ?: 0L,note)
    }){Text("ثبت")}},dismissButton={TextButton(onClick=onDismiss){Text("لغو")}})
}

@Composable
private fun MetricCard(title:String,value:String,modifier:Modifier=Modifier) {
    Card(modifier.padding(vertical=5.dp),shape=RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) { Text(title,color=Color.Gray,fontSize=13.sp); Text(value,color=Teal,fontWeight=FontWeight.Bold,fontSize=21.sp) }
    }
}
@Composable
private fun ActionButton(title:String,icon: androidx.compose.ui.graphics.vector.ImageVector,onClick:()->Unit) {
    OutlinedButton(onClick=onClick,modifier=Modifier.fillMaxWidth().padding(vertical=3.dp)) { Icon(icon,null); Spacer(Modifier.width(8.dp)); Text(title) }
}
@Composable
private fun InfoCard(title:String,value:String,note:String) {
    Card(Modifier.fillMaxWidth().padding(vertical=4.dp),shape=RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(12.dp)) { Text(title,fontWeight=FontWeight.Bold); Text(value,color=Teal); if(note.isNotBlank()) Text(note,color=Color.Gray,fontSize=12.sp) }
    }
}
@Composable
private fun EmptyHint(text:String) { Text(text,color=Color.Gray,modifier=Modifier.padding(18.dp)) }

private fun money(v:Long):String = moneyFmt.format(v) + " افغانی"
private fun formatGb(v:Double):String = String.format(java.util.Locale.US,"%.2f GB",v)


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdjustmentDialog(customers: List<Customer>, onDismiss: () -> Unit, onSave: (String,Long,Boolean,String) -> Unit) {
    var customerId by remember { mutableStateOf(customers.firstOrNull()?.id ?: "") }
    var expanded by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var isDebt by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=onDismiss,title={Text("ثبت گردش دستی حساب")},text={
        Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())) {
            if(customers.isEmpty()) Text("ابتدا مشتری ثبت کنید.")
            else {
                ExposedDropdownMenuBox(expanded=expanded,onExpandedChange={expanded=it}) {
                    OutlinedTextField(value=customers.firstOrNull{it.id==customerId}?.name ?: "انتخاب مشتری",onValueChange={},readOnly=true,label={Text("مشتری")},trailingIcon={ExposedDropdownMenuDefaults.TrailingIcon(expanded)},modifier=Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
                        customers.forEach { c -> DropdownMenuItem(text={Text(c.name+" • "+c.phone)},onClick={customerId=c.id;expanded=false}) }
                    }
                }
            }
            Text("نوع ثبت",fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=10.dp))
            Row(verticalAlignment=Alignment.CenterVertically) {
                RadioButton(selected=isDebt,onClick={isDebt=true}); Text("مشتری بدهکار شود")
                Spacer(Modifier.width(8.dp))
                RadioButton(selected=!isDebt,onClick={isDebt=false}); Text("مشتری طلبکار شود")
            }
            OutlinedTextField(amount,{amount=it},label={Text("مبلغ به افغانی")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
            OutlinedTextField(note,{note=it},label={Text("توضیحات (اختیاری)")},modifier=Modifier.fillMaxWidth())
        }
    },confirmButton={TextButton(onClick={
        val value=amount.toLongOrNull() ?: 0L
        if(customerId.isNotBlank() && value>0) onSave(customerId,value,isDebt,note)
    }){Text("ثبت")}},dismissButton={TextButton(onClick=onDismiss){Text("لغو")}})
}
