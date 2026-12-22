/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.Purchase
import org.junit.Assert.*
import org.junit.Test

class TipCheckoutTest {
    private val results = mutableListOf<TipResult>()
    private val tokens = mutableListOf<String>()
    private var paidSignals = 0
    private lateinit var finish: (Boolean) -> Unit
    private val checkout = TipCheckout({ token, callback ->
        assertTrue("Remember payment before consuming the tip", paidSignals > 0)
        tokens += token
        finish = callback
    }, { paidSignals++ }, results::add)

    private fun purchase(id: String = "tip_small", pending: Boolean = false, token: String = "receipt") =
        Purchase("""{"productId":"$id","purchaseState":${if (pending) 4 else 0},"purchaseToken":"$token"}""", "")

    @Test fun onlyOneCheckoutAtATimeAndCancellationIsQuiet() {
        checkout.start("tip_small") { BillingResponseCode.OK }
        checkout.start("tip_medium") { fail("Already in checkout"); BillingResponseCode.OK }
        assertEquals("tip_small", checkout.selection.value)
        checkout.update(BillingResponseCode.USER_CANCELED, emptyList())
        assertNull(checkout.selection.value)
        assertTrue(results.isEmpty())
        checkout.start("tip_large") { BillingResponseCode.BILLING_UNAVAILABLE }
        assertEquals(listOf(TipResult.FAILED), results)
        assertNull(checkout.selection.value)
        assertEquals(0, paidSignals)
    }

    @Test fun resumeAndCheckoutShareOneConsumptionAndThankOnlyAfterSuccess() {
        checkout.start("tip_small") { BillingResponseCode.OK }
        val paid = purchase()
        checkout.process(paid)
        checkout.update(BillingResponseCode.OK, listOf(paid))
        assertEquals(listOf("receipt"), tokens)
        assertEquals(1, paidSignals)
        assertTrue(results.isEmpty())
        finish(true)
        assertEquals(listOf(TipResult.PAID), results)
        assertNull(checkout.selection.value)
    }

    @Test fun pendingWaitsUntilPaidAndRecoveryDoesNotInterruptAnotherPage() {
        checkout.start("tip_small") { BillingResponseCode.OK }
        checkout.update(BillingResponseCode.OK, listOf(purchase(pending = true)))
        assertEquals(listOf(TipResult.PENDING), results)
        assertTrue(tokens.isEmpty())
        assertEquals(0, paidSignals)
        checkout.process(purchase())
        assertEquals(1, paidSignals)
        assertEquals(listOf("receipt"), tokens)
        finish(true)
        assertEquals(listOf(TipResult.PENDING), results)
    }

    @Test fun unsuccessfulConsumptionCanBeRecovered() {
        checkout.start("tip_small") { BillingResponseCode.OK }
        checkout.update(BillingResponseCode.OK, listOf(purchase()))
        finish(false)
        assertEquals(1, paidSignals)
        assertEquals(listOf(TipResult.UNCONFIRMED), results)
        checkout.process(purchase())
        assertEquals(listOf("receipt", "receipt"), tokens)
        finish(true)
        assertEquals(listOf(TipResult.UNCONFIRMED), results)
    }

    @Test fun unrelatedAndInvalidPurchasesAreNeverConsumed() {
        checkout.process(purchase("other_item"))
        checkout.process(purchase(token = ""))
        assertEquals(0, paidSignals)
        assertTrue(tokens.isEmpty())
        assertTrue(results.isEmpty())
    }
}
