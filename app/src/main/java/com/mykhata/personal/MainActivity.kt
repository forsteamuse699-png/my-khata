package com.mykhata.personal

import android.app.AlertDialog
import android.os.Bundle
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Typeface
import android.widget.*
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import android.text.InputType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.Context
import android.content.SharedPreferences

class DB(ctx: Context) : SQLiteOpenHelper(ctx, "mykhata.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE tx(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT,
                person TEXT,
                category TEXT,
                kind TEXT,
                amount REAL,
                mode TEXT,
                note TEXT,
                day TEXT
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // No database migrations are needed in version 1.
    }

    fun add(
        title: String,
        person: String,
        category: String,
        kind: String,
        amount: Double,
        mode: String,
        note: String
    ) {
        val values = ContentValues().apply {
            put("title", title)
            put("person", person)
            put("category", category)
            put("kind", kind)
            put("amount", amount)
            put("mode", mode)
            put("note", note)
            put("day", SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()))
        }
        writableDatabase.insert("tx", null, values)
    }

    fun totals(): Triple<Double, Double, Double> {
        val cursor = readableDatabase.rawQuery(
            "SELECT kind, SUM(amount) FROM tx GROUP BY kind",
            null
        )
        var income = 0.0
        var expense = 0.0
        while (cursor.moveToNext()) {
            val kind = cursor.getString(0)
            val amount = cursor.getDouble(1)
            if (kind == "Income" || kind == "Received") income += amount
            else expense += amount
        }
        cursor.close()
        return Triple(income, expense, income - expense)
    }

    fun rows(): List<Array<String>> {
        val output = mutableListOf<Array<String>>()
        val cursor = readableDatabase.rawQuery(
            "SELECT title,person,kind,amount,mode,day FROM tx ORDER BY id DESC LIMIT 100",
            null
        )
        while (cursor.moveToNext()) {
            output.add(
                arrayOf(
                    cursor.getString(0) ?: "",
                    cursor.getString(1) ?: "",
                    cursor.getString(2) ?: "",
                    cursor.getDouble(3).toString(),
                    cursor.getString(4) ?: "",
                    cursor.getString(5) ?: ""
                )
            )
        }
        cursor.close()
        return output
    }
}

class MainActivity : FragmentActivity() {
    private lateinit var db: DB
    private lateinit var root: LinearLayout
    private lateinit var prefs: SharedPreferences

