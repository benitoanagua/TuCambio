package com.tucambio.app

import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.di.AppContainer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La variante release debe iniciar vacía: nunca debe cargar datos ficticios. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReleaseSeedTest {

    @Test
    fun `release no ejecuta seed de datos ficticios`() = runBlocking {
        // El test source set se ejecuta en debug y release. Esta garantía
        // solo aplica a release; debug debe cargar los datos demo.
        assumeFalse("Esta prueba valida exclusivamente la variante release", BuildConfig.DEBUG)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val container = AppContainer(context)
        try {
            container.seed()
            assertTrue(container.catalogRepository.currencies().isEmpty())
            assertTrue(container.catalogRepository.pairs().isEmpty())
        } finally {
            container.database.close()
        }
    }
}
