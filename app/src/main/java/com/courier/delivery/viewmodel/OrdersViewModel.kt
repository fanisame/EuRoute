package com.courier.delivery.viewmodel

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.ViewModel
import com.courier.delivery.model.Order
import com.courier.delivery.util.LocationHelper
import com.courier.delivery.util.Optimizer
import com.courier.delivery.util.PersistenceHelper

class OrdersViewModel : ViewModel() {
    val orders: SnapshotStateList<Order> = mutableStateListOf()

    fun load(context: Context) {
        orders.clear()
        val loaded = PersistenceHelper.loadOrders(context)
        val location = LocationHelper.getLastKnownLocation(context)
        val updated = Optimizer.updateDistances(loaded, location?.latitude, location?.longitude)
        orders.addAll(updated)
    }

    fun addOrder(order: Order, context: Context) {
        if (orders.size >= 200) return
        orders.add(order)
        saveAndUpdate(context)
    }

    fun removeOrder(order: Order, context: Context) {
        orders.remove(order)
        saveAndUpdate(context)
    }

    fun optimize(context: Context) {
        val location = LocationHelper.getLastKnownLocation(context)
        if (location != null) {
            val optimized = Optimizer.optimize(orders.toList(), location.latitude, location.longitude)
            orders.clear()
            orders.addAll(optimized)
            saveAndUpdate(context)
        }
    }

    private fun saveAndUpdate(context: Context) {
        PersistenceHelper.saveOrders(context, orders)
        val location = LocationHelper.getLastKnownLocation(context)
        val updated = Optimizer.updateDistances(orders.toList(), location?.latitude, location?.longitude)
        orders.clear()
        orders.addAll(updated)
    }
}
