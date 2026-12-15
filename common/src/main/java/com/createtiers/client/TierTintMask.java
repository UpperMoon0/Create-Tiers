package com.createtiers.client;

import com.mojang.blaze3d.platform.NativeImage;

/** Convert Create's already shaded materials to multipliers for the configured RGB tint. */
final class TierTintMask {
    private TierTintMask() {}

    static void apply(NativeImage image) {
        // One exposure across the entire animation strip preserves frame-to-frame shading.
        int peak = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                peak = Math.max(peak, luminance(image.getPixelRGBA(x, y)));
            }
        }
        if (peak == 0) return;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getPixelRGBA(x, y);
                int gray = (luminance(pixel) * 255 + peak / 2) / peak;
                image.setPixelRGBA(x, y, (pixel & 0xff000000) | gray * 0x010101);
            }
        }
    }

    // NativeImage stores ABGR. Transparent padding must never set the white point.
    private static int luminance(int pixel) {
        if ((pixel >>> 24) == 0) return 0;
        return 2126 * (pixel & 255) + 7152 * ((pixel >>> 8) & 255) + 722 * ((pixel >>> 16) & 255);
    }
}
