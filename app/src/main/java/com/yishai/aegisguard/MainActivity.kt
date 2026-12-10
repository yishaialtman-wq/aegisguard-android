package com.yishai.aegisguard

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException

class MainActivity : AppCompatActivity() {

    private val backendUrl = "https://aegisguard-backend-production-9d672aa7.up.railway.app"
    private val userEmail = "yishaialtman@gmail.com"
    private val client = OkHttpClient()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private lateinit var statusText: TextView
    private lateinit var codeInput: EditText

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            launchVpnService()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        codeInput = findViewById(R.id.codeInput)

        val requestUnlockBtn: Button = findViewById(R.id.requestUnlockBtn)
        val verifyCodeBtn: Button = findViewById(R.id.verifyCodeBtn)
        val enableFilterBtn: Button = findViewById(R.id.enableFilterBtn)

        requestUnlockBtn.setOnClickListener { requestUnlockTimer() }
        verifyCodeBtn.setOnClickListener { verifyUnlockCode() }
        enableFilterBtn.setOnClickListener { requestOrStartVpn() }

        refreshStatusLabel()
    }

    private fun refreshStatusLabel() {
        val prefs = getSharedPreferences("aegis_prefs", MODE_PRIVATE)
        val pauseUntil = prefs.getLong("pause_until_ms", 0L)
        val now = System.currentTimeMillis()
        statusText.text = if (now < pauseUntil) {
            "AegisGuard Status: Temporary 15-minute pause active"
        } else {
            "AegisGuard Status: Active protection (16h delay / 3d uninstall guard)"
        }
    }

    private fun requestOrStartVpn() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            launchVpnService()
        }
    }

    private fun launchVpnService() {
        val intent = Intent(this, FilterVpnService::class.java)
        startService(intent)
        refreshStatusLabel()
    }

    private fun requestUnlockTimer() {
        val bodyJson = JSONObject().put("userEmail", userEmail).toString()
        val request = Request.Builder()
            .url("$backendUrl/api/unlock/request")
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    statusText.text = "Request failed: ${e.message}"
                }
            }

            override fun onResponse(call: Call, response: Response) {
                runOnUiThread {
                    statusText.text = if (response.isSuccessful) {
                        "16-hour unlock timer started. Code will be emailed after 16 hours."
                    } else {
                        "Server error (${response.code}) requesting unlock."
                    }
                }
            }
        })
    }

    private fun verifyUnlockCode() {
        val code = codeInput.text.toString().trim()
        val bodyJson = JSONObject().put("code", code).toString()
        val request = Request.Builder()
            .url("$backendUrl/api/unlock/verify")
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    statusText.text = "Verify failed: ${e.message}"
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val raw = response.body?.string().orEmpty()
                runOnUiThread {
                    if (response.isSuccessful) {
                        val pauseEndsAt = JSONObject(raw).optLong(
                            "pauseEndsAt",
                            System.currentTimeMillis() + 15L * 60L * 1000L
                        )
                        getSharedPreferences("aegis_prefs", MODE_PRIVATE)
                            .edit()
                            .putLong("pause_until_ms", pauseEndsAt)
                            .apply()
                        statusText.text = "15-minute pause active until timer expires."
                    } else {
                        statusText.text = "Invalid or expired 16-character code."
                    }
                }
            }
        })
    }
}
