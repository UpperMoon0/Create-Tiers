package com.createtiers.client;

import com.mojang.blaze3d.platform.NativeImage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TierTintMaskTest {
    @Test
    void visibleHighlightsReachTheConfiguredTintAndShadowsRetainTheirRatio() {
        try (var image = new NativeImage(2, 2, false)) {
            image.setPixelRGBA(0, 0, 0xff646464);
            image.setPixelRGBA(1, 0, 0x00ffffff);
            image.setPixelRGBA(0, 1, 0x80323232);
            image.setPixelRGBA(1, 1, 0xff000064);
            TierTintMask.apply(image);
            assertEquals(0xffffffff, image.getPixelRGBA(0, 0));
            assertEquals(0, image.getPixelRGBA(1, 0) >>> 24);
            assertEquals(0x80808080, image.getPixelRGBA(0, 1));
            assertEquals(0xff363636, image.getPixelRGBA(1, 1));
        }
    }

    @Test
    void blackAndTransparentTexturesStayDark() {
        try (var image = new NativeImage(2, 1, true)) {
            image.setPixelRGBA(0, 0, 0xff000000);
            TierTintMask.apply(image);
            assertEquals(0xff000000, image.getPixelRGBA(0, 0));
            assertEquals(0, image.getPixelRGBA(1, 0));
        }
    }
}
