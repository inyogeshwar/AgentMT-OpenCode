package com.inyogeshwar.agentmt.feature.providers

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.R

/** Maps known provider preset IDs to their bundled vector logo drawable. */
@DrawableRes
fun providerLogoRes(providerId: String): Int? = when (providerId.lowercase()) {
    "openai" -> R.drawable.ic_provider_openai
    "anthropic" -> R.drawable.ic_provider_anthropic
    "openrouter" -> R.drawable.ic_provider_openrouter
    "gemini", "google" -> R.drawable.ic_provider_gemini
    "groq" -> R.drawable.ic_provider_groq
    "deepseek" -> R.drawable.ic_provider_deepseek
    "ollama" -> R.drawable.ic_provider_ollama
    "wusrouter" -> R.drawable.ic_provider_wusrouter
    "milionseek" -> R.drawable.ic_provider_milionseek
    "tokenharbor" -> R.drawable.ic_provider_tokenharbor
    "freellmapi" -> R.drawable.ic_provider_freellmapi
    "omniroute" -> R.drawable.ic_provider_omniroute
    "9router" -> R.drawable.ic_provider_9router
    else -> null
}

@Composable
fun ProviderLogo(
    @DrawableRes resId: Int,
    contentDescription: String? = null,
    size: Dp = 38.dp,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(resId),
        contentDescription = contentDescription,
        modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.28f)),
    )
}