    private val ink = 0xff172033.toInt()
    private val muted = 0xff718096.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = DB(this)
        prefs = getSharedPreferences("security", MODE_PRIVATE)
        if (prefs.getString("pin", null) == null) setupPin() else unlock()
    }

    private fun setupPin() {
        val edit = EditText(this).apply {
            hint = "Create 4-digit PIN"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }

        AlertDialog.Builder(this)
            .setTitle("Set up My Khata")
            .setMessage("Create a PIN. You can use it whenever you open the app.")
            .setView(edit)
            .setCancelable(false)
            .setPositiveButton("Save") { _, _ ->
                val pin = edit.text.toString()
                if (pin.length >= 4) {
                    prefs.edit().putString("pin", pin).apply()
                    showHome()
                } else {
                    Toast.makeText(this, "PIN must be at least 4 digits", Toast.LENGTH_LONG).show()
                    setupPin()
                }
            }
            .show()
    }

    private fun unlock() {
        val edit = EditText(this).apply {
            hint = "Enter PIN"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }

        val builder = AlertDialog.Builder(this)
            .setTitle("My Khata is locked")
            .setView(edit)
            .setCancelable(false)
            .setPositiveButton("Unlock") { _, _ ->
                if (edit.text.toString() == prefs.getString("pin", "")) {
                    showHome()
                } else {
                    Toast.makeText(this, "Incorrect PIN", Toast.LENGTH_SHORT).show()
                    unlock()
                }
            }
            .setNegativeButton("Exit") { _, _ -> finish() }

        val canUseBiometric = BiometricManager.from(this).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS

        if (canUseBiometric) builder.setNeutralButton("Fingerprint", null)

        val dialog = builder.show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            biometricUnlock()
        }
    }

    private fun biometricUnlock() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    runOnUiThread { showHome() }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, errString, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock My Khata")
            .setSubtitle("Use your fingerprint or device biometric")
            .setNegativeButtonText("Use PIN")
            .build()

        prompt.authenticate(info)
    }

    private fun showHome() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 18)
            setBackgroundColor(0xfff5f7fb.toInt())
        }

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        text(root, "MY KHATA", 24, ink, true)
        text(root, "Personal expense manager", 14, muted, false)

        val totals = db.totals()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 18)
            background = rounded(0xffffffff.toInt(), 22f)
        }
        card.addView(label("CURRENT NET FLOW", 12, muted))
        card.addView(label("₹${money(totals.third)}", 30, ink))

        val metrics = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        metrics.addView(
            metric("INCOME", "₹${money(totals.first)}", 0xff15803d.toInt()),
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        metrics.addView(
            metric("EXPENSE", "₹${money(totals.second)}", 0xffdc2626.toInt()),
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        card.addView(metrics)
        root.addView(card, margin(0, 18, 0, 14))

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        action(actions, "+ Expense") { addDialog("Expense") }
        action(actions, "+ Income") { addDialog("Income") }
        root.addView(actions)

        val actions2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        action(actions2, "Give money") { addDialog("Given") }
        action(actions2, "Receive back") { addDialog("Received") }
        root.addView(actions2)

        text(root, "RECENT TRANSACTIONS", 17, ink, true, 22)
        db.rows().forEach { row ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(14, 12, 14, 12)
                background = rounded(-1, 14f)
            }
            item.addView(label(row[0], 16, ink))
            val detail = row[1].ifBlank { row[2] }
            item.addView(label("$detail  •  ${row[5]}  •  ${row[4]}", 12, muted))

            val amountPrefix = if (row[2] == "Expense" || row[2] == "Given") "-₹" else "+₹"
            val amountColor = if (amountPrefix.startsWith("-")) 0xffdc2626.toInt() else 0xff15803d.toInt()
            item.addView(
                label(amountPrefix + money(row[3].toDoubleOrNull() ?: 0.0), 15, amountColor)
            )
            root.addView(item, margin(0, 6, 0, 0))
        }

        val refresh = Button(this).apply {
            text = "Refresh dashboard"
            setOnClickListener { showHome() }
        }
        root.addView(refresh, margin(0, 16, 0, 0))
    }

    private fun addDialog(kind: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 4, 20, 0)
        }

        fun field(hintText: String, type: Int = InputType.TYPE_CLASS_TEXT): EditText {
            val edit = EditText(this)
            edit.hint = hintText
            edit.inputType = type
            box.addView(edit)
            return edit
        }

        val title = field(
            if (kind == "Given" || kind == "Received") "Reason / description"
            else "What was it for?"
        )
        val amount = field(
            "Amount (₹)",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val person = field("Person name (optional)")
        val category = field("Category (Food, Travel, Bills, Shopping...)")

        val mode = Spinner(this)
        mode.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("UPI", "Cash", "Bank", "Card", "Other")
        )
        box.addView(mode)

        val note = field("Notes (optional)")

        AlertDialog.Builder(this)
            .setTitle(kind)
            .setView(box)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val value = amount.text.toString().toDoubleOrNull()
                if (value == null || value <= 0) {
                    Toast.makeText(this, "Enter a valid amount", Toast.LENGTH_SHORT).show()
                } else {
                    val categoryValue = if (category.text.isBlank()) {
                        if (kind == "Given" || kind == "Received") "People" else "Other"
                    } else {
                        category.text.toString()
                    }

                    db.add(
                        title.text.toString().ifBlank { kind },
                        person.text.toString(),
                        categoryValue,
                        kind,
                        value,
                        mode.selectedItem.toString(),
                        note.text.toString()
                    )
                    showHome()
                }
            }
            .show()
    }

    private fun action(parent: LinearLayout, name: String, onClick: () -> Unit) {
        val button = Button(this).apply {
            text = name
            textSize = 12f
            setOnClickListener { onClick() }
        }
        parent.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun metric(name: String, value: String, color: Int) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(name, 11, muted))
            addView(label(value, 20, color))
        }

    private fun label(value: String, size: Int, color: Int) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            setPadding(0, 5, 0, 5)
        }

    private fun text(
        parent: LinearLayout,
        value: String,
        size: Int,
        color: Int,
        bold: Boolean,
        top: Int = 0
    ) {
        val view = label(value, size, color)
        if (bold) view.setTypeface(null, Typeface.BOLD)
        parent.addView(view, margin(0, top, 0, 0))
    }

    private fun margin(left: Int, top: Int, right: Int, bottom: Int) =
        LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(left, top, right, bottom)
        }

    private fun rounded(color: Int, radius: Float) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }

    private fun money(value: Double) =
        String.format(Locale("en", "IN"), "%,.2f", value)
}
