package com.bindascam

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bindascam.ui.theme.BindasCamTheme
import com.bindascam.ui.theme.LeicaRed
import com.bindascam.ui.theme.SonyCyan

/**
 * AGC Camera-inspired failsafe CrashActivity running in an isolated `:crash` process.
 * Displays the exact diagnostic stack trace with Copy and Restart controls instead of silently closing.
 */
class CrashActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val trace = intent.getStringExtra(EXTRA_TRACE) ?: "Unknown error occurred."

        setContent {
            BindasCamTheme(darkProTheme = true) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF090A0D))
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Bindas Cam Recovery",
                        color = LeicaRed,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "An unexpected error was caught safely. Copy this log or restart Bindas Cam.",
                        color = Color(0xFF9CA3AF),
                        fontSize = 13.sp
                    )

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        color = Color(0xFF12151C),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = trace,
                            color = Color(0xFFE5E7EB),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("BindasCamCrash", trace))
                                Toast.makeText(this@CrashActivity, "Crash log copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Copy Log", color = SonyCyan)
                        }
                        Button(
                            onClick = {
                                val restart = Intent(this@CrashActivity, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                }
                                startActivity(restart)
                                finish()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = LeicaRed)
                        ) {
                            Text("Restart Camera", color = Color.White)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }

    companion object {
        const val EXTRA_TRACE = "extra_crash_trace"
    }
}
