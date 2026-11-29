package com.tucambio.app

import android.net.Uri
import com.tucambio.app.domain.model.NotificationEntry
import com.tucambio.app.notify.SystemNotifier
import com.tucambio.app.ui.DeepLinks
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** G-AUX-05: el deep link `tucambio://operation/{id}` resuelve al detalle. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeepLinkTest {

    private fun entry(entityType: String?, entityId: String?) = NotificationEntry(
        id = "n1", title = "t", body = "b",
        entityType = entityType, entityId = entityId,
        createdAt = 1L, read = false,
    )

    @Test
    fun `operation deep link resuelve el id`() {
        assertEquals("op-123", DeepLinks.operationId(Uri.parse("tucambio://operation/op-123")))
    }

    @Test
    fun `uris ajenos o malformados no resuelven`() {
        assertNull(DeepLinks.operationId(null))
        assertNull(DeepLinks.operationId(Uri.parse("https://example.com/operation/x")))
        assertNull(DeepLinks.operationId(Uri.parse("tucambio://other/x")))
        assertNull(DeepLinks.operationId(Uri.parse("tucambio://operation/")))
    }

    @Test
    fun `notificacion de operacion genera deep link al detalle`() {
        val uri = SystemNotifier.deepLinkFor(entry("Operation", "op-9"))
        assertEquals("tucambio", uri?.scheme)
        assertEquals("operation", uri?.host)
        assertEquals("op-9", uri?.lastPathSegment)
    }

    @Test
    fun `notificacion sin operacion no genera deep link`() {
        assertNull(SystemNotifier.deepLinkFor(entry("Movement", "m-1")))
        assertNull(SystemNotifier.deepLinkFor(entry("Operation", null)))
        assertNull(SystemNotifier.deepLinkFor(entry(null, "op-1")))
    }
}
