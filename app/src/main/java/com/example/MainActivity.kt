package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.ui.MainViewModel
import com.example.ui.SecureLinkApp
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Instantiate our SecureLink ViewModel
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]
        
        enableEdgeToEdge()
        
        setContent {
            MyApplicationTheme {
                SecureLinkApp(viewModel = viewModel)
            }
        }
    }
}
