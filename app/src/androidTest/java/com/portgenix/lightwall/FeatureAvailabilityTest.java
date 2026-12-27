package com.portgenix.lightwall;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class FeatureAvailabilityTest {
    private SharedPreferences preferences;
    private Context context;

    @Before
    public void setUp() {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = target.getSharedPreferences("feature_availability_test", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
        context = new ContextWrapper(target) {
            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return preferences;
            }
        };
    }

    @After
    public void tearDown() {
        preferences.edit().clear().commit();
    }

    @Test
    public void profilesAndAutomationRemainOptIn() {
        assertFalse(ProfileManager.isEnabled(context));
        assertFalse(AutomationManager.isEnabled(context));

        preferences.edit()
                .putBoolean(ProfileManager.PREF_ENABLED, true)
                .putBoolean(AutomationManager.PREF_ENABLED, true)
                .commit();
        assertTrue(ProfileManager.isEnabled(context));
        assertTrue(AutomationManager.isEnabled(context));

        preferences.edit()
                .putBoolean(ProfileManager.PREF_ENABLED, false)
                .putBoolean(AutomationManager.PREF_ENABLED, false)
                .commit();
        assertFalse(ProfileManager.isEnabled(context));
        assertFalse(AutomationManager.isEnabled(context));
    }

    @Test
    public void automationStillRequiresItsOwnToken() {
        AutomationManager.setEnabled(context, true);
        String token = AutomationManager.getToken(context);
        assertTrue(AutomationManager.isValidToken(context, token));
        assertFalse(AutomationManager.isValidToken(context, "invalid"));
        AutomationManager.resetToken(context);
        assertFalse(AutomationManager.isValidToken(context, token));
    }
}
