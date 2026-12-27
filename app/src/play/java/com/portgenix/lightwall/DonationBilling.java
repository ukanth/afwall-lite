package com.portgenix.lightwall;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ProcessLifecycleOwner;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ConsumeParams;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class DonationBilling implements DefaultLifecycleObserver {
    private static final String TAG = "DonationBilling";
    static final List<String> PRODUCT_IDS = Collections.unmodifiableList(Arrays.asList(
            "donate_small", "donate_medium", "donate_large", "donate_xlarge"));

    interface Listener {
        void onProducts(List<ProductDetails> products);
        void onError();
    }

    private final Context context;
    private final BillingClient client;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<String> consuming = new HashSet<>();
    private final Set<String> consumed = new HashSet<>();
    private boolean connecting;
    private Listener listener;

    DonationBilling(Context context) {
        this.context = context.getApplicationContext();
        client = BillingClient.newBuilder(this.context)
                .setListener((result, purchases) -> main.post(() -> handleUpdate(result, purchases)))
                .enablePendingPurchases(PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build();
        ProcessLifecycleOwner.get().getLifecycle().addObserver(this);
    }

    @Override
    public void onStart(@NonNull LifecycleOwner owner) {
        connect();
    }

    void setListener(Listener listener) {
        this.listener = listener;
        connect();
    }

    void clearListener(Listener listener) {
        if (this.listener == listener) this.listener = null;
    }

    void refresh() {
        connect();
    }

    private void connect() {
        if (client.isReady()) {
            queryPurchases();
            if (listener != null) queryProducts();
            return;
        }
        if (connecting) return;
        connecting = true;
        client.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult result) {
                main.post(() -> {
                    connecting = false;
                    if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                        queryPurchases();
                        if (listener != null) queryProducts();
                    } else {
                        reportError("Billing setup", result);
                    }
                });
            }

            @Override
            public void onBillingServiceDisconnected() {
                Log.w(TAG, "Google Play billing service disconnected");
            }
        });
    }

    private void queryProducts() {
        List<QueryProductDetailsParams.Product> requested = new ArrayList<>();
        for (String id : PRODUCT_IDS) {
            requested.add(QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(id).setProductType(BillingClient.ProductType.INAPP).build());
        }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder()
                .setProductList(requested).build(), (result, details) -> main.post(() -> {
            if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                reportError("Query donation products", result);
                return;
            }
            if (!details.getUnfetchedProductList().isEmpty()) {
                Log.w(TAG, "Some donation products are unavailable: "
                        + details.getUnfetchedProductList().size());
            }
            if (listener != null) listener.onProducts(details.getProductDetailsList());
        }));
    }

    private void queryPurchases() {
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP).build(),
                (result, purchases) -> main.post(() -> {
                    if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                        reportError("Query purchases", result);
                        return;
                    }
                    for (Purchase purchase : purchases) processPurchase(purchase, false);
                }));
    }

    void purchase(Activity activity, ProductDetails product,
                  ProductDetails.OneTimePurchaseOfferDetails offer) {
        BillingFlowParams.ProductDetailsParams.Builder builder =
                BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product);
        if (offer.getOfferToken() != null && !offer.getOfferToken().isEmpty()) {
            builder.setOfferToken(offer.getOfferToken());
        }
        BillingFlowParams.ProductDetailsParams params = builder.build();
        BillingResult result = client.launchBillingFlow(activity, BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(params)).build());
        if (result.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            queryPurchases();
            Toast.makeText(context, R.string.donate_processing_retry, Toast.LENGTH_LONG).show();
        } else if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            reportError("Launch donation", result);
        }
    }

    private void handleUpdate(BillingResult result, List<Purchase> purchases) {
        if (result.getResponseCode() == BillingClient.BillingResponseCode.USER_CANCELED) return;
        if (result.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            queryPurchases();
            Toast.makeText(context, R.string.donate_processing_retry, Toast.LENGTH_LONG).show();
            return;
        }
        if (result.getResponseCode() != BillingClient.BillingResponseCode.OK || purchases == null) {
            reportError("Donation update", result);
            if (listener == null) {
                Toast.makeText(context, R.string.donate_unavailable, Toast.LENGTH_LONG).show();
            }
            return;
        }
        for (Purchase purchase : purchases) processPurchase(purchase, true);
    }

    private void processPurchase(Purchase purchase, boolean notifyPending) {
        if (!isDonationPurchase(purchase.getProducts())) {
            Log.w(TAG, "Ignoring purchase containing unrecognized products");
            return;
        }
        if (purchase.getPurchaseState() == Purchase.PurchaseState.PENDING) {
            if (notifyPending) {
                Toast.makeText(context, R.string.donate_pending, Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (!isCompletedDonation(purchase.getProducts(), purchase.getPurchaseState())) return;
        String token = purchase.getPurchaseToken();
        if (consumed.contains(token) || !consuming.add(token)) return;
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build(),
                (result, consumedToken) -> main.post(() -> {
                    consuming.remove(token);
                    if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                        consumed.add(token);
                        Toast.makeText(context, R.string.donate_thanks, Toast.LENGTH_LONG).show();
                    } else {
                        Log.w(TAG, "Could not process donation: " + result.getResponseCode()
                                + " " + result.getDebugMessage());
                        Toast.makeText(context, R.string.donate_processing_retry,
                                Toast.LENGTH_LONG).show();
                    }
                }));
    }

    static boolean isDonationPurchase(List<String> products) {
        return !products.isEmpty() && PRODUCT_IDS.containsAll(products);
    }

    static boolean isCompletedDonation(List<String> products, int state) {
        return isDonationPurchase(products) && state == Purchase.PurchaseState.PURCHASED;
    }

    private void reportError(String operation, BillingResult result) {
        Log.w(TAG, operation + ": " + result.getResponseCode() + " " + result.getDebugMessage());
        if (listener != null) listener.onError();
    }
}
