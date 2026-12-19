package tz.co.ravu.rider

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RiderViewModel : ViewModel() {
    private val repository = HealthRepository(EndpointPolicy.baseUrl(BuildConfig.FLAVOR, BuildConfig.API_BASE_URL))
    private val _connection = MutableStateFlow(ConnectionStatus.Checking)
    val connection = _connection.asStateFlow()
    init { refresh() }
    fun refresh() {
        viewModelScope.launch {
            _connection.value = ConnectionStatus.Checking
            _connection.value = repository.check()
        }
    }
}

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val model: RiderViewModel = viewModel()
            RiderApp(model.connection.collectAsStateWithLifecycle().value, model::refresh)
        }
    }
}
