package com.mykhata.personal

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class TxRow(
    val id: Long, val title: String, val person: String, val kind: String,
    val amount: Double, val mode: String, val day: String, val note: String
)

class DB(ctx: Context) : SQLiteOpenHelper(ctx, "mykhata.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE tx(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, person TEXT, category TEXT, kind TEXT, amount REAL, mode TEXT, note TEXT, day TEXT)")
        db.execSQL("CREATE TABLE people(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE COLLATE NOCASE)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS people(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE COLLATE NOCASE)")
            db.execSQL("INSERT OR IGNORE INTO people(name) SELECT DISTINCT TRIM(person) FROM tx WHERE person IS NOT NULL AND TRIM(person) <> ''")
        }
    }

    fun add(title: String, person: String, category: String, kind: String, amount: Double, mode: String, note: String) {
        val cleanPerson = person.trim()
        val values = ContentValues().apply {
            put("title", title); put("person", cleanPerson); put("category", category)
            put("kind", kind); put("amount", amount); put("mode", mode); put("note", note)
            put("day", SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()))
        }
        writableDatabase.insert("tx", null, values)
        if (cleanPerson.isNotEmpty()) {
            val p = ContentValues().apply { put("name", cleanPerson) }
            writableDatabase.insertWithOnConflict("people", null, p, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    fun people(): List<String> {
        val out = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT name FROM people ORDER BY name COLLATE NOCASE", null).use {
            while (it.moveToNext()) out.add(it.getString(0))
        }
        return out
    }

    fun addPerson(name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            val values = ContentValues().apply { put("name", clean) }
            writableDatabase.insertWithOnConflict("people", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    fun rows(limit: Int = 100): List<TxRow> {
        val out = mutableListOf<TxRow>()
        readableDatabase.rawQuery(
            "SELECT id,COALESCE(title,''),COALESCE(person,''),COALESCE(kind,''),amount,COALESCE(mode,''),COALESCE(day,''),COALESCE(note,'') FROM tx ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(TxRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getDouble(4), c.getString(5), c.getString(6), c.getString(7)))
        }
        return out
    }

    fun personRows(name: String): List<TxRow> {
        val out = mutableListOf<TxRow>()
        readableDatabase.rawQuery(
            "SELECT id,COALESCE(title,''),COALESCE(person,''),COALESCE(kind,''),amount,COALESCE(mode,''),COALESCE(day,''),COALESCE(note,'') FROM tx WHERE person=? ORDER BY id DESC",
            arrayOf(name)
        ).use { c ->
            while (c.moveToNext()) out.add(TxRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getDouble(4), c.getString(5), c.getString(6), c.getString(7)))
        }
        return out
    }

    fun personBalance(name: String): Pair<Double, Double> {
        var given = 0.0
        var received = 0.0
        readableDatabase.rawQuery(
            "SELECT kind,SUM(amount) FROM tx WHERE person=? AND kind IN ('Given','Received') GROUP BY kind",
            arrayOf(name)
        ).use { c ->
            while (c.moveToNext()) {
                if (c.getString(0) == "Given") given = c.getDouble(1) else received = c.getDouble(1)
            }
        }
        return Pair(given, received)
    }

    fun monthTotals(month: String): Triple<Double, Double, Double> {
        var expense = 0.0
        var given = 0.0
        var received = 0.0
        readableDatabase.rawQuery(
            "SELECT kind,SUM(amount) FROM tx WHERE substr(day,1,7)=? GROUP BY kind",
            arrayOf(month)
        ).use { c ->
            while (c.moveToNext()) {
                when (c.getString(0)) {
                    "Expense" -> expense = c.getDouble(1)
                    "Given" -> given = c.getDouble(1)
                    "Received" -> received = c.getDouble(1)
                }
            }
        }
        return Triple(expense, given, received)
    }

    fun totals(): Triple<Double, Double, Double> {
        val month = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(Date())
        return monthTotals(month)
    }
}

class MainActivity : FragmentActivity() {
    private lateinit var db: DB
    private lateinit var prefs: SharedPreferences
    private lateinit var root: LinearLayout
    private var dark = true
    private var selectedPerson = ""

    private val bg get() = if (dark) 0xff090f1e.toInt() else 0xfff3f6fb.toInt()
    private val panel get() = if (dark) 0xff151f33.toInt() else 0xffffffff.toInt()
    private val panel2 get() = if (dark) 0xff1c2940.toInt() else 0xffe9eff8.toInt()
    private val ink get() = if (dark) 0xfff4f7ff.toInt() else 0xff172033.toInt()
    private val muted get() = if (dark) 0xff9eacc4.toInt() else 0xff718096.toInt()
    private val accent = 0xff78aaff.toInt()
    private val green = 0xff55d6a2.toInt()
    private val red = 0xffff7d89.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = DB(this)
        prefs = getSharedPreferences("security", MODE_PRIVATE)
        dark = prefs.getBoolean("dark_theme", true)
        if (prefs.getString("pin", null) == null) setupPin() else unlock()
    }

    private fun setupPin() {
        val e = EditText(this).apply { hint = "Create 4-digit PIN"; inputType = 18 }
        AlertDialog.Builder(this).setTitle("Welcome to HisabPro")
            .setMessage("Create a PIN to protect your khata.")
            .setView(e).setCancelable(false)
            .setPositiveButton("Save") { _, _ ->
                val pin = e.text.toString()
                if (pin.length >= 4) {
                    prefs.edit().putString("pin", pin).apply()
                    showHome()
                } else {
                    Toast.makeText(this, "PIN must be at least 4 digits", Toast.LENGTH_SHORT).show()
                    setupPin()
                }
            }.show()
    }

    private fun unlock() {
        val e = EditText(this).apply { hint = "Enter PIN"; inputType = 18 }
        val builder = AlertDialog.Builder(this).setTitle("HisabPro locked").setView(e)
            .setCancelable(false)
            .setPositiveButton("Unlock") { _, _ ->
                if (e.text.toString() == prefs.getString("pin", "")) showHome()
                else { Toast.makeText(this, "Incorrect PIN", Toast.LENGTH_SHORT).show(); unlock() }
            }.setNegativeButton("Exit") { _, _ -> finish() }
        val biometric = BiometricManager.from(this).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
        if (biometric) builder.setNeutralButton("Fingerprint", null)
        val dialog = builder.show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { biometricUnlock() }
    }

    private fun biometricUnlock() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    runOnUiThread { showHome() }
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    runOnUiThread { Toast.makeText(this@MainActivity, errString, Toast.LENGTH_SHORT).show() }
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder().setTitle("Unlock HisabPro")
            .setSubtitle("Use fingerprint or device biometric").setNegativeButtonText("Use PIN").build()
        prompt.authenticate(info)
    }

    private fun showHome() {
        page("HOME")
        val month = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date())
        val totals = db.totals()
        heading("Good day", "Your money, clearly organised")
        glassCard {
            small("MONTHLY OVERVIEW")
            title(month, 15)
            spacer(8)
            title("₹${money(totals.first)}", 32)
            small("PERSONAL EXPENSES")
            spacer(12)
            row {
                metric("GIVEN", "₹${money(totals.second)}", accent)
                metric("RECEIVED", "₹${money(totals.third)}", green)
            }
            small("Person-to-person transfers are tracked separately from expenses.")
        }
        sectionTitle("QUICK ACTIONS")
        row {
            actionTile("＋", "Add expense") { addTransaction("Expense") }
            actionTile("↗", "Give money") { addTransaction("Given") }
        }
        row {
            actionTile("↙", "Receive back") { addTransaction("Received") }
            actionTile("♙", "People") { showPeople() }
        }
        sectionTitle("RECENT ACTIVITY")
        val recent = db.rows(8)
        if (recent.isEmpty()) emptyState("No transactions yet", "Add your first expense or person transaction.")
        recent.forEach { transactionCard(it) }
        bottomNav("HOME")
    }

    private fun showPeople() {
        page("PEOPLE")
        heading("People", "Keep every personal balance in one place")
        val people = db.people()
        row {
            actionTile("＋", "Add person") { addPersonDialog() }
            actionTile("↗", "Give money") { choosePersonThen("Given") }
        }
        if (people.isEmpty()) emptyState("No people saved yet", "Add a person, then record money given or received.")
        people.forEach { name ->
            val balance = db.personBalance(name)
            val pending = balance.first - balance.second
            glassCard {
                row {
                    column(1f) {
                        title(name, 18)
                        small("${db.personRows(name).size} transactions")
                    }
                    column(1f) {
                        small("PENDING")
                        title("₹${money(pending)}", 18, if (pending > 0) accent else green)
                    }
                }
                button("View account") { showPerson(name) }
            }
        }
        bottomNav("PEOPLE")
    }

    private fun showPerson(name: String) {
        selectedPerson = name
        page("PERSON")
        val balance = db.personBalance(name)
        val pending = balance.first - balance.second
        heading(name, "Person account and transaction history")
        glassCard {
            small("CURRENT PENDING")
            title("₹${money(pending)}", 30, if (pending > 0) accent else green)
            row {
                metric("TOTAL GIVEN", "₹${money(balance.first)}", accent)
                metric("RECEIVED BACK", "₹${money(balance.second)}", green)
            }
        }
        row {
            actionTile("↗", "Give money") { addTransaction("Given", name) }
            actionTile("↙", "Receive back") { addTransaction("Received", name) }
        }
        sectionTitle("ACCOUNT HISTORY")
        val rows = db.personRows(name)
        if (rows.isEmpty()) emptyState("No history", "Transactions for this person will appear here.")
        rows.forEach { transactionCard(it) }
        bottomNav("PEOPLE")
    }

    private fun showReports() {
        page("REPORTS")
        heading("Reports", "Monthly personal spending and settlements")
        val month = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date())
        val t = db.totals()
        glassCard {
            small("THIS MONTH")
            title(month, 17)
            spacer(10)
            metric("PERSONAL EXPENSES", "₹${money(t.first)}", red)
            dividerLine()
            row {
                metric("TOTAL GIVEN", "₹${money(t.second)}", accent)
                metric("RECEIVED BACK", "₹${money(t.third)}", green)
            }
            small("Given and received amounts are not counted as personal expenses.")
        }
        sectionTitle("HOW TO READ THIS")
        glassCard {
            body("Personal expenses show money spent on your own purchases and bills.")
            body("Given is money lent or handed to someone. Received is money returned.")
            body("Pending balance = Total given − Total received.")
        }
        bottomNav("REPORTS")
    }

    private fun showSettings() {
        page("SETTINGS")
        heading("Settings", "Make HisabPro feel right for you")
        glassCard {
            title("Appearance", 18)
            small("Choose your preferred theme")
            row {
                actionTile(if (dark) "●" else "○", "Dark") {
                    dark = true; prefs.edit().putBoolean("dark_theme", true).apply(); showSettings()
                }
                actionTile(if (!dark) "●" else "○", "Normal") {
                    dark = false; prefs.edit().putBoolean("dark_theme", false).apply(); showSettings()
                }
            }
        }
        glassCard {
            title("App security", 18)
            small("Your app is protected with a PIN.")
            button("Change PIN") { changePinDialog() }
            button("Test fingerprint") { biometricUnlock() }
        }
        glassCard {
            title("About", 18)
            body("HisabPro • Personal khata")
            small("Your records are stored locally on this device.")
        }
        bottomNav("SETTINGS")
    }

    private fun addTransaction(kind: String, presetPerson: String = "") {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 4, 18, 0) }
        fun field(h: String, type: Int = InputType.TYPE_CLASS_TEXT): EditText =
            EditText(this).apply { hint = h; inputType = type; box.addView(this) }

        val description = field(if (kind == "Expense") "What was it for?" else "Description (optional)")
        val amount = field("Amount (₹)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val personNames = db.people()
        val personInput = AutoCompleteTextView(this).apply {
            hint = "Person name"
            threshold = 1
            setAdapter(ArrayAdapter(this@MainActivity, android.R.layout.simple_dropdown_item_1line, personNames))
            if (presetPerson.isNotBlank()) setText(presetPerson)
            if (kind == "Expense") visibility = View.GONE
        }
        box.addView(personInput)
        val category = field("Category (Food, Travel, Bills...)")
        if (kind != "Expense") category.visibility = View.GONE
        val mode = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("UPI", "Cash", "Bank", "Card", "Other"))
        }
        box.addView(mode)
        val note = field("Notes (optional)")

        AlertDialog.Builder(this).setTitle(when (kind) {
            "Expense" -> "Add expense"
            "Given" -> "Give money"
            else -> "Receive back"
        }).setView(box).setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val value = amount.text.toString().toDoubleOrNull()
                val person = personInput.text.toString().trim()
                if (value == null || value <= 0) {
                    Toast.makeText(this, "Enter a valid amount", Toast.LENGTH_SHORT).show()
                } else if (kind != "Expense" && person.isBlank()) {
                    Toast.makeText(this, "Enter or select a person name", Toast.LENGTH_SHORT).show()
                } else {
                    db.add(
                        description.text.toString().ifBlank { kind },
                        person,
                        if (kind == "Expense") category.text.toString().ifBlank { "Other" } else "People",
                        kind, value, mode.selectedItem.toString(), note.text.toString()
                    )
                    if (kind != "Expense" && person.isNotBlank()) showPerson(person) else showHome()
                }
            }.show()
    }

    private fun choosePersonThen(kind: String) {
        val people = db.people()
        if (people.isEmpty()) {
            Toast.makeText(this, "Add a person first", Toast.LENGTH_SHORT).show()
            addPersonDialog()
            return
        }
        AlertDialog.Builder(this).setTitle("Choose person")
            .setItems(people.toTypedArray()) { _, which -> addTransaction(kind, people[which]) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun addPersonDialog() {
        val edit = EditText(this).apply { hint = "Person name" }
        AlertDialog.Builder(this).setTitle("Add person").setView(edit)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val name = edit.text.toString().trim()
                if (name.isBlank()) Toast.makeText(this, "Enter a name", Toast.LENGTH_SHORT).show()
                else { db.addPerson(name); showPeople() }
            }.show()
    }

    private fun changePinDialog() {
        val edit = EditText(this).apply {
            hint = "New 4-digit PIN"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle("Change PIN").setView(edit)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val pin = edit.text.toString()
                if (pin.length >= 4) {
                    prefs.edit().putString("pin", pin).apply()
                    Toast.makeText(this, "PIN updated", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "PIN must be at least 4 digits", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun page(active: String) {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 22, 18, 16)
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun heading(main: String, sub: String) {
        title(main, 29)
        small(sub)
        spacer(18)
    }

    private fun sectionTitle(value: String) {
        spacer(12)
        title(value, 14, muted)
        spacer(6)
    }

    private fun glassCard(content: LinearLayout.() -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 17, 18, 17)
            background = rounded(panel, 24f, if (dark) 0xff2b3b58.toInt() else 0xffe1e8f2.toInt())
            content()
        }
        root.addView(card, margin(0, 8, 0, 8))
    }

    private fun row(content: LinearLayout.() -> Unit) {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            content()
        }
        root.addView(line, margin(0, 5, 0, 5))
    }

    private fun column(weight: Float, content: LinearLayout.() -> Unit) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; content() }
        addView(col, LinearLayout.LayoutParams(0, -2, weight))
    }

    private fun metric(name: String, value: String, color: Int) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(label(name, 10, muted, true))
        box.addView(label(value, 19, color, true))
        addView(box, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun actionTile(symbol: String, name: String, click: () -> Unit) {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(12, 15, 12, 15)
            background = rounded(panel2, 20f, panel2)
            isClickable = true
            isFocusable = true
            setOnClickListener { click() }
            addView(label(symbol, 24, accent, true))
            addView(label(name, 13, ink, true))
        }
        addView(tile, LinearLayout.LayoutParams(0, -2, 1f).apply {
            setMargins(4, 4, 4, 4)
        })
    }

    private fun transactionCard(tx: TxRow) {
        glassCard {
            row {
                column(1f) {
                    title(tx.title.ifBlank { tx.kind }, 15)
                    small("${tx.person.ifBlank { tx.kind }}  •  ${tx.day}  •  ${tx.mode}")
                }
                val positive = tx.kind == "Received"
                val prefix = if (tx.kind == "Expense" || tx.kind == "Given") "−" else "+"
                title("$prefix₹${money(tx.amount)}", 16, if (positive) green else if (tx.kind == "Expense" || tx.kind == "Given") red else green)
            }
            if (tx.note.isNotBlank()) small(tx.note)
        }
    }

    private fun emptyState(titleText: String, detail: String) {
        glassCard { title(titleText, 17); small(detail) }
    }

    private fun button(text: String, click: () -> Unit) {
        val b = Button(this).apply { this.text = text; setOnClickListener { click() } }
        addView(b, margin(0, 8, 0, 0))
    }

    private fun body(value: String) {
        addView(label(value, 13, muted, false))
    }

    private fun dividerLine() {
        val v = View(this).apply { setBackgroundColor(if (dark) 0xff34435d.toInt() else 0xffe1e7f0.toInt()) }
        addView(v, LinearLayout.LayoutParams(-1, 1).apply { setMargins(0, 12, 0, 12) })
    }

    private fun small(value: String) {
        root.addView(label(value, 12, muted, false))
    }

    private fun title(value: String, size: Int, color: Int = ink) {
        root.addView(label(value, size, color, true))
    }

    private fun spacer(height: Int) {
        root.addView(View(this), LinearLayout.LayoutParams(1, height))
    }

    private fun label(value: String, size: Int, color: Int, bold: Boolean) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, 4, 0, 4)
        }

    private fun bottomNav(active: String) {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(3, 10, 3, 4)
            background = rounded(panel, 22f, panel)
        }
        val items = listOf(
            Triple("HOME", "⌂", "Home"),
            Triple("PEOPLE", "♙", "People"),
            Triple("REPORTS", "▤", "Reports"),
            Triple("SETTINGS", "⚙", "Settings")
        )
        items.forEach { item ->
            val selected = item.first == active
            val b = TextView(this).apply {
                text = "${item.second}\n${item.third}"
                gravity = Gravity.CENTER
                textSize = 11f
                setTextColor(if (selected) accent else muted)
                setPadding(5, 7, 5, 7)
                setOnClickListener {
                    when (item.first) {
                        "HOME" -> showHome()
                        "PEOPLE" -> showPeople()
                        "REPORTS" -> showReports()
                        else -> showSettings()
                    }
                }
            }
            nav.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav, margin(0, 18, 0, 0))
    }

    private fun rounded(color: Int, radius: Float, stroke: Int = color) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            setStroke(1, stroke)
        }

    private fun margin(l: Int, t: Int, r: Int, b: Int) =
        LinearLayout.LayoutParams(-1, -2).apply { setMargins(l, t, r, b) }

    private fun money(value: Double) = String.format(Locale("en", "IN"), "%,.2f", value)
}
