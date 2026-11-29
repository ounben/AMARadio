package com.ounben.amaradio.ui

import android.app.Application
import android.content.SharedPreferences
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.CountryCodeDictionary
import com.ounben.amaradio.Utils
import com.ounben.amaradio.data.DataCategory
import com.ounben.amaradio.station.SearchStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CategoriesViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "CategoriesViewModel"
    }

    data class CategoriesUiState(
        val categories: List<DataCategory> = emptyList(),
        val isLoading: Boolean = false,
        val error: String? = null,
        val isGrid: Boolean = false
    )

    private val _uiState = MutableStateFlow(CategoriesUiState())
    val uiState: StateFlow<CategoriesUiState> = _uiState.asStateFlow()

    private val app = application as AMARadioApp
    private val sharedPref = PreferenceManager.getDefaultSharedPreferences(application)
    private var currentUrl: String? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "icons_only_favorites_style") {
            refreshGridMode()
        }
    }

    init {
        refreshGridMode()
        try {
            sharedPref.registerOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register SharedPreferences listener", t)
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            sharedPref.unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to unregister SharedPreferences listener", t)
        }
    }

    fun refreshGridMode() {
        val isGrid = try {
            sharedPref.getBoolean("icons_only_favorites_style", false)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read grid mode preference", t)
            false
        }
        _uiState.update { it.copy(isGrid = isGrid) }
    }

    fun loadCategories(url: String, searchStyle: SearchStyle, singleUseFilter: Boolean, forceUpdate: Boolean = false) {
        if (url.isBlank()) return
        if (currentUrl == url && !forceUpdate && _uiState.value.categories.isNotEmpty()) return
        currentUrl = url

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val showSingleUseTags = try {
                    sharedPref.getBoolean("single_use_tags", false)
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to read single_use_tags preference", t)
                    false
                }

                val result = withContext(Dispatchers.IO) {
                    Utils.downloadFeedRelative(app.httpClient, app, url, forceUpdate, null)
                }

                if (result != null) {
                    val data = withContext(Dispatchers.Default) {
                        val categories = DataCategory.DecodeJson(result).toList()
                        val countryDict = CountryCodeDictionary.instance

                        val filtered = categories.filter {
                            !singleUseFilter || showSingleUseTags || (it.UsedCount > 1)
                        }.onEach { cat ->
                            if (searchStyle == SearchStyle.ByCountryCodeExact) {
                                cat.Label = countryDict.getCountryByCode(cat.Name)
                            }
                        }

                        if (searchStyle == SearchStyle.ByCountryCodeExact) {
                            filtered.sorted()
                        } else {
                            filtered
                        }
                    }
                    _uiState.update { it.copy(categories = data, isLoading = false) }
                } else {
                    _uiState.update { it.copy(isLoading = false, error = "Failed to load categories") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load categories for url='$url'", t)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = t.localizedMessage ?: "Failed to load categories"
                    )
                }
            }
        }
    }
}
