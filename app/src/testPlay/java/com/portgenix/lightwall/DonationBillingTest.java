package com.portgenix.lightwall;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.android.billingclient.api.Purchase;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class DonationBillingTest {
    @Test
    public void onlyKnownDonationProductsCanBeConsumed() {
        assertTrue(DonationBilling.isDonationPurchase(Collections.singletonList("donate_small")));
        assertTrue(DonationBilling.isDonationPurchase(Arrays.asList("donate_large", "donate_xlarge")));
        assertFalse(DonationBilling.isDonationPurchase(Collections.emptyList()));
        assertFalse(DonationBilling.isDonationPurchase(Collections.singletonList("other_product")));
        assertFalse(DonationBilling.isDonationPurchase(Arrays.asList("donate_small", "other_product")));
    }

    @Test
    public void pendingAndUnspecifiedPurchasesAreNeverConsumed() {
        assertTrue(DonationBilling.isCompletedDonation(
                Collections.singletonList("donate_small"), Purchase.PurchaseState.PURCHASED));
        assertFalse(DonationBilling.isCompletedDonation(
                Collections.singletonList("donate_small"), Purchase.PurchaseState.PENDING));
        assertFalse(DonationBilling.isCompletedDonation(
                Collections.singletonList("donate_small"), Purchase.PurchaseState.UNSPECIFIED_STATE));
        assertFalse(DonationBilling.isCompletedDonation(
                Collections.singletonList("other_product"), Purchase.PurchaseState.PURCHASED));
    }
}
