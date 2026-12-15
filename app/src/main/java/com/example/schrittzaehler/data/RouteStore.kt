package com.example.schrittzaehler.data

import android.content.Context
import com.example.schrittzaehler.trip.RouteCodec
import com.example.schrittzaehler.trip.StoredRoute
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Speichert vollständige Routen als gzip-Dateien. Room-Zeilen sind dafür zu klein (2-MB-Fenster). */
class RouteStore(context: Context) {
    private val dir = File(context.applicationContext.filesDir, "routes").also { it.mkdirs() }

    /** Schreibt zuerst in eine temporäre Datei und benennt dann um: nie eine halbe Route. */
    fun save(name: String, route: StoredRoute) {
        val tmp = File(dir, "$name.tmp")
        GZIPOutputStream(tmp.outputStream().buffered()).use { it.write(RouteCodec.encode(route).toByteArray(Charsets.UTF_8)) }
        val target = File(dir, name)
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw java.io.IOException("Route konnte nicht gespeichert werden")
        }
    }

    fun load(name: String): StoredRoute =
        GZIPInputStream(File(dir, name).inputStream().buffered()).use {
            RouteCodec.decode(String(it.readBytes(), Charsets.UTF_8))
        }

    fun delete(name: String) { File(dir, name).delete() }
}
