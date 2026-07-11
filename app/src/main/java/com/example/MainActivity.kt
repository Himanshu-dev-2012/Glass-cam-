package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import com.example.data.GcamDatabase
import com.example.data.GcamRepository
import com.example.ui.CameraScreen
import com.example.ui.CameraViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    
    // Initialize Database, Repository, and ViewModel
    val database = GcamDatabase.getDatabase(applicationContext)
    val repository = GcamRepository(database)
    val viewModel = ViewModelProvider(
      this, 
      CameraViewModel.Factory(repository)
    )[CameraViewModel::class.java]

    setContent {
      MyApplicationTheme {
        Surface(
          modifier = Modifier.fillMaxSize(),
          color = androidx.compose.ui.graphics.Color(0xFF090A0F)
        ) {
          CameraScreen(viewModel = viewModel)
        }
      }
    }
  }
}

