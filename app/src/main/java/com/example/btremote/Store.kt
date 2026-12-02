package com.example.btremote

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf

/** 底层 SPP 连接参数。小车专用界面不再允许用户修改协议内容。 */
class Cfg(ctx: Context) {
    private val p = ctx.getSharedPreferences("car_controller_cfg", Context.MODE_PRIVATE)
    private val m = mutableStateMapOf<String, String>()

    init {
        p.all.forEach { (k, v) -> if (v is String) m[k] = v }
    }

    fun s(k: String, d: String = "") = m[k] ?: d
    fun i(k: String, d: Int) = m[k]?.toIntOrNull() ?: d
    fun b(k: String, d: Boolean) = m[k]?.let { it == "1" } ?: d
    fun set(k: String, v: String) {
        m[k] = v
        p.edit().putString(k, v).apply()
    }

    fun set(k: String, v: Boolean) = set(k, if (v) "1" else "0")
}
