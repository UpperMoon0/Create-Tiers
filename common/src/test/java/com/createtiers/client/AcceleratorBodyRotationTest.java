package com.createtiers.client;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AcceleratorBodyRotationTest {
    @Test
    void outletAndCullFacesFollowAllSixFacingsWithoutMutatingSharedQuads() {
        int[] vertices = new int[32];
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * 8;
            vertices[offset] = vertices[offset + 2] = Float.floatToIntBits(.5f);
            vertices[offset + 1] = Float.floatToIntBits(1);
            vertices[offset + 4] = Float.floatToIntBits(.375f);
            vertices[offset + 7] = 127 << 8;
        }
        var original = new BakedQuad(vertices.clone(), 7, Direction.UP, null, false, true);
        for (Direction facing : Direction.values()) {
            var rotation = new AcceleratorBodyRotation(facing, PartBodyModel::vertexTransform);
            var output = rotation.apply(List.of(original)).get(0);
            assertEquals(facing, output.getDirection());
            assertEquals(Direction.UP, rotation.sourceSide(facing));
            assertNull(rotation.sourceSide(null));
            assertEquals(7, output.getTintIndex());
            assertFalse(output.isShade());
            assertTrue(output.hasAmbientOcclusion());
            var result = output.getVertices();
            assertEquals(.5f + .5f * facing.getStepX(), Float.intBitsToFloat(result[0]), .00001f);
            assertEquals(.5f + .5f * facing.getStepY(), Float.intBitsToFloat(result[1]), .00001f);
            assertEquals(.5f + .5f * facing.getStepZ(), Float.intBitsToFloat(result[2]), .00001f);
            assertEquals(vertices[4], result[4]);
            assertEquals(facing, Direction.getNearest((byte) result[7], (byte) (result[7] >> 8),
                    (byte) (result[7] >> 16)));
            assertArrayEquals(vertices, original.getVertices());
            assertSame(output, rotation.apply(List.of(original)).get(0));
        }
    }
}
