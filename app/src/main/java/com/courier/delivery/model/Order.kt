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
    /** Delivery info: floor, bell, position in the truck, etc. (nullable: old saved orders have no such field) */
    val info: String? = null,
    /** "ambiguous" when several different places matched the address and the location should be checked. */
    val geoNote: String? = null,
    /** Delivery time window as "HH:mm": not before / not after. */
    val timeFrom: String? = null,
    val timeTo: String? = null,
    var distanceToNext: Float = 0f, // meters to next order (or from current if first)
    /** Photo of the parcel (private app storage) so that it can be found again in the van. */
    val photoPath: String? = null
)
