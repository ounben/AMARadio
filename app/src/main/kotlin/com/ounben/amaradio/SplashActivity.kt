package com.ounben.amaradio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.ui.AMARadioTheme
import com.ounben.amaradio.ui.AmaradioAmber
import com.ounben.amaradio.utils.LocaleUtils
import com.ounben.amaradio.utils.UiScaler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SplashActivity : ComponentActivity() {
    companion object {
        private const val TAG = "SplashActivity"
    }

    override fun attachBaseContext(newBase: Context) {
        val wrapped = try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(newBase)
            val lang = sharedPref.getString("settings_language", "system") ?: "system"
            val localeContext = LocaleUtils.wrapContext(newBase, lang)
            UiScaler.wrapContext(localeContext)
        } catch (t: Throwable) {
            Log.w(TAG, "attachBaseContext wrapping failed, using base context", t)
            newBase
        }
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            enableEdgeToEdge()
        } catch (t: Throwable) {
            Log.w(TAG, "enableEdgeToEdge failed", t)
        }

        // Asynchronous DB Unpacking & Initialization on Dispatchers.IO
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // Pre-warm and unpack Asset SQLite databases off the Main Thread
                    try {
                        val catalogDb = AMARadioDatabase.getDatabase(applicationContext)
                        catalogDb.stationDao().getStationCount()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Catalog database pre-warm on Dispatchers.IO failed", t)
                    }

                    try {
                        val userDb = AMARadioUserDatabase.getDatabase(applicationContext)
                        userDb.favoriteDao().getAllFavorites()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "User database pre-warm on Dispatchers.IO failed", t)
                    }
                }

                // Navigate to ActivityMain once I/O is finished
                val intent = Intent(this@SplashActivity, ActivityMain::class.java)
                try {
                    getIntent()?.extras?.let { intent.putExtras(it) }
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to copy launch intent extras", t)
                }
                try {
                    startActivity(intent)
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to start ActivityMain from SplashActivity", t)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "SplashActivity launch coroutine failed", t)
            } finally {
                if (!isFinishing) {
                    finish()
                }
            }
        }

        setContent {
            AMARadioTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            painter = painterResource(R.drawable.ic_cat_face),
                            contentDescription = null,
                            modifier = Modifier
                                .size(120.dp)
                                .clip(RoundedCornerShape(24.dp))
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "AMARadio",
                            color = AmaradioAmber,
                            style = MaterialTheme.typography.headlineLarge
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "v${stringResource(R.string.version_name)}",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}
