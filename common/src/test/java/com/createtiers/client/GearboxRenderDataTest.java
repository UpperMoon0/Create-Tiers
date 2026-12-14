package com.createtiers.client;

import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GearboxRenderDataTest {
    private static final Direction[] FACES = {
            Direction.DOWN, Direction.UP, Direction.NORTH,
            Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    // Rows are source faces; columns are rendered half-shaft faces in FACES order.
    // This is the face-specific Create gearbox contract, including negative directions.
    private static final int[][] SIGNS = {
            { 1, -1, -1,  1, -1,  1},
            {-1,  1,  1, -1,  1, -1},
            {-1,  1,  1, -1, -1,  1},
            { 1, -1, -1,  1,  1, -1},
            {-1,  1, -1,  1,  1, -1},
            { 1, -1,  1, -1, -1,  1}
    };

    @Test
    void productionSpeedMatchesEverySourceAndRenderedFaceAtBothSpeedSigns() {
        for (float speed : new float[] {64, -64}) {
            for (int source = 0; source < FACES.length; source++) {
                for (int face = 0; face < FACES.length; face++) {
                    assertEquals(speed * SIGNS[source][face],
                            TieredGearboxVisual.getDirectionalSpeed(speed, FACES[source], FACES[face]),
                            "source=" + FACES[source] + ", face=" + FACES[face] + ", speed=" + speed);
                }
            }
        }
    }

    @Test
    void stationaryAndSourceFreeFacesDoNotAcquireRotation() {
        for (Direction source : FACES) {
            for (Direction face : FACES) {
                assertEquals(0, TieredGearboxVisual.getDirectionalSpeed(0, source, face));
                assertEquals(64, TieredGearboxVisual.getDirectionalSpeed(64, null, face));
                assertEquals(-64, TieredGearboxVisual.getDirectionalSpeed(-64, null, face));
            }
        }
    }

    @Test
    void changingSourceReversesTheOpposingFaceWithoutChangingItsGeometry() {
        assertEquals(64, TieredGearboxVisual.getDirectionalSpeed(64, Direction.WEST, Direction.WEST));
        assertEquals(-64, TieredGearboxVisual.getDirectionalSpeed(64, Direction.EAST, Direction.WEST));
        assertEquals(64, TieredGearboxVisual.getDirectionalSpeed(64, Direction.NORTH, Direction.NORTH));
        assertEquals(-64, TieredGearboxVisual.getDirectionalSpeed(64, Direction.SOUTH, Direction.NORTH));
    }
}
