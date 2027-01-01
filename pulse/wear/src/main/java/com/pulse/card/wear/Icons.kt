package com.pulse.card.wear

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.util.concurrent.ConcurrentHashMap

/** App icons the phone saved on the watch ahead of time (/pulse/icon/<package>); the Data Layer keeps them, [Store.refresh] reloads them. */
object Icons {
    private val mem = ConcurrentHashMap<String, Bitmap>()
    fun put(pkg: String, png: ByteArray) { BitmapFactory.decodeByteArray(png, 0, png.size)?.let { mem[pkg] = it } }
    fun get(pkg: String): Bitmap? = mem[pkg]
    fun count() = mem.size
}
