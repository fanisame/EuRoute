package com.courier.delivery.model

enum class Lang(val code: String) {
    EL("el"),
    EN("en");

    companion object {
        fun fromCode(code: String?): Lang = values().firstOrNull { it.code == code } ?: EL
    }
}
