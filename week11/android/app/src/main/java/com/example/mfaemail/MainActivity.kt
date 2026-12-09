package com.example.mfaemail

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.mfaemail.ui.AuthScreen
import com.example.mfaemail.ui.theme.MFAEmailTheme
import com.example.mfaemail.viewmodel.AuthViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val authViewModel = ViewModelProvider(this)[AuthViewModel::class.java]

        setContent {
            MFAEmailTheme {
                AuthScreen(viewModel = authViewModel)
            }
        }
    }
}