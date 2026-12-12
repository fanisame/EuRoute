package com.courier.delivery.util

import com.courier.delivery.model.Order

/** Orders at the same address and ΤΚ are one stop with several packages. */
object Grouping {
    fun key(o: Order): String = AddressBook.norm(o.address) + "|" + o.postalCode.trim()

    /** Groups in order of first appearance. */
    fun groups(orders: List<Order>): List<List<Order>> {
        val map = LinkedHashMap<String, MutableList<Order>>()
        for (o in orders) map.getOrPut(key(o)) { mutableListOf() }.add(o)
        return map.values.toList()
    }

    /** Same list, but members of one group are next to each other. */
    fun regroup(orders: List<Order>): List<Order> = groups(orders).flatten()
}
