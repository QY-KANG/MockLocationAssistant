package com.example.mockloc.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.mockloc.core.LatLng
import com.example.mockloc.data.FavoritePoint
import com.example.mockloc.data.HistoryPoint
import com.example.mockloc.data.PreferencesRepository

/** MVVM 的 ViewModel：Activity 只管界面，数据读写交给它 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = PreferencesRepository(app)

    private val _favorites = MutableLiveData<List<FavoritePoint>>(repo.getFavorites())
    val favorites: LiveData<List<FavoritePoint>> = _favorites

    private val _history = MutableLiveData<List<HistoryPoint>>(repo.getHistory())
    val history: LiveData<List<HistoryPoint>> = _history

    private val _current = MutableLiveData<LatLng>(LatLng(repo.lastLat, repo.lastLng))
    val current: LiveData<LatLng> = _current

    fun refreshFavorites() { _favorites.value = repo.getFavorites() }
    fun refreshHistory() { _history.value = repo.getHistory() }

    fun setCurrent(lat: Double, lng: Double) {
        repo.saveLastLocation(lat, lng)
        _current.value = LatLng(lat, lng)
    }

    fun addFavorite(name: String, lat: Double, lng: Double) {
        repo.addFavorite(name, lat, lng); refreshFavorites()
    }
    fun removeFavorite(id: Long) { repo.removeFavorite(id); refreshFavorites() }
    fun renameFavorite(id: Long, name: String) { repo.renameFavorite(id, name); refreshFavorites() }
    fun updateFavoriteParams(id: Long, driftRadius: Float?, intervalMs: Long?) {
        repo.updateFavoriteParams(id, driftRadius, intervalMs); refreshFavorites()
    }

    fun addHistory(name: String, lat: Double, lng: Double) {
        repo.addHistory(name, lat, lng); refreshHistory()
    }
    fun clearHistory() { repo.clearHistory(); refreshHistory() }
}
