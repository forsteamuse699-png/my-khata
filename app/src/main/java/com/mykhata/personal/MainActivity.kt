
package com.mykhata.personal

import android.app.AlertDialog
import android.os.Bundle
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Typeface
import android.widget.*
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import android.text.InputType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.Context
import android.content.SharedPreferences

class DB(ctx: Context) : SQLiteOpenHelper(ctx, "mykhata.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE tx(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, person TEXT, category TEXT, kind TEXT, amount REAL, mode TEXT, note TEXT, day TEXT)""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun add(title:String, person:String, category:String, kind:String, amount:Double, mode:String, note:String) {
        val v=ContentValues().apply {
            put("title",title)
            put("person",person)
            put("category",category)
            put("kind",kind)
            put("amount",amount)
            put("mode",mode)
            put("note",note)
            put("day",SimpleDateFormat("yyyy-MM-dd",Locale.getDefault()).format(Date()))
        }
        writableDatabase.insert("tx",null,v)
    }

    fun totals(): Triple<Double,Double,Double> {
        val c=readableDatabase.rawQuery("SELECT kind, SUM(amount) FROM tx GROUP BY kind",null)
        var income=0.0
        var expense=0.0
        while(c.moveToNext()) {
            if(c.getString(0)=="Income" || c.getString(0)=="Received")
                income+=c.getDouble(1)
            else expense+=c.getDouble(1)
        }
        c.close()
        return Triple(income,expense,income-expense)
    }

    fun rows(): List<Array<String>> {
        val out=mutableListOf<Array<String>>()
        val c=readableDatabase.rawQuery("SELECT title,person,kind,amount,mode,day FROM tx ORDER BY id DESC LIMIT 100",null)
        while(c.moveToNext()) {
            out.add(arrayOf(c.getString(0),c.getString(1) ?: "",c.getString(2),c.getDouble(3).toString(),c.getString(4),c.getString(5)))
        }
        c.close()
        return out
    }
}

class MainActivity : FragmentActivity() {

    private lateinit var db: DB
    private lateinit var root: LinearLayout
    private lateinit var prefs: SharedPreferences

    private val ink=0xff172033.toInt()
    private val muted=0xff718096.toInt()
    private val blue=0xff2563eb.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db=DB(this)
        prefs=getSharedPreferences("security",MODE_PRIVATE)

