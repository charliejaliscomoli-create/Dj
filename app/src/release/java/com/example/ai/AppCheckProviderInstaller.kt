package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.R
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

internal fun installVariantAppCheckProvider(context: Context, intent: Intent?) {
    val siteKey = runCatching {
        context.getString(R.string.recaptcha_site_key)
    }.getOrDefault("")

    if (siteKey.isNotBlank()) {
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            RecaptchaAppCheckProviderFactory.getInstance(siteKey)
        )
        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
    } else {
        Log.e(TAG, "recaptcha_site_key resource string is missing or blank.")
    }
}
