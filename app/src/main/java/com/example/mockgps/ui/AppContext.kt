package com.example.mockgps.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** Provides a context whose resources follow the selected in-app language. */
val LocalAppContext = staticCompositionLocalOf<Context> {
    error("LocalAppContext is not provided")
}

/** Resolves a string resource using the localized app context. */
@Composable
fun L(@StringRes resId: Int, vararg args: Any): String {
    val context = LocalAppContext.current
    return if (args.isEmpty()) {
        context.getString(resId)
    } else {
        context.getString(resId, *args)
    }
}
