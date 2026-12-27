package com.portgenix.lightwall;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.android.billingclient.api.ProductDetails;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.util.List;

public class DonateActivity extends AppCompatActivity implements DonationBilling.Listener {
    private DonationBilling billing;
    private LinearLayout options;
    private TextView status;
    private View retry;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_donate);
        MaterialToolbar toolbar = findViewById(R.id.donate_toolbar);
        SystemBarInsets.apply(((ViewGroup) findViewById(android.R.id.content)).getChildAt(0), toolbar);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        options = findViewById(R.id.donate_options);
        status = findViewById(R.id.donate_status);
        retry = findViewById(R.id.donate_retry);
        billing = Donations.getBilling();
        retry.setOnClickListener(v -> {
            showLoading();
            billing.refresh();
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        showLoading();
        billing.setListener(this);
    }

    @Override
    protected void onStop() {
        billing.clearListener(this);
        super.onStop();
    }

    private void showLoading() {
        options.removeAllViews();
        status.setText(R.string.donate_loading);
        retry.setVisibility(View.GONE);
    }

    @Override
    public void onProducts(List<ProductDetails> products) {
        options.removeAllViews();
        int available = 0;
        String[] labels = getResources().getStringArray(R.array.donation_tiers);
        for (int i = 0; i < DonationBilling.PRODUCT_IDS.size(); i++) {
            String id = DonationBilling.PRODUCT_IDS.get(i);
            for (ProductDetails product : products) {
                if (!id.equals(product.getProductId())) continue;
                ProductDetails.OneTimePurchaseOfferDetails offer =
                        product.getOneTimePurchaseOfferDetails();
                if (offer == null) break;
                MaterialButton button = new MaterialButton(this);
                button.setText(getString(R.string.donate_option, labels[i], offer.getFormattedPrice()));
                button.setOnClickListener(v -> billing.purchase(this, product, offer));
                options.addView(button, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                available++;
                break;
            }
        }
        boolean incomplete = available != DonationBilling.PRODUCT_IDS.size();
        status.setText(incomplete ? R.string.donate_unavailable : R.string.donate_select);
        retry.setVisibility(incomplete ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onError() {
        options.removeAllViews();
        status.setText(R.string.donate_unavailable);
        retry.setVisibility(View.VISIBLE);
    }
}
