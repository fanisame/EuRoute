package com.courier.delivery.model

enum class OrderType {
    DELIVERY, PICKUP
}

data class Order(
    val id: String = java.util.UUID.randomUUID().toString(),
    val customerName: String,
    val phone: String,
    val postalCode: String,
    val address: String,
    val area: String,
    val type: OrderType,
    val latitude: Double? = null,
    val longitude: Double? = null,
    var distanceToNext: Float = 0f // meters to next order (or from current if first)
)
