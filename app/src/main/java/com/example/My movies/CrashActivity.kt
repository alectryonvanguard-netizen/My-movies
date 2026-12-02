package com.mymovie.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity

/** Shown instead of the Android "app has a bug" box: displays the exact error so it can be copied and sent for a fix. */
class CrashActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent.getStringExtra("trace").orEmpty()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK); setPadding(32, 96, 32, 32) }
        root.addView(TextView(this).apply {
            text = "My Movie stopped unexpectedly"; setTextColor(Color.WHITE); textSize = 20f
        })
        root.addView(TextView(this).apply {
            text = "Tap Copy error and send it to get a fix."; setTextColor(0xFFA3A3B5.toInt()); setPadding(0, 12, 0, 12)
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply {
            text = "Copy error"
            setOnClickListener {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("My Movie crash", trace))
                Toast.makeText(this@CrashActivity, "Copied", Toast.LENGTH_SHORT).show()
            }
        })
        row.addView(Button(this).apply { text = "Close"; setOnClickListener { finishAffinity() } })
        root.addView(row)
        val scroll = ScrollView(this)
        scroll.addView(TextView(this).apply { text = trace; setTextColor(0xFFE5E7EB.toInt()); textSize = 11f; setTextIsSelectable(true) })
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }
}
