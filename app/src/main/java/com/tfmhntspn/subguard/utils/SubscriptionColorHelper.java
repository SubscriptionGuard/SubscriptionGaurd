package com.tfmhntspn.subguard.utils;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.tfmhntspn.subguard.R;

import java.util.Locale;

public class SubscriptionColorHelper {

    // Colours for unfamiliar subscription services
    private static final int[] FALLBACK_COLORS = {
            Color.parseColor("#8B5CF6"),
            Color.parseColor("#3B82F6"),
            Color.parseColor("#EC4899"),
            Color.parseColor("#14B8A6"),
            Color.parseColor("#F59E0B"),
            Color.parseColor("#F97316"),
            Color.parseColor("#6366F1"),
            Color.parseColor("#22C55E"),
            Color.parseColor("#06B6D4"),
            Color.parseColor("#D946EF")
    };

    public static int getBrandColor(Context context, String name) {

        String service = name == null
                ? ""
                : name.trim().toLowerCase(Locale.ROOT);

        if (service.contains("netflix"))
            return ContextCompat.getColor(context, R.color.brand_netflix);

        if (service.contains("crunchyroll"))
            return ContextCompat.getColor(context, R.color.brand_crunchyroll);

        if (service.contains("spotify"))
            return ContextCompat.getColor(context, R.color.brand_spotify);

        if (service.contains("youtube"))
            return ContextCompat.getColor(context, R.color.brand_youtube);

        if (service.contains("disney"))
            return ContextCompat.getColor(context, R.color.brand_disney);

        if (service.contains("amazon") || service.contains("prime video"))
            return ContextCompat.getColor(context, R.color.brand_amazon);

        if (service.contains("telus"))
            return ContextCompat.getColor(context, R.color.brand_telus);

        if (service.contains("crave"))
            return ContextCompat.getColor(context, R.color.brand_crave);

        if (service.contains("doordash") || service.contains("dashpass"))
            return ContextCompat.getColor(context, R.color.brand_doordash);

        if (service.contains("twitch"))
            return ContextCompat.getColor(context, R.color.brand_twitch);

        if (service.contains("apple") || service.contains("icloud"))
            return ContextCompat.getColor(context, R.color.brand_apple);

        if (service.contains("chatgpt") || service.contains("openai"))
            return ContextCompat.getColor(context, R.color.brand_chatgpt);

        if (service.contains("microsoft") || service.contains("office 365"))
            return ContextCompat.getColor(context, R.color.brand_microsoft);

        if (service.contains("adobe"))
            return ContextCompat.getColor(context, R.color.brand_adobe);

        if (service.contains("uber"))
            return ContextCompat.getColor(context, R.color.brand_uber);

        if (service.contains("hulu"))
            return ContextCompat.getColor(context, R.color.brand_hulu);

        if (service.contains("paramount"))
            return ContextCompat.getColor(context, R.color.brand_paramount);

        if (service.contains("playstation") || service.equals("ps plus"))
            return ContextCompat.getColor(context, R.color.brand_playstation);

        if (service.contains("xbox") || service.contains("game pass"))
            return ContextCompat.getColor(context, R.color.brand_xbox);

        if (service.contains("nintendo"))
            return ContextCompat.getColor(context, R.color.brand_nintendo);

        if (service.contains("duolingo"))
            return ContextCompat.getColor(context, R.color.brand_duolingo);

        if (service.contains("canva"))
            return ContextCompat.getColor(context, R.color.brand_canva);

        if (service.contains("discord"))
            return ContextCompat.getColor(context, R.color.brand_discord);

        if (service.contains("google"))
            return ContextCompat.getColor(context, R.color.brand_google);

        if (service.contains("goodlife"))
            return ContextCompat.getColor(context, R.color.brand_goodlife);

        if (service.contains("rogers"))
            return ContextCompat.getColor(context, R.color.brand_rogers);

        if (service.equals("bell") || service.startsWith("bell "))
            return ContextCompat.getColor(context, R.color.brand_bell);

        if (service.contains("fido"))
            return ContextCompat.getColor(context, R.color.brand_fido);

        if (service.equals("skip") || service.contains("skipthedishes"))
            return ContextCompat.getColor(context, R.color.brand_skip);

        if (service.contains("patreon"))
            return ContextCompat.getColor(context, R.color.brand_patreon);

        // Keep the colour consistent for unknown services
        int index = Math.floorMod(
                service.hashCode(),
                FALLBACK_COLORS.length
        );

        return FALLBACK_COLORS[index];
    }

    public static void applyBadgeStyle(TextView badge, String name) {

        Context context = badge.getContext();

        int brandColor = getBrandColor(context, name);

        int cardColor = ContextCompat.getColor(
                context, R.color.card_background
        );

        int backgroundColor = ColorUtils.blendARGB(
                cardColor, brandColor, 0.18f
        );

        int textColor = brandColor;

        // Adjust the colour for readability in both themes
        int contrastTarget =
                ColorUtils.calculateContrast(Color.BLACK, backgroundColor)
                        > ColorUtils.calculateContrast(Color.WHITE, backgroundColor)
                        ? Color.BLACK
                        : Color.WHITE;

        while (ColorUtils.calculateContrast(
                textColor, backgroundColor) < 4.5) {

            int adjustedColor = ColorUtils.blendARGB(
                    textColor, contrastTarget, 0.1f
            );

            if (adjustedColor == textColor) {
                textColor = contrastTarget;
                break;
            }

            textColor = adjustedColor;
        }

        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(backgroundColor);

        badge.setBackground(background);
        badge.setTextColor(textColor);
    }
}