        if(prefs.getString("pin",null)==null) setupPin()
        else unlock()
    }

    private fun setupPin() {
        val e=EditText(this)
        e.hint="Create 4-digit PIN"
        e.inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD

        AlertDialog.Builder(this)
            .setTitle("Set up My Khata")
            .setMessage("Create a PIN. You can use it whenever you open the app.")
            .setView(e)
            .setCancelable(false)
            .setPositiveButton("Save") { _,_->
                val p=e.text.toString()
                if(p.length>=4) {
                    prefs.edit().putString("pin",p).apply()
                    showHome()
                } else {
                    Toast.makeText(this,"PIN must be at least 4 digits",Toast.LENGTH_LONG).show()
                    setupPin()
                }
            }.show()
    }

    private fun unlock() {
        val e=EditText(this)
        e.hint="Enter PIN"
        e.inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD

        val dialog=AlertDialog.Builder(this)
            .setTitle("My Khata is locked")
            .setView(e)
            .setCancelable(false)
            .setPositiveButton("Unlock") { _,_->
                if(e.text.toString()==prefs.getString("pin",""))
                    showHome()
                else {
                    Toast.makeText(this,"Incorrect PIN",Toast.LENGTH_SHORT).show()
                    unlock()
                }
            }
            .setNegativeButton("Exit") { _,_-> finish() }

        if(BiometricManager.from(this).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS) {
            dialog.setNeutralButton("Fingerprint",null)
        }

        val shown=dialog.show()
        shown.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            biometricUnlock()
        }
    }

    private fun biometricUnlock() {
        val executor=ContextCompat.getMainExecutor(this)

        val prompt=BiometricPrompt(
            this,
            executor,
            object:BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result:BiometricPrompt.AuthenticationResult
                ) {
                    runOnUiThread { showHome() }
                }

                override fun onAuthenticationError(
                    errorCode:Int,
                    errString:CharSequence
                ) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity,errString,Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        val info=BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock My Khata")
            .setSubtitle("Use your fingerprint or device biometric")
            .setNegativeButtonText("Use PIN")
            .build()

        prompt.authenticate(info)
    }

    private fun showHome() {
        root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(22,24,22,18)
            setBackgroundColor(0xfff5f7fb.toInt())
        }

        val scroll=ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        text(root,"MY KHATA",24,ink,true)
        text(root,"Personal expense manager",14,muted,false)

        val t=db.totals()

        val card=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(20,18,20,18)
            setBackgroundColor(0xffffffff.toInt())
        }

        card.background=rounded(0xffffffff.toInt(),22f)
        card.addView(label("CURRENT NET FLOW",12,muted))
        card.addView(label("₹${money(t.third)}",30,ink))

        val line=LinearLayout(this)
        line.orientation=LinearLayout.HORIZONTAL

        line.addView(metric("INCOME","₹${money(t.first)}",0xff15803d.toInt()),LinearLayout.LayoutParams(0,-2,1f))
        line.addView(metric("EXPENSE","₹${money(t.second)}",0xffdc2626.toInt()),LinearLayout.LayoutParams(0,-2,1f))

        card.addView(line)
        root.addView(card,margin(0,18,0,14))

        val actions=LinearLayout(this)
        actions.orientation=LinearLayout.HORIZONTAL

        action(actions,"+ Expense") { addDialog("Expense") }
        action(actions,"+ Income") { addDialog("Income") }
        root.addView(actions)

        val actions2=LinearLayout(this)
        actions2.orientation=LinearLayout.HORIZONTAL

        action(actions2,"Give money") { addDialog("Given") }
        action(actions2,"Receive back") { addDialog("Received") }
        root.addView(actions2)

        text(root,"RECENT TRANSACTIONS",17,ink,true,22)

        db.rows().forEach { r ->
            val item=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(14,12,14,12)
                background=rounded(-1,14f)
            }

            item.addView(label(r[0],16,ink))
            item.addView(label("${r[1].ifBlank { r[2] }}  •  ${r[5]}  •  ${r[4]}",12,muted))

            val amt=if(r[2]=="Expense"||r[2]=="Given") "-₹" else "+₹"

            item.addView(label(
                amt+money(r[3].toDoubleOrNull()?:0.0),
                15,
                if(amt.startsWith("-")) 0xffdc2626.toInt() else 0xff15803d.toInt()
            ))

            root.addView(item,margin(0,6,0,0))
        }

        val foot=Button(this).apply {
            text="Refresh dashboard"
            setOnClickListener { showHome() }
        }
        root.addView(foot,margin(0,16,0,0))
    }

    private fun addDialog(kind:String) {
        val box=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(20,4,20,0)
        }

        fun field(h:String,type:Int=InputType.TYPE_CLASS_TEXT):EditText {
            val e=EditText(this)
            e.hint=h
            e.inputType=type
            box.addView(e)
            return e
        }

        val title=field(if(kind=="Given"||kind=="Received") "Reason / description" else "What was it for?")
        val amount=field("Amount (₹)",InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val person=field("Person name (optional)")
        val cat=field("Category (Food, Travel, Bills, Shopping...)")

        val mode=Spinner(this)
        mode.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("UPI","Cash","Bank","Card","Other"))
        box.addView(mode)

        val note=field("Notes (optional)")

        AlertDialog.Builder(this)
            .setTitle(kind)
            .setView(box)
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Save") { _,_->
                val a=amount.text.toString().toDoubleOrNull()

                if(a==null || a<=0) {
                    Toast.makeText(this,"Enter a valid amount",Toast.LENGTH_SHORT).show()
                } else {
                    val category=if(cat.text.isBlank())
                        if(kind=="Given"||kind=="Received") "People" else "Other"
                    else cat.text.toString()

                    db.add(
                        title.text.toString().ifBlank { kind },
                        person.text.toString(),
                        category,
                        kind,
                        a,
                        mode.selectedItem.toString(),
                        note.text.toString()
                    )
                    showHome()
                }
            }.show()
    }

    private fun action(parent:LinearLayout,name:String,fn:()->Unit) {
        val b=Button(this).apply {
            text=name
            textSize=12f
            setOnClickListener { fn() }
        }
        parent.addView(b,LinearLayout.LayoutParams(0,-2,1f))
    }

    private fun metric(name:String,value:String,color:Int)=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL
        addView(label(name,11,muted))
        addView(label(value,20,color))
    }

    private fun label(s:String,size:Int,color:Int)=TextView(this).apply {
        text=s
        textSize=size.toFloat()
        setTextColor(color)
        setPadding(0,5,0,5)
    }

    private fun text(parent:LinearLayout,s:String,size:Int,color:Int,bold:Boolean,top:Int=0) {
        val v=label(s,size,color)
        if(bold) v.setTypeface(null,Typeface.BOLD)
        parent.addView(v,margin(0,top,0,0))
    }

    private fun margin(l:Int,t:Int,r:Int,b:Int)=
        LinearLayout.LayoutParams(-1,-2).apply {
            setMargins(l,t,r,b)
        }

    private fun rounded(color:Int,r:Float)=
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius=r
        }

    private fun money(v:Double)=
        String.format(Locale("en","IN"),"%,.2f",v)
}
