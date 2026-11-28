package com.ounben.amaradio.cast.fcast

data class FCastDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = FCastProtocol.DEFAULT_PORT,
    val isManual: Boolean = false
) {
    val endpoint: String get() = "$host:$port"
}
