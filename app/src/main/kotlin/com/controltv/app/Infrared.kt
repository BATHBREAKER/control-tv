package com.controltv.app

import android.content.Context
import android.content.pm.ApplicationInfo
import android.hardware.ConsumerIrManager
import android.util.Log
import com.controltv.core.IrBook
import com.controltv.core.Wave

/** El emisor infrarrojo del celular y los códigos que trae la app. */
class Infrared(private val context: Context) {
    private val emitter = context.getSystemService(ConsumerIrManager::class.java)?.takeIf { it.hasIrEmitter() }
    /** Solo en la versión de desarrollo: el emulador no tiene emisor y las señales se anotan en el registro. */
    private val pretend = emitter == null && context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    val present = emitter != null || pretend

    val book: IrBook by lazy { context.assets.open("ir-codes.bin").use(IrBook::read) }

    /** Vuelve cuando la señal terminó de salir: algunos celulares devuelven el control antes y se pisaría con la siguiente. */
    @Synchronized fun send(wave: Wave) {
        val start = System.nanoTime()
        if (pretend) Log.i("ControlTvIr", "${wave.hz} ${wave.times.take(40)}") else emitter!!.transmit(wave.hz, wave.times)
        val left = wave.lasts / 1000 - (System.nanoTime() - start) / 1_000_000
        if (left > 0) Thread.sleep(left)
    }
}
