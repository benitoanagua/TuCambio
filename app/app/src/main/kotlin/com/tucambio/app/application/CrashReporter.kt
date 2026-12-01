package com.tucambio.app.application

import com.tucambio.app.log.LocalErrorLog

/**
 * Puerto de reporte de errores (ADR-041): sin dependencia propietaria.
 * La implementación por defecto es el registro local rotativo
 * ([LocalErrorLog]); un crash reporter remoto puede sustituirla sin
 * tocar los casos de uso.
 */
interface CrashReporter {
    fun record(throwable: Throwable, tag: String? = null)
    fun recent(maxLines: Int = 200): String
}

/** Adaptador sobre el registro local rotativo existente (G-AUX-04). */
class LocalCrashReporter(private val errorLog: LocalErrorLog) : CrashReporter {
    override fun record(throwable: Throwable, tag: String?) = errorLog.record(throwable, tag)
    override fun recent(maxLines: Int): String = errorLog.recent(maxLines)
}
